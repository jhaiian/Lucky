package com.jhaiian.lucky.ui.glass

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@Stable
abstract class CopiedBackdrop(private val base: Color) : Backdrop {

    private class Frame(val image: ImageBitmap, val area: Rect, val tones: ToneGrid)

    private var frame: Frame? by mutableStateOf(null)

    protected val empty: Boolean get() = frame == null

    override val isCoordinatesDependent: Boolean = true

    abstract suspend fun stream(soft: Boolean)

    protected fun show(bitmap: Bitmap, area: Rect) {
        frame = Frame(bitmap.asImageBitmap(), area, ToneGrid(bitmap))
    }

    protected fun clear() {
        frame = null
    }

    fun tonesAt(bounds: Rect): ToneRange? {
        val shown = frame ?: return null
        val area = shown.area
        return shown.tones.range(
            Rect(
                (bounds.left - area.left) / area.width,
                (bounds.top - area.top) / area.height,
                (bounds.right - area.left) / area.width,
                (bounds.bottom - area.top) / area.height
            )
        )
    }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        val shown = frame ?: return
        val position = coordinates?.takeIf { it.isAttached }?.positionOnScreen() ?: return
        val bleed = BaseBleed.toPx()
        drawRect(base, Offset(-bleed, -bleed), Size(size.width + bleed * 2, size.height + bleed * 2))
        translate(shown.area.left - position.x, shown.area.top - position.y) {
            drawImage(shown.image, dstSize = IntSize(shown.area.width.roundToInt(), shown.area.height.roundToInt()))
        }
    }

    protected companion object {
        const val SOFT_SCALE = 0.25f
        const val SHARP_SCALE = 0.5f
        const val FRAME_MS = 33L
        const val RETRY_MS = 250L
    }
}

@Composable
fun rememberCopyGlass(style: GlassStyle?, copy: CopiedBackdrop): GlassBackdrops? {
    val live = style?.live == true
    val soft = style == null || style.blur >= SoftBlur
    val backdrops = remember(copy) { GlassBackdrops(copy) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(copy, live, soft, lifecycle) {
        if (!live) return@LaunchedEffect
        snapshotFlow { backdrops.watched }.collectLatest { watched ->
            if (watched) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { copy.stream(soft) }
        }
    }
    return backdrops.takeIf { live }
}

internal class CopyBuffers {
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var index = 0

    fun next(width: Int, height: Int): Bitmap =
        bitmaps[index]?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmaps[index] = it }

    fun differs(bitmap: Bitmap): Boolean = bitmaps[1 - index]?.let(bitmap::sameAs) != true

    fun swap() {
        index = 1 - index
    }
}

internal suspend fun copyPixels(request: (PixelCopy.OnPixelCopyFinishedListener, Handler) -> Unit): Boolean =
    suspendCancellableCoroutine { continuation ->
        try {
            request(
                PixelCopy.OnPixelCopyFinishedListener { result -> continuation.resume(result == PixelCopy.SUCCESS) },
                Handler(Looper.getMainLooper())
            )
        } catch (_: IllegalArgumentException) {
            continuation.resume(false)
        }
    }

private val BaseBleed = 64.dp
private val SoftBlur = 8.dp
