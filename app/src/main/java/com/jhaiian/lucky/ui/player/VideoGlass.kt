package com.jhaiian.lucky.ui.player

import android.graphics.Bitmap
import android.os.Handler
import android.view.PixelCopy
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import com.jhaiian.lucky.ui.glass.CopiedBackdrop
import com.jhaiian.lucky.ui.glass.CopyBuffers
import com.jhaiian.lucky.ui.glass.GlassStyle
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.copyPixels
import com.jhaiian.lucky.ui.glass.glassPanel
import com.jhaiian.lucky.ui.glass.glassStyleFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Stable
internal class VideoCopy : CopiedBackdrop(Color.Black) {

    private var surface: Surface? = null

    @Volatile
    private var area = Rect.Zero

    @Synchronized
    fun attach(surface: Surface?) {
        this.surface = surface
    }

    fun place(coordinates: LayoutCoordinates) {
        area = Rect(coordinates.positionOnScreen(), coordinates.size.toSize())
    }

    override suspend fun stream(soft: Boolean) {
        val scale = if (soft) SOFT_SCALE else SHARP_SCALE
        val buffers = CopyBuffers()
        withContext(Dispatchers.Default) {
            try {
                while (true) {
                    val target = area
                    val width = (target.width * scale).roundToInt()
                    val height = (target.height * scale).roundToInt()
                    val bitmap = if (width > 0 && height > 0) buffers.next(width, height) else null
                    if (bitmap == null || !copyPixels { finished, handler -> request(bitmap, finished, handler) }) {
                        clear()
                        delay(RETRY_MS)
                        continue
                    }
                    val changed = empty || buffers.differs(bitmap)
                    if (changed) {
                        show(bitmap, target)
                        buffers.swap()
                    }
                    delay(if (changed) FRAME_MS else RETRY_MS)
                }
            } finally {
                clear()
            }
        }
    }

    @Synchronized
    private fun request(bitmap: Bitmap, finished: PixelCopy.OnPixelCopyFinishedListener, handler: Handler) {
        PixelCopy.request(requireNotNull(surface), bitmap, finished, handler)
    }
}

@Composable
internal fun Modifier.playerGlass(style: GlassStyle, shape: Shape): Modifier =
    glassPanel(style, shape, ChromeTint, castShadow = false, foreground = Color.White)

@Composable
internal fun Modifier.overlaySurface(shape: Shape, alpha: Float = 0.62f): Modifier {
    val glass = glassStyleFor(GlassSurface.PLAYER_CONTROLS) ?: return clip(shape).background(Color.Black.copy(alpha = alpha))
    return playerGlass(glass, shape)
}
