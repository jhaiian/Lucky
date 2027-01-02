package com.jhaiian.lucky.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.jhaiian.lucky.engine.LuckyPlayer
import com.jhaiian.lucky.engine.SubtitleFrame
import com.jhaiian.lucky.engine.SubtitleStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_FRAME = 4096
private const val TEXT_WIDTH = 0.92f
private const val LETTER_SHARE = 0.87f

internal suspend fun LuckyPlayer.withSubtitleLine(
    context: Context,
    picture: Bitmap,
    text: String,
    subtitleMs: Long,
    libass: Boolean,
    look: SubtitleLook,
    scale: Float
): Bitmap = withContext(Dispatchers.Default) {
    val captioned = picture.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(captioned)
    val longest = maxOf(captioned.width, captioned.height)
    val factor = if (longest > MAX_FRAME) MAX_FRAME.toFloat() / longest else 1f
    val frame = if (libass) {
        renderSubtitles(
            subtitleMs,
            (captioned.width * factor).roundToInt(),
            (captioned.height * factor).roundToInt(),
            look.sizePercent / 100f * scale,
            0f,
            true
        )
    } else {
        SubtitleFrame.Empty
    }
    if (frame is SubtitleFrame.Image) {
        val left = frame.x / factor
        val top = frame.y / factor
        val place = RectF(left, top, left + frame.bitmap.width / factor, top + frame.bitmap.height / factor)
        canvas.drawBitmap(frame.bitmap, null, place, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        canvas.drawCaption(text, nativeSubtitleStyle(context, look, scale))
    }
    captioned
}

private fun Canvas.drawCaption(text: String, caption: SubtitleStyle) {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = height * caption.size * LETTER_SHARE
        typeface = if (caption.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    val layout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint, (width * TEXT_WIDTH).roundToInt().coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .build()
    translate((width - layout.width) / 2f, height * (1f - caption.bottomMargin) - layout.height)
    val edge = height * caption.outlineWidth
    if (caption.box) {
        val rows = 0 until layout.lineCount
        val backing = RectF(rows.minOf { layout.getLineLeft(it) }, 0f, rows.maxOf { layout.getLineRight(it) }, layout.height.toFloat())
        backing.inset(-edge, -edge)
        drawRect(backing, Paint().apply { color = caption.outlineColor })
    } else if (edge > 0f) {
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = edge * 2
        paint.color = caption.outlineColor
        layout.draw(this)
    }
    paint.style = Paint.Style.FILL
    paint.color = caption.primaryColor
    if (caption.shadow > 0f) {
        val offset = height * caption.shadow
        paint.setShadowLayer(offset, offset, offset, caption.backColor)
    }
    layout.draw(this)
}
