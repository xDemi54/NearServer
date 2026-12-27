package com.nearserver.app.core.model

/** What kind of media a [MediaStream] carries. */
enum class StreamType { VIDEO, AUDIO, IMAGE }

/**
 * An external or sidecar subtitle track (.srt / .vtt). When casting, these are
 * either muxed into the stream or exposed as a separate track URL.
 */
data class SubtitleTrack(
    val uri: String,
    val label: String,
    val language: String? = null,
    val mimeType: String = "text/vtt",
)

/**
 * A single playable item exposed by the server. It may wrap a local file (served
 * with byte-range support over the embedded HTTP server) or an external source such
 * as an RTSP camera feed or an HLS URL.
 */
data class MediaStream(
    val token: String,
    val title: String,
    val type: StreamType,
    val mimeType: String,
    val sourcePath: String? = null,
    val remoteUrl: String? = null,
    val sizeBytes: Long = -1L,
    val durationMs: Long = -1L,
    val subtitles: List<SubtitleTrack> = emptyList(),
    // Optional technical metadata shown on the properties screen:
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val bitrateBps: Int = -1,
    val width: Int = -1,
    val height: Int = -1,
) {
    val isRemote: Boolean get() = remoteUrl != null
    val isLocal: Boolean get() = sourcePath != null
}
