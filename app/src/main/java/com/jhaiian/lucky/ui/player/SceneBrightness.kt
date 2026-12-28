package com.jhaiian.lucky.ui.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

private const val SAMPLE_SIZE = 32
private const val SAMPLE_INTERVAL_MS = 250L
private const val DARK_LUMA = 0.05f
private const val BRIGHT_LUMA = 0.32f
private const val SCENE_SMOOTHING = 0.45f
private const val DIM_STEP = 0.02f
private const val DIM_FADE_MS = 700

private class SceneSampler {
    val bitmap: Bitmap = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
    val handler = Handler(Looper.getMainLooper())

    suspend fun luma(surface: Surface, region: Rect): Float? {
        if (!surface.isValid || !copy(surface)) return null
        bitmap.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        val left = (region.left * SAMPLE_SIZE).toInt().coerceIn(0, SAMPLE_SIZE - 1)
        val top = (region.top * SAMPLE_SIZE).toInt().coerceIn(0, SAMPLE_SIZE - 1)
        val right = (region.right * SAMPLE_SIZE).toInt().coerceIn(left + 1, SAMPLE_SIZE)
        val bottom = (region.bottom * SAMPLE_SIZE).toInt().coerceIn(top + 1, SAMPLE_SIZE)
        var sum = 0f
        for (y in top until bottom) {
            for (x in left until right) {
                val pixel = pixels[y * SAMPLE_SIZE + x]
                sum += 0.2126f * ((pixel shr 16) and 0xFF) + 0.7152f * ((pixel shr 8) and 0xFF) + 0.0722f * (pixel and 0xFF)
            }
        }
        return sum / ((right - left) * (bottom - top) * 255f)
    }

    private suspend fun copy(surface: Surface): Boolean = suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(surface, bitmap, { result -> continuation.resume(result == PixelCopy.SUCCESS) }, handler)
        } catch (_: IllegalArgumentException) {
            continuation.resume(false)
        }
    }
}

private fun dimFor(luma: Float, strength: Int): Float {
    val darkness = ((BRIGHT_LUMA - luma) / (BRIGHT_LUMA - DARK_LUMA)).coerceIn(0f, 1f)
    return darkness * darkness * (3f - 2f * darkness) * strength / 100f
}

@Composable
internal fun rememberSubtitleDim(surface: () -> Surface?, placement: Placement, enabled: Boolean, strength: Int): State<Float> {
    var target by remember { mutableFloatStateOf(0f) }
    val currentSurface by rememberUpdatedState(surface)
    val region = remember(placement) {
        val rect = placement.rect(1f, 1f)
        Rect(rect.left.coerceIn(0f, 1f), rect.top.coerceIn(0f, 1f), rect.right.coerceIn(0f, 1f), rect.bottom.coerceIn(0f, 1f))
    }
    LaunchedEffect(enabled, strength, region) {
        if (!enabled || strength <= 0 || region.width <= 0f || region.height <= 0f) {
            target = 0f
            return@LaunchedEffect
        }
        val sampler = SceneSampler()
        var scene: Float? = null
        while (true) {
            val luma = currentSurface()?.let { sampler.luma(it, region) }
            if (luma != null) {
                val smoothed = scene?.let { it + (luma - it) * SCENE_SMOOTHING } ?: luma
                scene = smoothed
                val next = dimFor(smoothed, strength)
                if (abs(next - target) >= DIM_STEP || (next == 0f && target != 0f)) target = next
            }
            delay(SAMPLE_INTERVAL_MS)
        }
    }
    return animateFloatAsState(target, tween(DIM_FADE_MS, easing = FastOutSlowInEasing), label = "subtitleDim")
}

internal fun Modifier.sceneDim(dim: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = if (dim() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        val amount = dim()
        if (amount > 0f) drawRect(Color.Black.copy(alpha = amount), blendMode = BlendMode.SrcAtop)
    }
