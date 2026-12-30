package com.jhaiian.lucky.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.glassBar
import com.jhaiian.lucky.ui.theme.LocalLuckyColors

internal enum class AppTab(val labelRes: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    LIBRARY(R.string.nav_library, Icons.Outlined.VideoLibrary, Icons.Rounded.VideoLibrary),
    SEARCH(R.string.nav_search, Icons.Rounded.Search, Icons.Rounded.Search),
    SETTINGS(R.string.nav_settings, Icons.Outlined.Settings, Icons.Rounded.Settings)
}

@Composable
internal fun LuckyNavigationBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = NavigationBarDefaults.windowInsets
) {
    val colors = LocalLuckyColors.current
    NavigationBar(
        modifier = modifier.glassBar(GlassSurface.NAVIGATION, colors.cardBackground),
        containerColor = Color.Transparent,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        windowInsets = windowInsets
    ) {
        AppTab.entries.forEach { item ->
            val active = item == selected
            NavigationBarItem(
                selected = active,
                onClick = { onSelect(item) },
                icon = { Icon(if (active) item.selectedIcon else item.icon, contentDescription = null) },
                label = {
                    Text(
                        stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.primary,
                    selectedTextColor = colors.primary,
                    indicatorColor = colors.primary.copy(alpha = 0.16f),
                    unselectedIconColor = colors.secondaryText,
                    unselectedTextColor = colors.secondaryText
                )
            )
        }
    }
}
