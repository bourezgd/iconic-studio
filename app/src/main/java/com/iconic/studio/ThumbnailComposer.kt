package com.iconic.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import kotlin.math.max

/**
 * Re-creates the "min_reel.psd" thumbnail (1080x1920):
 *  frame screenshot (cover-crop) → gradient frame + iconic logo + ICONICTV.TV footer
 *  → purple gradient box (line 1, white text) → white box (line 2, purple text).
 * Arabic lines use Alhurra, Latin/French lines use Nexa Heavy.
 * Constants are taken from the PSD layers.
 */
object ThumbnailComposer {
    const val W = 1080
    const val H = 1920

    private const val BOX_H = 177f        // PSD rectangles: 628 x 177
    private const val PAD_X = 60f         // horizontal padding around the text
    private const val MIN_BOX_W = 300f
    private const val MARGIN = 40f
    private const val TOP = 1128f         // y of the purple box
    private const val GAP = 12f           // space between the two boxes
    private const val SHIFT = 60f         // purple box shifted right, white box shifted left
    private const val RADIUS = 6f
    private const val AR_SIZE = 96f       // PSD: Alhurra 96 px
    private const val LAT_SIZE = 84f      // Nexa is wider, slightly smaller

    private const val GRAD_START = 0xFF7F97F8.toInt()  // PSD gradient stop 1
    private const val GRAD_END = 0xFF9452FE.toInt()    // PSD gradient stop 2
    private const val PURPLE_TEXT = 0xFF6D1DF0.toInt() // PSD text colour in the white box

    private var arabicFont: Typeface? = null
    private var latinFont: Typeface? = null

    fun init(ctx: Context) {
        if (arabicFont == null) arabicFont = ResourcesCompat.getFont(ctx, R.font.alhurra)
        if (latinFont == null) latinFont = ResourcesCompat.getFont(ctx, R.font.nexa_heavy)
    }

    fun isArabic(text: String): Boolean = text.any {
        it in '؀'..'ۿ' || it in 'ݐ'..'ݿ' ||
            it in 'ﭐ'..'﷿' || it in 'ﹰ'..'﻿'
    }

    /**
     * @param zoom  user zoom on top of the cover fit (1 = fills the frame)
     * @param offX  background centre offset in 1080x1920 canvas pixels
     * @param scale output scale (0.5 for the live preview, 1 for the saved image)
     */
    fun compose(
        frame: Bitmap?, overlay: Bitmap, line1: String, line2: String,
        zoom: Float = 1f, offX: Float = 0f, offY: Float = 0f, scale: Float = 1f
    ): Bitmap {
        val out = Bitmap.createBitmap((W * scale).toInt(), (H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.scale(scale, scale)
        c.drawColor(Color.BLACK)
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        // 1) screenshot, cover + center crop
        if (frame != null) {
            val s = max(W / frame.width.toFloat(), H / frame.height.toFloat()) * zoom
            val dw = frame.width * s
            val dh = frame.height * s
            val cx = W / 2f + offX
            val cy = H / 2f + offY
            val dst = RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
            c.drawBitmap(frame, null, dst, bmpPaint)
        }

        // 2) frame + logo + footer
        c.drawBitmap(overlay, null, Rect(0, 0, W, H), bmpPaint)

        // 3) the two text boxes
        listOf(line1.trim(), line2.trim()).forEachIndexed { i, text ->
            if (text.isEmpty()) return@forEachIndexed
            drawBox(c, i, text)
        }
        return out
    }

    private fun drawBox(c: Canvas, index: Int, text: String) {
        val arabic = isArabic(text)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = if (arabic) arabicFont else latinFont
            textSize = if (arabic) AR_SIZE else LAT_SIZE
            color = if (index == 0) Color.WHITE else PURPLE_TEXT
            textAlign = Paint.Align.CENTER
        }
        val maxBoxW = W - 2 * 70f
        var tw = tp.measureText(text)
        while (tw + 2 * PAD_X > maxBoxW && tp.textSize > 40f) {
            tp.textSize -= 4f
            tw = tp.measureText(text)
        }
        val bw = max(tw + 2 * PAD_X, MIN_BOX_W)
        val cx = W / 2f + if (index == 0) SHIFT else -SHIFT
        val left = (cx - bw / 2f).coerceIn(MARGIN, W - MARGIN - bw)
        val top = TOP + index * (BOX_H + GAP)
        val rect = RectF(left, top, left + bw, top + BOX_H)

        // drop shadow (PSD: black 52%, distance 8, size 62)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(133, 0, 0, 0)
            maskFilter = BlurMaskFilter(30f, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawRoundRect(RectF(rect).apply { offset(0f, 8f) }, RADIUS, RADIUS, shadow)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        if (index == 0) {
            fill.shader = LinearGradient(rect.left, 0f, rect.right, 0f, GRAD_START, GRAD_END, Shader.TileMode.CLAMP)
        } else {
            fill.color = Color.WHITE
        }
        c.drawRoundRect(rect, RADIUS, RADIUS, fill)

        // visually centred text
        val b = Rect()
        tp.getTextBounds(text, 0, text.length, b)
        val y = rect.centerY() - b.exactCenterY()
        c.drawText(text, rect.centerX(), y, tp)
    }
}
