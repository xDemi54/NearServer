package com.nearserver.app.core.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Abstracts the broad file-access permission needed by the File Manager.
 *  - Android 11+ (API 30+): "All files access" (MANAGE_EXTERNAL_STORAGE), granted via a
 *    system settings screen.
 *  - Android 10 and below: the legacy READ_EXTERNAL_STORAGE runtime permission.
 */
object StoragePermission {

    fun hasAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /** Intent that opens the "All files access" settings for this app (API 30+). */
    fun allFilesAccessIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }

    /** True when the settings route (rather than a runtime request) should be used. */
    val usesSettingsScreen: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
}
