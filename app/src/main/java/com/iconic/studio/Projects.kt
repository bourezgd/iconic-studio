package com.iconic.studio

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A job saved with everything needed to reopen it in the editor:
 * a private copy of the source video, trim, frame/background choices, texts, captions and outputs.
 */
data class Project(
    val id: String,
    val name: String,                   // = name of the uploaded file
    val created: Long,
    val updated: Long,
    val videoUri: String?,              // last exported video (Movies/iconic)
    val thumbUri: String?,              // last saved thumbnail (Pictures/iconic)
    val line1: String,
    val line2: String,
    val captions: List<String>,
    val selectedCaption: Int,
    val speaker: String,
    val transcript: String,
    val noFrame: Boolean,
    val frameMode: String = "",
    val trimStartMs: Long,
    val trimEndMs: Long,
    val sourcePath: String? = null,     // private copy of the uploaded video → full re-editing
    val summary: String = "",
    val thumbnails: List<ThumbOption> = emptyList(),
    val selectedThumb: Int = -1,
    val hint: String = "",
    val thumbSource: String = "FRAME",
    val customImagePath: String? = null,
    val frameMs: Float = -1f,
    val bgZoom: Float = 1f,
    val bgOffX: Float = 0f,
    val bgOffY: Float = 0f
) {
    val text: String
        get() = captions.getOrNull(selectedCaption) ?: listOf(line1, line2).filter { it.isNotBlank() }.joinToString(" ")

    val editable: Boolean get() = sourcePath != null && File(sourcePath).exists()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("created", created).put("updated", updated)
        .put("videoUri", videoUri ?: "").put("thumbUri", thumbUri ?: "")
        .put("line1", line1).put("line2", line2)
        .put("captions", JSONArray(captions)).put("selectedCaption", selectedCaption)
        .put("speaker", speaker).put("transcript", transcript).put("noFrame", noFrame).put("frameMode", frameMode)
        .put("trimStartMs", trimStartMs).put("trimEndMs", trimEndMs)
        .put("sourcePath", sourcePath ?: "").put("summary", summary)
        .put("thumbnails", JSONArray(thumbnails.map { JSONObject().put("line1", it.line1).put("line2", it.line2) }))
        .put("selectedThumb", selectedThumb).put("hint", hint).put("thumbSource", thumbSource)
        .put("customImagePath", customImagePath ?: "").put("frameMs", frameMs.toDouble())
        .put("bgZoom", bgZoom.toDouble()).put("bgOffX", bgOffX.toDouble()).put("bgOffY", bgOffY.toDouble())

    companion object {
        fun fromJson(o: JSONObject): Project {
            val c = o.optJSONArray("captions") ?: JSONArray()
            val t = o.optJSONArray("thumbnails") ?: JSONArray()
            return Project(
                id = o.getString("id"), name = o.optString("name"),
                created = o.optLong("created"), updated = o.optLong("updated"),
                videoUri = o.optString("videoUri").ifBlank { null }, thumbUri = o.optString("thumbUri").ifBlank { null },
                line1 = o.optString("line1"), line2 = o.optString("line2"),
                captions = (0 until c.length()).map { c.getString(it) }, selectedCaption = o.optInt("selectedCaption"),
                speaker = o.optString("speaker"), transcript = o.optString("transcript"), noFrame = o.optBoolean("noFrame"), frameMode = o.optString("frameMode"),
                trimStartMs = o.optLong("trimStartMs"), trimEndMs = o.optLong("trimEndMs"),
                sourcePath = o.optString("sourcePath").ifBlank { null }, summary = o.optString("summary"),
                thumbnails = (0 until t.length()).map {
                    val j = t.getJSONObject(it); ThumbOption(j.optString("line1"), j.optString("line2"))
                },
                selectedThumb = o.optInt("selectedThumb", -1), hint = o.optString("hint"),
                thumbSource = o.optString("thumbSource", "FRAME"),
                customImagePath = o.optString("customImagePath").ifBlank { null },
                frameMs = o.optDouble("frameMs", -1.0).toFloat(),
                bgZoom = o.optDouble("bgZoom", 1.0).toFloat(),
                bgOffX = o.optDouble("bgOffX", 0.0).toFloat(), bgOffY = o.optDouble("bgOffY", 0.0).toFloat()
            )
        }
    }
}

object ProjectStore {
    private fun root(ctx: Context) = File(ctx.filesDir, "projects").apply { mkdirs() }

    /** Folder holding the project's private media (source video, custom image). */
    fun mediaDir(ctx: Context, id: String) = File(root(ctx), id).apply { mkdirs() }

    @Synchronized
    fun save(ctx: Context, p: Project) {
        val f = File(root(ctx), "${p.id}.json")
        val tmp = File(root(ctx), "${p.id}.tmp")
        tmp.writeText(p.toJson().toString())
        tmp.renameTo(f)
    }

    fun get(ctx: Context, id: String): Project? =
        runCatching { Project.fromJson(org.json.JSONObject(File(root(ctx), "$id.json").readText())) }.getOrNull()

    fun list(ctx: Context): List<Project> =
        root(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { Project.fromJson(JSONObject(it.readText())) }.getOrNull() }
            .sortedByDescending { it.updated }

    fun delete(ctx: Context, id: String) {
        File(root(ctx), "$id.json").delete()
        File(root(ctx), id).deleteRecursively()
    }

    /** Frees the private copies (source video / custom image); the project stays for re-publishing. */
    fun dropMedia(ctx: Context, p: Project) {
        File(root(ctx), p.id).deleteRecursively()
        save(ctx, p.copy(sourcePath = null, customImagePath = null))
    }

    fun mediaBytes(ctx: Context, id: String): Long =
        File(root(ctx), id).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** True if the media file still exists in the gallery (it may have been cleaned). */
    fun exists(ctx: Context, uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        return runCatching {
            ctx.contentResolver.query(Uri.parse(uri), arrayOf(android.provider.MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
    }
}
