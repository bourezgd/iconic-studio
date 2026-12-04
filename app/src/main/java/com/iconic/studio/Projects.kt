package com.iconic.studio

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A finished (or in-progress) job, kept so it can be re-published without re-working the video. */
data class Project(
    val id: String,
    val name: String,              // = name of the uploaded file
    val created: Long,
    val updated: Long,
    val videoUri: String?,         // framed video in Movies/iconic
    val thumbUri: String?,         // thumbnail in Pictures/iconic
    val line1: String,
    val line2: String,
    val captions: List<String>,
    val selectedCaption: Int,
    val speaker: String,
    val transcript: String,
    val noFrame: Boolean,
    val trimStartMs: Long,
    val trimEndMs: Long
) {
    val text: String
        get() = captions.getOrNull(selectedCaption) ?: listOf(line1, line2).filter { it.isNotBlank() }.joinToString(" ")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("created", created).put("updated", updated)
        .put("videoUri", videoUri ?: "").put("thumbUri", thumbUri ?: "")
        .put("line1", line1).put("line2", line2)
        .put("captions", JSONArray(captions)).put("selectedCaption", selectedCaption)
        .put("speaker", speaker).put("transcript", transcript).put("noFrame", noFrame)
        .put("trimStartMs", trimStartMs).put("trimEndMs", trimEndMs)

    companion object {
        fun fromJson(o: JSONObject): Project {
            val c = o.optJSONArray("captions") ?: JSONArray()
            return Project(
                o.getString("id"), o.optString("name"), o.optLong("created"), o.optLong("updated"),
                o.optString("videoUri").ifBlank { null }, o.optString("thumbUri").ifBlank { null },
                o.optString("line1"), o.optString("line2"),
                (0 until c.length()).map { c.getString(it) }, o.optInt("selectedCaption"),
                o.optString("speaker"), o.optString("transcript"), o.optBoolean("noFrame"),
                o.optLong("trimStartMs"), o.optLong("trimEndMs")
            )
        }
    }
}

object ProjectStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "projects").apply { mkdirs() }

    fun save(ctx: Context, p: Project) {
        val f = File(dir(ctx), "${p.id}.json")
        val tmp = File(dir(ctx), "${p.id}.tmp")
        tmp.writeText(p.toJson().toString())
        tmp.renameTo(f)
    }

    fun list(ctx: Context): List<Project> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { Project.fromJson(JSONObject(it.readText())) }.getOrNull() }
            .sortedByDescending { it.updated }

    fun delete(ctx: Context, id: String) {
        File(dir(ctx), "$id.json").delete()
    }

    /** True if the media file still exists in the gallery (it may have been cleaned). */
    fun exists(ctx: Context, uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        return runCatching {
            ctx.contentResolver.query(Uri.parse(uri), arrayOf(android.provider.MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
    }
}
