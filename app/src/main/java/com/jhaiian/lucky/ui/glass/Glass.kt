package com.jhaiian.lucky.ui.glass

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest

@Stable
class GlassBackdrops(
    val source: Backdrop,
    val needsBlur: Boolean = true,
    val layer: LayerBackdrop? = source as? LayerBackdrop
) {
    val copy: CopiedBackdrop? = source as? CopiedBackdrop

    private var watchers by mutableIntStateOf(0)

    val watched: Boolean by derivedStateOf { watchers > 0 }

    internal fun watch() {
        watchers++
    }

    internal fun unwatch() {
        watchers--
    }
}

val LocalGlassBackdrops = staticCompositionLocalOf<GlassBackdrops?> { null }

val LocalInsideGlass = staticCompositionLocalOf { false }

val GlassBarShape = RoundedCornerShape(0.dp)

fun Modifier.recordedFor(backdrops: GlassBackdrops?): Modifier {
    val layer = backdrops?.takeIf { it.watched }?.layer ?: return this
    return layerBackdrop(layer)
}

@Composable
@ReadOnlyComposable
fun insideGlass(color: Color): Color = if (LocalInsideGlass.current) color.copy(alpha = color.alpha * NESTED_ALPHA) else color

@Composable
fun GlassContents(surface: GlassSurface, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInsideGlass provides (LocalInsideGlass.current || glassStyleFor(surface) != null), content = content)
}

@Composable
fun GlassStage(
    backdrop: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    needsBlur: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val layer = if (LocalGlassStyle.current?.live == true) rememberLayerBackdrop() else null
    val backdrops = remember(layer, needsBlur) { layer?.let { GlassBackdrops(it, needsBlur) } }
    Box(modifier, contentAlignment) {
        Box(Modifier.matchParentSize().recordedFor(backdrops), content = backdrop)
        CompositionLocalProvider(LocalGlassBackdrops provides backdrops) { content() }
    }
}

@Composable
fun GlassPanel(
    surface: GlassSurface,
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    contentColor: Color = contentColorFor(color),
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    val style = outerStyleFor(surface)
    Surface(
        modifier = if (style == null) modifier else modifier.glassPanel(style, shape, color.copy(alpha = 1f)),
        shape = shape,
        color = if (style == null) insideGlass(color) else Color.Transparent,
        contentColor = contentColor,
        shadowElevation = if (style == null) elevation else 0.dp
    ) {
        GlassContents(surface, content)
    }
}

@Composable
fun Modifier.luckySurface(
    surface: GlassSurface,
    shape: Shape,
    color: Color,
    castShadow: Boolean = true,
    backing: Color = Color.Transparent
): Modifier {
    val style = outerStyleFor(surface) ?: return clip(shape).background(insideGlass(color))
    return glassPanel(style, shape, color.copy(alpha = 1f), castShadow, backing)
}

@Composable
fun Modifier.glassBar(surface: GlassSurface, color: Color, castShadow: Boolean = true): Modifier {
    val style = glassStyleFor(surface) ?: return background(color)
    return glassPanel(style, GlassBarShape, color.copy(alpha = 1f), castShadow, backing = LocalLuckyColors.current.background)
}

@Composable
fun Modifier.glassPanel(
    style: GlassStyle,
    shape: Shape,
    tint: Color,
    castShadow: Boolean = true,
    backing: Color = Color.Transparent,
    foreground: Color? = null
): Modifier {
    val fixedShape: () -> Shape = remember(shape) { { shape } }
    return glassPanel(style, fixedShape, tint, castShadow, backing, foreground)
}

@Composable
fun Modifier.glassPanel(
    style: GlassStyle,
    shape: () -> Shape,
    tint: Color,
    castShadow: Boolean = true,
    backing: Color = Color.Transparent,
    foreground: Color? = null
): Modifier {
    val backdrops = LocalGlassBackdrops.current?.takeIf { style.live }
    val needsBlur = backdrops?.needsBlur == true
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val strength = rememberTintStrength(style, tint, foreground, backdrops, bounds)
    val effects: BackdropEffectScope.() -> Unit = remember(style, needsBlur) {
        {
            if (style.live) {
                if (style.glossy) vibrancy()
                if (needsBlur && style.blur > 0.dp) blur(style.blur.toPx())
                if (style.lens) refract(style)
            }
        }
    }
    val highlight: () -> Highlight? = remember(style) {
        {
            if (style.highlight <= 0f) {
                null
            } else {
                Highlight(
                    width = HighlightWidth,
                    alpha = style.highlight,
                    style = if (style.glossy) HighlightStyle.Default() else HighlightStyle.Plain()
                )
            }
        }
    }
    val shadow: (() -> Shadow?)? = remember(style, castShadow) {
        if (!castShadow || style.shadow <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            null
        } else {
            { Shadow(radius = ShadowRadius, color = ShadowColor, alpha = style.shadow) }
        }
    }
    val surface: DrawScope.() -> Unit = remember(tint, strength, backing, backdrops) {
        {
            if (backdrops == null) drawRect(backing)
            drawRect(tint, alpha = strength())
        }
    }
    DisposableEffect(backdrops) {
        backdrops?.watch()
        onDispose { backdrops?.unwatch() }
    }
    val tracked = if (backdrops?.copy == null) this else onGloballyPositioned { bounds.value = Rect(it.positionOnScreen(), it.size.toSize()) }
    return tracked.drawBackdrop(
        backdrop = backdrops?.source ?: emptyBackdrop(),
        shape = shape,
        effects = effects,
        highlight = highlight,
        shadow = shadow,
        onDrawSurface = surface
    )
}

@Composable
@ReadOnlyComposable
private fun outerStyleFor(surface: GlassSurface): GlassStyle? = if (LocalInsideGlass.current) null else glassStyleFor(surface)

@Composable
private fun rememberTintStrength(
    style: GlassStyle,
    tint: Color,
    foreground: Color?,
    backdrops: GlassBackdrops?,
    bounds: State<Rect>
): () -> Float {
    val floor = style.tintAlpha(sampling = backdrops != null)
    val copy = backdrops?.copy ?: return remember(floor) { { floor } }
    val plain = style.tintAlpha(sampling = false)
    val colors = LocalLuckyColors.current
    val demands = remember(colors, tint, foreground) { readingDemands(colors, tint, foreground) }
    val strength = remember { Animatable(plain) }
    LaunchedEffect(copy, demands, tint, floor, plain) {
        snapshotFlow { copy.tonesAt(bounds.value)?.let { readableTint(demands, tint, floor, it) } ?: plain }
            .collectLatest { strength.animateTo(it, tween(TINT_SETTLE_MS)) }
    }
    return remember(strength) { { strength.value } }
}

private fun BackdropEffectScope.refract(style: GlassStyle) {
    if (shape !is CornerBasedShape) return
    val maxHeight = size.minDimension / 2f
    if (maxHeight <= 0f) return
    val height = lerp(LensMinHeight.toPx(), LensMaxHeight.toPx(), style.refraction).coerceAtMost(maxHeight)
    val amount = lerp(LensMinAmount.toPx(), LensMaxAmount.toPx(), style.refraction)
    lens(height, amount, depthEffect = style.depth, chromaticAberration = style.fringe)
}

private const val NESTED_ALPHA = 0.5f
private const val TINT_SETTLE_MS = 250
private val HighlightWidth = 1.dp
private val ShadowRadius = 18.dp
private val ShadowColor = Color.Black.copy(alpha = 0.3f)
private val LensMinHeight = 8.dp
private val LensMaxHeight = 28.dp
private val LensMinAmount = 12.dp
private val LensMaxAmount = 64.dp
