package com.mohart.bestcut

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import kotlin.math.max
import kotlin.math.min

/** Draws the title into a full-frame transparent bitmap that is overlaid on the video. */
object TitleRenderer {
    fun render(context: Context, w: Int, h: Int, s: TitleStyle): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val base = min(w, h).toFloat()
        val tf = ResourcesCompat.getFont(context, s.font.res) ?: Typeface.DEFAULT_BOLD

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = s.color
            textSize = base * 0.085f * s.font.scale
            if (!s.box) setShadowLayer(base * 0.012f, 0f, base * 0.006f, 0x99000000.toInt())
        }
        val maxW = (w * 0.84f).toInt()
        val layout = StaticLayout.Builder
            .obtain(s.text, 0, s.text.length, paint, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.05f)
            .build()

        var lineW = 0f
        for (i in 0 until layout.lineCount) lineW = max(lineW, layout.getLineWidth(i))
        val cx = w / 2f
        val top = h * s.pos.y - layout.height / 2f

        if (s.box) {
            val pad = base * 0.035f
            val r = RectF(cx - lineW / 2f - pad, top - pad, cx + lineW / 2f + pad, top + layout.height + pad)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() }
            c.drawRoundRect(r, base * 0.03f, base * 0.03f, bg)
        }
        c.save()
        c.translate((w - maxW) / 2f, top)
        layout.draw(c)
        c.restore()
        return bmp
    }
}
