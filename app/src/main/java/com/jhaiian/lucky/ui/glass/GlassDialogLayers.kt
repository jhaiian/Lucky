package com.jhaiian.lucky.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

@Stable
class GlassDialogHost(val backdrops: GlassBackdrops) {
    internal val entries = mutableStateListOf<GlassDialogEntry>()
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
}

internal class GlassDialogEntry(val layer: GraphicsLayer) {
    var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
}

val LocalGlassDialogHost = staticCompositionLocalOf<GlassDialogHost?> { null }

fun Modifier.glassDialogLayers(host: GlassDialogHost?): Modifier {
    if (host == null) return this
    return onGloballyPositioned { host.coordinates = it }
        .drawWithContent {
            drawContent()
            val root = host.coordinates?.takeIf { it.isAttached } ?: return@drawWithContent
            host.entries.forEach { entry ->
                val source = entry.coordinates?.takeIf { it.isAttached } ?: return@forEach
                val matrix = Matrix()
                root.transformFrom(source, matrix)
                withTransform({ transform(matrix) }) { drawLayer(entry.layer) }
            }
        }
}

@Composable
fun GlassDialogLayer(content: @Composable () -> Unit) {
    val host = LocalGlassDialogHost.current?.takeIf { glassStyleFor(GlassSurface.DIALOGS) != null }
    val entry = if (host == null) null else rememberDialogEntry(host)
    val recorded = if (entry == null) {
        Modifier
    } else {
        Modifier
            .onGloballyPositioned { entry.coordinates = it }
            .drawWithContent { entry.layer.record { this@drawWithContent.drawContent() } }
    }
    CompositionLocalProvider(
        LocalGlassBackdrops provides (host?.backdrops ?: LocalGlassBackdrops.current),
        LocalInsideGlass provides false
    ) {
        Box(recorded) { content() }
    }
}

@Composable
private fun rememberDialogEntry(host: GlassDialogHost): GlassDialogEntry {
    val layer = rememberGraphicsLayer()
    val entry = remember(layer) { GlassDialogEntry(layer) }
    DisposableEffect(host, entry) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
    return entry
}
