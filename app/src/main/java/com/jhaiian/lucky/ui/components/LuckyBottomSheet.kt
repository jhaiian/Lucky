package com.jhaiian.lucky.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.jhaiian.lucky.ui.glass.GlassContents
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.ProvideWindowGlass
import com.jhaiian.lucky.ui.glass.glassPanel
import com.jhaiian.lucky.ui.glass.glassStyleFor
import com.jhaiian.lucky.ui.theme.LocalLuckyColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LuckyBottomSheet(onDismiss: () -> Unit, sheetState: SheetState, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalLuckyColors.current
    val glass = glassStyleFor(GlassSurface.DIALOGS)
    val shape = BottomSheetDefaults.ExpandedShape
    ProvideWindowGlass {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = shape,
            containerColor = if (glass == null) colors.cardBackground else Color.Transparent,
            contentColor = colors.onSurface,
            dragHandle = if (glass == null) ({ BottomSheetDefaults.DragHandle() }) else null,
            contentWindowInsets = { if (glass == null) LuckySheetWindowInsets else WindowInsets(0) }
        ) {
            if (glass == null) {
                content()
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glassPanel(glass, shape, colors.cardBackground)
                        .windowInsetsPadding(LuckySheetWindowInsets)
                ) {
                    BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                    GlassContents(GlassSurface.DIALOGS) { content() }
                }
            }
        }
    }
}
