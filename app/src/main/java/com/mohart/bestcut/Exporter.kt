package com.mohart.bestcut

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File

@UnstableApi
class Exporter(private val context: Context) {
    private var transformer: Transformer? = null
    private val holder = ProgressHolder()

    /** Must be called on the main thread. */
    fun start(
        moments: List<Moment>,
        aspect: Aspect,
        title: TitleStyle?,
        out: File,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val items = moments.mapIndexed { i, m ->
            val effects = ArrayList<Effect>()
            effects.add(
                Presentation.createForWidthAndHeight(
                    aspect.w, aspect.h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            )
            if (i == 0 && title != null && title.text.isNotBlank()) {
                val bmp = TitleRenderer.render(context, aspect.w, aspect.h, title)
                effects.add(OverlayEffect(ImmutableList.of(BitmapOverlay.createStaticBitmapOverlay(bmp))))
            }
            EditedMediaItem.Builder(m.toMediaItem())
                .setEffects(Effects(emptyList(), effects))
                .build()
        }

        val composition = Composition.Builder(EditedMediaItemSequence(items)).build()

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    onDone()
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    onError(exportException.message ?: "Export failed")
                }
            })
            .build()
        transformer = t
        t.start(composition, out.absolutePath)
    }

    fun progress(): Float {
        val t = transformer ?: return 0f
        return if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress / 100f else 0f
    }

    fun cancel() {
        transformer?.cancel()
    }

    companion object {
        /** Copies the finished file into Movies/BestCut so it shows in the gallery. */
        fun saveToGallery(context: Context, file: File): Uri? {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "BestCut_${System.currentTimeMillis()}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/BestCut")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val r = context.contentResolver
            val uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            r.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            r.update(uri, values, null, null)
            return uri
        }
    }
}
