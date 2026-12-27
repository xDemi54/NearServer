package com.nearserver.app.core.model

/** Family of a discovered device, used to pick the right casting/control protocol. */
enum class DeviceType {
    CHROMECAST,
    GOOGLE_TV,
    ANDROID_TV,
    FIRE_TV,
    SAMSUNG_TIZEN,
    LG_WEBOS,
    APPLE_TV,
    DLNA_RENDERER,
    GAME_CONSOLE,
    UNKNOWN,
}

/** What a device can do, derived from discovery (SSDP/mDNS) descriptors. */
enum class DeviceCapability {
    CAST_VIDEO,
    CAST_AUDIO,
    CAST_IMAGE,
    DLNA_PLAY,
    AIRPLAY,
    ADB,
    REMOTE_CONTROL,
}

/**
 * A device discovered on the local network (via mDNS/NSD, SSDP/UPnP, or manual IP).
 */
data class NetworkDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val type: DeviceType,
    val model: String? = null,
    val manufacturer: String? = null,
    val capabilities: Set<DeviceCapability> = emptySet(),
    val isOnline: Boolean = true,
    val lastSeenEpoch: Long = System.currentTimeMillis(),
) {
    val supportsCasting: Boolean
        get() = capabilities.any {
            it == DeviceCapability.CAST_VIDEO ||
                it == DeviceCapability.DLNA_PLAY ||
                it == DeviceCapability.AIRPLAY
        }

    val supportsAdb: Boolean get() = DeviceCapability.ADB in capabilities
}
