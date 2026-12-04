package com.iconic.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Burns the PNG frame onto the video (1080x1920, H.264) with Media3 Transformer, on the phone's hardware encoder. */
@OptIn(UnstableApi::class)
class VideoFramer(private val ctx: Context) {

    /** [endMs] < 0 = until the end of the video. */
    /** [overlay] null = no frame: the clip is only trimmed, keeping its original format. */
    suspend fun export(input: Uri, startMs: Long, endMs: Long, overlay: Bitmap?, out: File, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                val handler = Handler(Looper.getMainLooper())
                val transformer = Transformer.Builder(ctx)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()

                val effects = if (overlay == null) Effects.EMPTY else Effects(
                    /* audioProcessors = */ listOf(),
                    /* videoEffects = */ listOf(
                        Presentation.createForWidthAndHeight(
                            ThumbnailComposer.W, ThumbnailComposer.H, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                        ),
                        OverlayEffect(
                            ImmutableList.of<TextureOverlay>(BitmapOverlay.createStaticBitmapOverlay(overlay))
                        )
                    )
                )
                val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs)
                if (endMs > 0) clip.setEndPositionMs(endMs)
                val media = MediaItem.Builder().setUri(input).setClippingConfiguration(clip.build()).build()
                val item = EditedMediaItem.Builder(media).setEffects(effects).build()
                transformer.start(item, out.absolutePath)

                val holder = ProgressHolder()
                val poll = object : Runnable {
                    override fun run() {
                        if (!cont.isActive) return
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(holder.progress)
                        }
                        handler.postDelayed(this, 400)
                    }
                }
                handler.post(poll)
                cont.invokeOnCancellation { handler.post { transformer.cancel() } }
            }
        }
}
