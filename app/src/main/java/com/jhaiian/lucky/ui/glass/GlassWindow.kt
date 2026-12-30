package com.jhaiian.lucky.ui.glass

import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.jhaiian.lucky.ui.findActivity
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ProvideWindowGlass(content: @Composable () -> Unit) {
    val style = glassStyleFor(GlassSurface.DIALOGS)
    val window = LocalContext.current.findActivity()?.window
    val background = LocalLuckyColors.current.background
    val copy = remember(window, background) { window?.let { WindowCopy(it, background) } }
    CompositionLocalProvider(
        LocalGlassStyle provides style,
        LocalGlassBackdrops provides copy?.let { rememberCopyGlass(style, it) },
        LocalInsideGlass provides false,
        content = content
    )
}

@Stable
private class WindowCopy(private val window: Window, base: Color) : CopiedBackdrop(base) {

    override suspend fun stream(soft: Boolean) {
        val decor = window.peekDecorView() ?: return
        val scale = if (soft) SOFT_SCALE else SHARP_SCALE
        val redraws = Channel<Unit>(Channel.CONFLATED)
        val listener = ViewTreeObserver.OnDrawListener { redraws.trySend(Unit) }
        val buffers = CopyBuffers()
        decor.viewTreeObserver.addOnDrawListener(listener)
        try {
            while (true) {
                val width = (decor.width * scale).roundToInt()
                val height = (decor.height * scale).roundToInt()
                if (width <= 0 || height <= 0) {
                    delay(RETRY_MS)
                    continue
                }
                val bitmap = buffers.next(width, height)
                if (!copyPixels { finished, handler -> PixelCopy.request(window, bitmap, finished, handler) }) {
                    delay(RETRY_MS)
                    continue
                }
                if (buffers.differs(bitmap)) {
                    show(bitmap, screenArea(decor))
                    buffers.swap()
                }
                redraws.receive()
                delay(FRAME_MS)
            }
        } finally {
            decor.viewTreeObserver.removeOnDrawListener(listener)
            clear()
        }
    }

    private fun screenArea(view: View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(Offset(location[0].toFloat(), location[1].toFloat()), Size(view.width.toFloat(), view.height.toFloat()))
    }
}
