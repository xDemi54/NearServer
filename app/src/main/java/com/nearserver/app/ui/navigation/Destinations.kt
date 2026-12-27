package com.nearserver.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.ui.graphics.vector.ImageVector
import com.nearserver.app.R

/** Top-level sections shown in the bottom navigation bar. */
enum class Destination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    DASHBOARD("dashboard", R.string.tab_dashboard, Icons.Rounded.Dns),
    FILES("files", R.string.tab_files, Icons.Rounded.Folder),
}
