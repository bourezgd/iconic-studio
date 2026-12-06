package com.iconic.studio

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ThumbOption(val line1: String, val line2: String)

data class Analysis(
    val speaker: String,
    val summary: String,
    val transcript: String,
    val thumbnails: List<ThumbOption>,
    val captions: List<String>
)

class GeminiException(val code: Int, msg: String) : IOException(msg)

/** Gemini REST client (no SDK): inline audio for small files, Files API for big ones. */
class GeminiClient(private val apiKey: String) {

    private val base = "https://generativelanguage.googleapis.com"
    private val json = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(10, TimeUnit.MINUTES)
        .build()

    /** Returns a Gemini "part" pointing at the media. */
    fun mediaPart(file: File, mime: String, status: (String) -> Unit): JSONObject {
        if (file.length() < 14L * 1024 * 1024) {
            val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            return JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", b64))
        }
        status("رفع الملف إلى Gemini…")
        val start = Request.Builder()
            .url("$base/upload/v1beta/files")
            .header("x-goog-api-key", apiKey)
            .header("X-Goog-Upload-Protocol", "resumable")
            .header("X-Goog-Upload-Command", "start")
            .header("X-Goog-Upload-Header-Content-Length", file.length().toString())
            .header("X-Goog-Upload-Header-Content-Type", mime)
            .post(JSONObject().put("file", JSONObject().put("display_name", file.name)).toString().toRequestBody(json))
            .build()
        val uploadUrl = http.newCall(start).execute().use { r ->
            if (!r.isSuccessful) throw GeminiException(r.code, "Upload start: ${r.code} ${r.body?.string()}")
            r.header("x-goog-upload-url") ?: throw IOException("No upload URL")
        }
        val up = Request.Builder()
            .url(uploadUrl)
            .header("X-Goog-Upload-Offset", "0")
            .header("X-Goog-Upload-Command", "upload, finalize")
            .post(file.asRequestBody(mime.toMediaType()))
            .build()
        var fileObj = http.newCall(up).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw GeminiException(r.code, "Upload: ${r.code} $body")
            JSONObject(body).getJSONObject("file")
        }
        val name = fileObj.getString("name")
        var tries = 0
        while (fileObj.optString("state") == "PROCESSING" && tries++ < 120) {
            status("Gemini يعالج الملف…")
            Thread.sleep(2000)
            val g = Request.Builder().url("$base/v1beta/$name").header("x-goog-api-key", apiKey).get().build()
            fileObj = http.newCall(g).execute().use { r -> JSONObject(r.body?.string().orEmpty()) }
        }
        if (fileObj.optString("state") == "FAILED") throw IOException("Gemini فشل في معالجة الملف")
        return JSONObject().put(
            "file_data",
            JSONObject().put("mime_type", mime).put("file_uri", fileObj.getString("uri"))
        )
    }

    /** Tries the chosen model first, then fallbacks if the model name is unknown. */
    fun analyze(media: JSONObject, prompt: String, models: List<String>, status: (String) -> Unit): Analysis {
        var last: Exception? = null
        val list = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for ((idx, m) in list.withIndex()) {
            // overloaded / server errors (500-504): retry the same model once, then move to the next one
            for (attempt in 0..1) {
                try {
                    status(if (attempt == 0) "التحليل بواسطة $m…" else "إعادة المحاولة مع $m…")
                    return parse(generate(m, media, prompt, withSchema = true))
                } catch (e: GeminiException) {
                    if (isKeyError(e)) throw e
                    last = e
                    if (e.code == 400) {
                        try { // some models reject responseSchema → retry with plain JSON mode
                            return parse(generate(m, media, prompt, withSchema = false))
                        } catch (e2: Exception) { last = e2 }
                        break
                    }
                    if (e.code == 404) break
                    if (e.code in 500..504) {
                        if (attempt == 0) { status("$m مضغوط حالياً — إعادة المحاولة…"); Thread.sleep(3000); continue }
                        list.getOrNull(idx + 1)?.let { status("$m مضغوط — الانتقال إلى $it…") }
                        break
                    }
                    throw e
                } catch (e: IOException) { // timeout / network drop → next model
                    last = e
                    break
                } catch (e: org.json.JSONException) { // malformed answer → next model
                    last = e
                    break
                }
            }
        }
        throw last ?: IOException("لا يوجد نموذج متاح")
    }

    private fun generate(model: String, media: JSONObject, prompt: String, withSchema: Boolean): String {
        val gen = JSONObject().put("responseMimeType", "application/json").put("temperature", 0.9)
        if (withSchema) gen.put("responseSchema", schema())
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(media).put(JSONObject().put("text", prompt)))))
            .put("generationConfig", gen)
        val req = Request.Builder()
            .url("$base/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody(json))
            .build()
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val msg = runCatching { JSONObject(txt).getJSONObject("error").getString("message") }.getOrDefault(txt)
                throw GeminiException(r.code, "Gemini ${r.code}: $msg")
            }
            val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (!p.optBoolean("thought")) sb.append(p.optString("text"))
            }
            return sb.toString()
        }
    }

    private fun schema(): JSONObject {
        fun str() = JSONObject().put("type", "STRING")
        val thumb = JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject().put("line1", str()).put("line2", str()))
            .put("required", JSONArray().put("line1").put("line2"))
        val cap = JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject().put("text", str())
                .put("hashtags", JSONObject().put("type", "ARRAY").put("items", str())))
            .put("required", JSONArray().put("text").put("hashtags"))
        return JSONObject().put("type", "OBJECT").put(
            "properties", JSONObject()
                .put("speaker", str())
                .put("summary", str())
                .put("transcript", str())
                .put("thumbnails", JSONObject().put("type", "ARRAY").put("items", thumb))
                .put("captions", JSONObject().put("type", "ARRAY").put("items", cap))
        ).put("required", JSONArray().put("speaker").put("summary").put("transcript").put("thumbnails").put("captions"))
    }

    private fun parse(raw: String): Analysis {
        val clean = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val o = JSONObject(clean)
        val th = o.optJSONArray("thumbnails") ?: JSONArray()
        val thumbs = (0 until th.length()).map {
            val t = th.getJSONObject(it)
            ThumbOption(t.optString("line1").trim(), t.optString("line2").trim())
        }
        val ca = o.optJSONArray("captions") ?: JSONArray()
        val caps = (0 until ca.length()).map { i ->
            val c = ca.get(i)
            if (c is JSONObject) {
                val tags = c.optJSONArray("hashtags") ?: JSONArray()
                formatCaption(c.optString("text"), (0 until tags.length()).map { tags.getString(it) })
            } else formatCaption(c.toString(), emptyList())
        }
        return Analysis(o.optString("speaker"), o.optString("summary"), o.optString("transcript"), thumbs, caps)
    }

    companion object {
        /** Invalid / expired / out-of-quota key → try the next key. */
        fun isKeyError(e: Exception): Boolean {
            if (e !is GeminiException) return false
            val m = (e.message ?: "").lowercase()
            return e.code == 401 || e.code == 403 || e.code == 429 ||
                "api key" in m || "api_key" in m || "quota" in m || "expired" in m
        }

        /** Text, blank line, then hashtags — always starting with #iconic #iconictv. */
        fun formatCaption(text: String, tags: List<String>): String {
            val all = mutableListOf("#iconic", "#iconictv")
            for (t in tags) {
                val clean = t.trim().replace(Regex("\\s+"), "_").trimStart('#')
                if (clean.isNotEmpty() && all.none { it.equals("#$clean", ignoreCase = true) }) all += "#$clean"
            }
            // strip hashtags Gemini may have put inside the text itself
            val body = text.replace(Regex("(^|\\s)#\\S+"), "").trim()
            return body + "\n\n" + all.joinToString(" ")
        }
    }
}
