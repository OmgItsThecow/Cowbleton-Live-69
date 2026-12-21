package com.omgits.abletonmacros

data class MacroParam(
    val index: Int,
    val name: String,
    val value: Float,
    val display: String,
)

data class AbletonDevice(
    val index: Int,
    val name: String,
    val enabled: Boolean,
    val params: List<MacroParam>,
)

data class AvailableDevice(
    val name: String,
    val category: String,
)

data class AbletonClip(
    val slot: Int,
    val name: String,
    val state: String, // "empty", "stopped", "playing", "triggered"
    val colorHex: String = "",
)

data class AbletonScene(
    val index: Int,
    val name: String,
)

data class ReturnTrack(
    val index: Int,
    val name: String,
    val colorHex: String = "#9B6BFF",
    val volume: Float = 0.75f,
    val pan: Float = 0f,
    val mute: Boolean = false,
    val solo: Boolean = false,
)

data class FavoriteMacro(
    val trackIndex: Int,
    val deviceIndex: Int,
    val paramIndex: Int,
    val label: String,
)

data class AbletonTrack(
    val index: Int,
    val name: String,
    val type: String = "midi",
    val colorHex: String,
    val volume: Float = 0.85f,
    val pan: Float = 0f,
    val sendA: Float = 0f,
    val sendB: Float = 0f,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val arm: Boolean = false,
    val clips: List<AbletonClip> = emptyList(),
    val devices: List<AbletonDevice>,
)

data class DiscoveredBridge(
    val name: String,
    val host: String,
    val port: Int,
    val pinRequired: Boolean = false,
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR,
}

data class BridgeState(
    val connected: Boolean = false,
    val reconnecting: Boolean = false,
    val isPlaying: Boolean = false,
    val metronome: Boolean = false,
    val loopEnabled: Boolean = false,
    val sessionRecord: Boolean = false,
    val tempo: Float = 120f,
    val masterVolume: Float = 0.85f,
    val cueVolume: Float = 0.85f,
    val oscConnected: Boolean = false,
    val liveVersion: String = "",
    val tracks: List<AbletonTrack> = emptyList(),
    val returnTracks: List<ReturnTrack> = emptyList(),
    val scenes: List<AbletonScene> = emptyList(),
    val availableDevices: List<AvailableDevice> = emptyList(),
    val selectedTrackIndex: Int = 0,
    val selectedDeviceIndex: Int = 0,
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusDetail: String = "",
    val noticeText: String? = null,
)
