package com.iconic.studio

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.util.Calendar

/** Deletes the videos / thumbnails the app saved in Movies/iconic and Pictures/iconic, by age. */
object Cleanup {

    enum class Range(val label: String) {
        TODAY("اليوم فقط"),
        BEFORE_TODAY("من البارحة إلى الخلف"),
        OLDER_WEEK("أقدم من أسبوع"),
        OLDER_MONTH("أقدم من شهر"),
        ALL("الكل")
    }

    data class Found(
        val uris: List<Uri>, val videos: Int, val images: Int, val bytes: Long,
        val projects: List<Project> = emptyList(), val sourceBytes: Long = 0L
    )

    /** [from, to) in seconds since epoch (MediaStore DATE_ADDED unit). */
    private fun bounds(r: Range): Pair<Long, Long> {
        val now = System.currentTimeMillis() / 1000
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val today = c.timeInMillis / 1000
        val day = 86_400L
        return when (r) {
            Range.TODAY -> today to Long.MAX_VALUE
            Range.BEFORE_TODAY -> 0L to today
            Range.OLDER_WEEK -> 0L to now - 7 * day
            Range.OLDER_MONTH -> 0L to now - 30 * day
            Range.ALL -> 0L to Long.MAX_VALUE
        }
    }

    fun find(ctx: Context, r: Range): Found {
        val (from, to) = bounds(r)
        val uris = mutableListOf<Uri>()
        var bytes = 0L
        var videos = 0
        var images = 0
        val targets = listOf(
            Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/iconic/%", true),
            Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/iconic/%", false)
        )
        for ((base, path, isVideo) in targets) {
            ctx.contentResolver.query(
                base,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE),
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DATE_ADDED} >= ? AND ${MediaStore.MediaColumns.DATE_ADDED} < ?",
                arrayOf(path, from.toString(), to.toString()),
                null
            )?.use { cur ->
                while (cur.moveToNext()) {
                    uris += ContentUris.withAppendedId(base, cur.getLong(0))
                    bytes += cur.getLong(1)
                    if (isVideo) videos++ else images++
                }
            }
        }
        // private copies of the source videos kept for re-editing projects
        val fromMs = from * 1000
        val toMs = if (to == Long.MAX_VALUE) Long.MAX_VALUE else to * 1000
        val projects = ProjectStore.list(ctx).filter { it.sourcePath != null && it.created >= fromMs && it.created < toMs }
        val srcBytes = projects.sumOf { ProjectStore.mediaBytes(ctx, it.id) }
        return Found(uris, videos, images, bytes, projects, srcBytes)
    }

    /** Deletes what it can directly; returns the files that need the user's confirmation (e.g. after a reinstall). */
    fun delete(ctx: Context, uris: List<Uri>): List<Uri> {
        val needConfirm = mutableListOf<Uri>()
        for (u in uris) {
            try {
                ctx.contentResolver.delete(u, null, null)
            } catch (e: RecoverableSecurityException) {
                needConfirm += u
            } catch (e: SecurityException) {
                needConfirm += u
            }
        }
        return needConfirm
    }

    fun sizeText(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        else -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    }
}
