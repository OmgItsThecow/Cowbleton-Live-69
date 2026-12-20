package com.omgits.abletonmacros

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class BridgeClient {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var webSocket: WebSocket? = null

    private val _state = MutableStateFlow(BridgeState())
    val state: StateFlow<BridgeState> = _state

    suspend fun discoverBridges(timeoutMs: Int = 1500): List<DiscoveredBridge> =
        withContext(Dispatchers.IO) {
            val found = mutableMapOf<String, DiscoveredBridge>()
            val magic = "ABLETON_MACRO_DISCOVER".toByteArray()
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 400
                val packet = DatagramPacket(
                    magic,
                    magic.size,
                    InetAddress.getByName("255.255.255.255"),
                    8766,
                )
                runCatching { socket.send(packet) }

                val end = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(1024)
                while (System.currentTimeMillis() < end) {
                    try {
                        val resp = DatagramPacket(buf, buf.size)
                        socket.receive(resp)
                        val json = JSONObject(String(resp.data, 0, resp.length))
                        if (json.optString("service") == "ableton-macro-bridge") {
                            val host = resp.address.hostAddress ?: continue
                            val port = json.optInt("ws_port", 8765)
                            val name = json.optString("name", host)
                            found["$host:$port"] = DiscoveredBridge(name, host, port)
                        }
                    } catch (_: SocketTimeoutException) {
                        // continue until timeout
                    } catch (_: Exception) {
                        break
                    }
                }
            }
            found.values.toList()
        }

    fun connect(host: String, port: Int = 8765) {
        disconnect()
        val url = "ws://$host:$port"
        _state.value = _state.value.copy(statusText = "Conectando a $url...")
        val request = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.value = _state.value.copy(connected = true, statusText = "Conectado ($host:$port)")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = _state.value.copy(
                    connected = false,
                    statusText = "Error: ${t.message ?: "conexión fallida"}",
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = _state.value.copy(connected = false, statusText = "Desconectado")
            }
        })
    }

    fun disconnect() {
        webSocket?.close(1000, "user disconnect")
        webSocket = null
        lastSentMs.clear()
        lastLocalEditMs.clear()
        _state.value = _state.value.copy(connected = false, statusText = "Desconectado")
    }

    fun selectTrack(trackIndex: Int) {
        _state.value = _state.value.copy(selectedTrackIndex = trackIndex, selectedDeviceIndex = 0)
    }

    fun selectDevice(deviceIndex: Int) {
        _state.value = _state.value.copy(selectedDeviceIndex = deviceIndex)
    }

    private val lastSentMs = ConcurrentHashMap<String, Long>()
    private val lastLocalEditMs = ConcurrentHashMap<String, Long>()
    private val sendIntervalMs = 33L       // ~30 Hz max per parameter over Wi-Fi
    private val echoSuppressMs = 150L      // Ignore OSC echo right after local drag

    fun setParam(trackIndex: Int, deviceIndex: Int, paramIndex: Int, value: Float, force: Boolean = false) {
        val clamped = value.coerceIn(0f, 1f)
        val key = "$trackIndex:$deviceIndex:$paramIndex"
        val now = System.currentTimeMillis()
        lastLocalEditMs[key] = now

        // Immediate local UI feedback for zero-latency feel
        updateParamLocally(trackIndex, deviceIndex, paramIndex, clamped, "${(clamped * 100).toInt()}%")

        val lastSent = lastSentMs[key] ?: 0L
        if (!force && (now - lastSent) < sendIntervalMs) {
            return
        }
        lastSentMs[key] = now

        val payload = JSONObject()
            .put("type", "set_param")
            .put("track", trackIndex)
            .put("device", deviceIndex)
            .put("param", paramIndex)
            .put("value", clamped.toDouble())
        webSocket?.send(payload.toString())
    }

    fun toggleDevice(trackIndex: Int, deviceIndex: Int, enabled: Boolean) {
        val payload = JSONObject()
            .put("type", "toggle_device")
            .put("track", trackIndex)
            .put("device", deviceIndex)
            .put("enabled", enabled)
        webSocket?.send(payload.toString())
    }

    fun togglePlay() {
        val action = if (_state.value.isPlaying) "stop" else "play"
        val payload = JSONObject().put("type", "transport").put("action", action)
        webSocket?.send(payload.toString())
    }

    fun createTrack(trackType: String, name: String = "") {
        val payload = JSONObject()
            .put("type", "create_track")
            .put("track_type", trackType)
            .put("name", name)
        webSocket?.send(payload.toString())
    }

    fun setMixer(trackIndex: Int, field: String, value: Any, force: Boolean = false) {
        updateMixerLocally(trackIndex, field, value)
        if (!force && (field == "volume" || field == "pan")) {
            val key = "mixer:$trackIndex:$field"
            val now = System.currentTimeMillis()
            val lastSent = lastSentMs[key] ?: 0L
            if ((now - lastSent) < sendIntervalMs) return
            lastSentMs[key] = now
        }
        val payload = JSONObject()
            .put("type", "set_mixer")
            .put("track", trackIndex)
            .put("field", field)
            .put("value", value)
        webSocket?.send(payload.toString())
    }

    fun loadDevice(trackIndex: Int, name: String, category: String) {
        val payload = JSONObject()
            .put("type", "load_device")
            .put("track", trackIndex)
            .put("name", name)
            .put("category", category)
        webSocket?.send(payload.toString())
    }

    fun fireClip(trackIndex: Int, slot: Int) {
        val payload = JSONObject()
            .put("type", "fire_clip")
            .put("track", trackIndex)
            .put("slot", slot)
        webSocket?.send(payload.toString())
    }

    fun stopTrackClips(trackIndex: Int) {
        val payload = JSONObject()
            .put("type", "stop_track_clips")
            .put("track", trackIndex)
        webSocket?.send(payload.toString())
    }

    fun fireScene(sceneIndex: Int) {
        val payload = JSONObject()
            .put("type", "fire_scene")
            .put("scene", sceneIndex)
        webSocket?.send(payload.toString())
    }

    private fun handleMessage(raw: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (json.optString("type")) {
            "state" -> parseFullState(json.getJSONObject("data"))
            "param_updated" -> {
                val trackIdx = json.getInt("track")
                val deviceIdx = json.getInt("device")
                val paramIdx = json.getInt("param")
                val key = "$trackIdx:$deviceIdx:$paramIdx"
                val lastEdit = lastLocalEditMs[key] ?: 0L
                if ((System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    updateParamLocally(
                        trackIdx,
                        deviceIdx,
                        paramIdx,
                        json.getDouble("value").toFloat(),
                        json.optString("display", ""),
                    )
                }
            }
            "device_toggled" -> updateDeviceToggle(
                json.getInt("track"),
                json.getInt("device"),
                json.getBoolean("enabled"),
            )
            "mixer_updated" -> updateMixerLocally(
                json.getInt("track"),
                json.getString("field"),
                json.get("value"),
            )
            "transport" -> _state.value = _state.value.copy(isPlaying = json.optBoolean("is_playing"))
        }
    }

    private fun parseFullState(data: JSONObject) {
        val tracksJson = data.optJSONArray("tracks") ?: return
        val tracks = mutableListOf<AbletonTrack>()
        for (i in 0 until tracksJson.length()) {
            val t = tracksJson.getJSONObject(i)
            val devicesJson = t.optJSONArray("devices")
            val devices = mutableListOf<AbletonDevice>()
            if (devicesJson != null) {
                for (j in 0 until devicesJson.length()) {
                    val d = devicesJson.getJSONObject(j)
                    val paramsJson = d.optJSONArray("params")
                    val params = mutableListOf<MacroParam>()
                    if (paramsJson != null) {
                        for (k in 0 until paramsJson.length()) {
                            val p = paramsJson.getJSONObject(k)
                            params.add(
                                MacroParam(
                                    index = p.getInt("index"),
                                    name = p.getString("name"),
                                    value = p.getDouble("value").toFloat(),
                                    display = p.optString("display", ""),
                                )
                            )
                        }
                    }
                    devices.add(
                        AbletonDevice(
                            index = d.getInt("index"),
                            name = d.getString("name"),
                            enabled = d.optBoolean("enabled", true),
                            params = params,
                        )
                    )
                }
            }
            val clipsJson = t.optJSONArray("clips")
            val clips = mutableListOf<AbletonClip>()
            if (clipsJson != null) {
                for (c in 0 until clipsJson.length()) {
                    val cj = clipsJson.getJSONObject(c)
                    clips.add(
                        AbletonClip(
                            slot = cj.getInt("slot"),
                            name = cj.optString("name", ""),
                            state = cj.optString("state", "empty"),
                        )
                    )
                }
            }
            tracks.add(
                AbletonTrack(
                    index = t.getInt("index"),
                    name = t.getString("name"),
                    type = t.optString("type", "midi"),
                    colorHex = t.optString("color", "#FF9800"),
                    volume = t.optDouble("volume", 0.85).toFloat(),
                    pan = t.optDouble("pan", 0.0).toFloat(),
                    mute = t.optBoolean("mute", false),
                    solo = t.optBoolean("solo", false),
                    arm = t.optBoolean("arm", false),
                    clips = clips,
                    devices = devices,
                )
            )
        }
        val scenesJson = data.optJSONArray("scenes")
        val scenes = mutableListOf<AbletonScene>()
        if (scenesJson != null) {
            for (s in 0 until scenesJson.length()) {
                val sj = scenesJson.getJSONObject(s)
                scenes.add(AbletonScene(index = sj.getInt("index"), name = sj.optString("name", "Scene ${s + 1}")))
            }
        }
        val availJson = data.optJSONArray("available_devices")
        val available = mutableListOf<AvailableDevice>()
        if (availJson != null) {
            for (i in 0 until availJson.length()) {
                val a = availJson.getJSONObject(i)
                available.add(
                    AvailableDevice(
                        name = a.getString("name"),
                        category = a.optString("category", "FX"),
                    )
                )
            }
        }
        val curTrackIdx = _state.value.selectedTrackIndex
        val safeTrackIdx = if (tracks.any { it.index == curTrackIdx }) curTrackIdx
            else tracks.firstOrNull()?.index ?: 0
        val curDevIdx = _state.value.selectedDeviceIndex
        val safeDevIdx = tracks.firstOrNull { it.index == safeTrackIdx }?.devices
            ?.let { devs -> if (devs.any { it.index == curDevIdx }) curDevIdx else devs.firstOrNull()?.index ?: 0 }
            ?: 0
        _state.value = _state.value.copy(
            isPlaying = data.optBoolean("is_playing"),
            tempo = data.optDouble("tempo", 120.0).toFloat(),
            tracks = tracks,
            selectedTrackIndex = safeTrackIdx,
            selectedDeviceIndex = safeDevIdx,
            scenes = if (scenes.isNotEmpty()) scenes else _state.value.scenes,
            availableDevices = if (available.isNotEmpty()) available else _state.value.availableDevices,
        )
    }

    private fun updateMixerLocally(trackIndex: Int, field: String, value: Any) {
        val updatedTracks = _state.value.tracks.map { track ->
            if (track.index != trackIndex) track
            else when (field) {
                "volume" -> {
                    val v = (value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.volume
                    track.copy(volume = v.coerceIn(0f, 1f))
                }
                "pan" -> {
                    val v = (value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.pan
                    track.copy(pan = v.coerceIn(-1f, 1f))
                }
                "mute" -> track.copy(mute = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.mute))
                "solo" -> track.copy(solo = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.solo))
                "arm" -> track.copy(arm = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.arm))
                else -> track
            }
        }
        _state.value = _state.value.copy(tracks = updatedTracks)
    }

    private fun updateParamLocally(
        trackIndex: Int,
        deviceIndex: Int,
        paramIndex: Int,
        value: Float,
        display: String,
    ) {
        val updatedTracks = _state.value.tracks.map { track ->
            if (track.index != trackIndex) track
            else track.copy(
                devices = track.devices.map { dev ->
                    if (dev.index != deviceIndex) dev
                    else dev.copy(
                        params = dev.params.map { param ->
                            if (param.index != paramIndex) param
                            else param.copy(value = value, display = display.ifEmpty { "${(value * 100).toInt()}%" })
                        }
                    )
                }
            )
        }
        _state.value = _state.value.copy(tracks = updatedTracks)
    }

    private fun updateDeviceToggle(trackIndex: Int, deviceIndex: Int, enabled: Boolean) {
        val updatedTracks = _state.value.tracks.map { track ->
            if (track.index != trackIndex) track
            else track.copy(
                devices = track.devices.map { dev ->
                    if (dev.index != deviceIndex) dev else dev.copy(enabled = enabled)
                }
            )
        }
        _state.value = _state.value.copy(tracks = updatedTracks)
    }
}
