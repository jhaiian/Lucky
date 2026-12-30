package com.jhaiian.lucky.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Stable
class AppGlass(
    val scene: LayerBackdrop,
    val behindPages: GlassBackdrops,
    val overPages: GlassBackdrops,
    val overShell: GlassBackdrops
) {
    val dialogs = GlassDialogHost(overPages)
}

@Composable
fun ProvideAppGlass(content: @Composable (AppGlass?) -> Unit) {
    val style = rememberGlassStyle(rememberGlassLook())
    val glass = if (style?.live == true) rememberAppGlass() else null
    CompositionLocalProvider(
        LocalGlassStyle provides style,
        LocalGlassBackdrops provides glass?.behindPages
    ) {
        content(glass)
    }
}

@Composable
private fun rememberAppGlass(): AppGlass {
    val scene = rememberLayerBackdrop()
    val pages = rememberLayerBackdrop()
    val shell = rememberLayerBackdrop()
    val overPages = rememberCombinedBackdrop(scene, pages)
    val overShell = rememberCombinedBackdrop(scene, shell)
    return remember(overPages, overShell) {
        AppGlass(
            scene = scene,
            behindPages = GlassBackdrops(scene, needsBlur = false),
            overPages = GlassBackdrops(overPages, layer = pages),
            overShell = GlassBackdrops(overShell, layer = shell)
        )
    }
}

@Composable
@ReadOnlyComposable
fun pageFill(color: Color): Color = if (LocalGlassStyle.current == null) color else Color.Transparent

@Composable
fun GlassScene(glass: AppGlass?) {
    if (LocalGlassStyle.current == null) return
    val recorded = if (glass == null) Modifier else Modifier.layerBackdrop(glass.scene)
    Box(
        Modifier
            .fillMaxSize()
            .then(recorded)
            .background(LocalLuckyColors.current.background)
    ) {
        GlassGlow()
    }
}

@Composable
private fun GlassGlow() {
    val strength = LocalGlassStyle.current?.ambient ?: 0f
    if (strength <= 0f) return
    val colors = LocalLuckyColors.current
    val alpha = (if (colors.isLight) GLOW_LIGHT_ALPHA else GLOW_DARK_ALPHA) * strength
    val first = colors.primary.copy(alpha = alpha)
    val second = colors.buttonBackground.copy(alpha = alpha * 0.85f)
    val third = lerp(colors.primary, colors.buttonBackground, 0.5f).copy(alpha = alpha * 0.7f)
    Spacer(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val span = size.maxDimension
                if (span <= 0f) return@drawBehind
                drawRect(Brush.radialGradient(listOf(first, Color.Transparent), Offset(size.width * 0.12f, size.height * 0.08f), span * 0.7f))
                drawRect(Brush.radialGradient(listOf(second, Color.Transparent), Offset(size.width * 0.96f, size.height * 0.5f), span * 0.6f))
                drawRect(Brush.radialGradient(listOf(third, Color.Transparent), Offset(size.width * 0.3f, size.height * 0.96f), span * 0.65f))
            }
    )
}

private const val GLOW_DARK_ALPHA = 0.35f
private const val GLOW_LIGHT_ALPHA = 0.27f
