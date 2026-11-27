package com.mohart.bestcut

import android.net.Uri
import androidx.annotation.FontRes
import androidx.media3.common.MediaItem

data class Moment(
    val id: Int,
    val clipIndex: Int,
    val uri: Uri,
    val startMs: Long,
    val endMs: Long,
    val score: Float,
    val keep: Boolean = true
) {
    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setUri(uri)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(startMs)
                .setEndPositionMs(endMs)
                .build()
        )
        .build()
}

data class FontChoice(val label: String, @FontRes val res: Int, val scale: Float)

object Fonts {
    val all = listOf(
        FontChoice("Poppins", R.font.poppins_bold, 1.0f),
        FontChoice("Bebas Neue", R.font.bebas_neue, 1.3f),
        FontChoice("Anton", R.font.anton, 1.1f),
        FontChoice("Pacifico", R.font.pacifico, 1.0f),
        FontChoice("Lobster", R.font.lobster, 1.1f),
        FontChoice("Abril Fatface", R.font.abril_fatface, 1.0f),
        FontChoice("Righteous", R.font.righteous, 1.0f),
        FontChoice("Bangers", R.font.bangers, 1.15f)
    )
}

enum class Aspect(val label: String, val w: Int, val h: Int) {
    Vertical("9:16", 1080, 1920),
    Wide("16:9", 1920, 1080),
    Square("1:1", 1080, 1080)
}

enum class TextPos(val label: String, val y: Float) {
    Top("Top", 0.18f),
    Middle("Middle", 0.5f),
    Bottom("Bottom", 0.8f)
}

data class TitleStyle(
    val text: String,
    val font: FontChoice,
    val color: Int,
    val pos: TextPos,
    val box: Boolean
)

val TitleColors: List<Int> = listOf(
    0xFFFFFFFFL, 0xFFFFD84DL, 0xFFFF5C4DL, 0xFF5BE3B0L, 0xFF6EC1FFL, 0xFF111111L
).map { it.toInt() }

enum class Phase { Pick, Analyzing, Review, Exporting, Done }

fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
