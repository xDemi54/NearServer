package com.nearserver.app.core.model

/**
 * A command the ADB client (phase 3, TV Control module) can send to an Android TV /
 * Google TV / Fire TV over wireless debugging. Modelled as a sealed hierarchy so the
 * executor can exhaustively handle every case.
 */
sealed interface AdbCommand {

    /** Human-readable description for logs and the UI activity feed. */
    val description: String

    /** Connect to an already-trusted device on the ADB daemon port (default 5555). */
    data class Connect(val host: String, val port: Int = 5555) : AdbCommand {
        override val description get() = "Connect $host:$port"
    }

    /** Pair with a device using the Android 11+ pairing code flow. */
    data class Pair(val host: String, val port: Int, val pairingCode: String) : AdbCommand {
        override val description get() = "Pair $host:$port"
    }

    data object Disconnect : AdbCommand {
        override val description get() = "Disconnect"
    }

    /** Run an arbitrary shell command on the device. */
    data class Shell(val command: String) : AdbCommand {
        override val description get() = "shell: $command"
    }

    /** Push and install an APK/APKS/XAPK located at [localApkPath] on this phone. */
    data class InstallApk(val localApkPath: String, val reinstall: Boolean = true) : AdbCommand {
        override val description get() = "Install ${localApkPath.substringAfterLast('/')}"
    }

    data class LaunchApp(val packageName: String) : AdbCommand {
        override val description get() = "Launch $packageName"
    }

    data class ForceStop(val packageName: String) : AdbCommand {
        override val description get() = "Force-stop $packageName"
    }

    data class ClearCache(val packageName: String) : AdbCommand {
        override val description get() = "Clear cache $packageName"
    }

    /** Send a single key event (D-pad, Home, Back, Power, volume…). See [RemoteKey]. */
    data class Key(val keyCode: Int) : AdbCommand {
        override val description get() = "key $keyCode"
    }

    /** Type text into the currently focused field on the TV. */
    data class InputText(val text: String) : AdbCommand {
        override val description get() = "text: ${text.take(24)}"
    }
}

/**
 * Android key codes used by the virtual remote. Values mirror
 * android.view.KeyEvent so they can be sent verbatim via `input keyevent`.
 */
object RemoteKey {
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val BACK = 4
    const val HOME = 3
    const val MENU = 82
    const val POWER = 26
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val VOLUME_MUTE = 164
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_NEXT = 87
    const val MEDIA_PREVIOUS = 88
}
