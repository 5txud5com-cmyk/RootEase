package io.rootease.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.ui.graphics.vector.ImageVector
import io.rootease.R

enum class RootEaseDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
) {
    DIAGNOSTICS("diagnostics", R.string.nav_diagnostics, Icons.Outlined.HealthAndSafety),
    BANKS("banks", R.string.nav_banks, Icons.Outlined.AccountBalance),
    PLUGINS("plugins", R.string.nav_plugins, Icons.Outlined.Extension),
    TOOLS("tools", R.string.nav_tools, Icons.Outlined.Build),
    SETTINGS("settings", R.string.nav_settings, Icons.Outlined.Settings)
}
