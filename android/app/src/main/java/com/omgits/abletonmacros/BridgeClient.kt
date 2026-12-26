package com.omgits.abletonmacros

import androidx.compose.runtime.Stable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Stable
class BridgeClient {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val reconnectExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "cowbleton-reconnect").apply { isDaemon = true }
    }

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var userDisconnected: Boolean = true
    @Volatile
    private var lastHost: String? = null
    @Volatile
    private var lastPort: Int = 8765
    @Volatile
    private var lastPin: String = ""
    @Volatile
    private var reconnectAttempt: Int = 0
    @Volatile
    private var reconnectTask: ScheduledFuture<*>? = null

    private val _state = MutableStateFlow(BridgeState())
    val state: StateFlow<BridgeState> = _state

    @Volatile
    private var followAbleton: Boolean = false
    @Volatile
    private var isDemoMode: Boolean = false
    private val demoTapTimes = ArrayDeque<Long>()

    fun setFollowAbleton(enabled: Boolean) {
        followAbleton = enabled
    }

    fun startDemoMode(statusLabel: String = "Demo") {
        cancelReconnect()
        userDisconnected = false
        val prev = webSocket
        webSocket = null
        prev?.close(1000, "demo mode")
        lastSentMs.clear()
        lastLocalEditMs.clear()
        demoTapTimes.clear()
        isDemoMode = true
        _state.value = buildDemoState(statusLabel)
    }

    private val lastSentMs = ConcurrentHashMap<String, Long>()
    private val lastLocalEditMs = ConcurrentHashMap<String, Long>()
    private val sendIntervalMs = 33L       // ~30 Hz max per parameter over Wi-Fi
    private val echoSuppressMs = 150L      // Ignore OSC echo right after local drag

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
                            val pinReq = json.optBoolean("pin_required", false)
                            found["$host:$port"] = DiscoveredBridge(name, host, port, pinReq)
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

    fun connect(host: String, port: Int = 8765, pin: String = "") {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) return
        cancelReconnect()
        isDemoMode = false
        userDisconnected = false
        reconnectAttempt = 0
        lastHost = cleanHost
        lastPort = port
        lastPin = pin.trim()
        lastSentMs.clear()
        lastLocalEditMs.clear()
        openSocket(cleanHost, port, lastPin, isRetry = false)
    }

    private fun openSocket(host: String, port: Int, pin: String, isRetry: Boolean) {
        val prev = webSocket
        webSocket = null
        prev?.cancel()

        val encodedPin = if (pin.isNotEmpty()) java.net.URLEncoder.encode(pin, "UTF-8") else ""
        val url = if (encodedPin.isNotEmpty()) "ws://$host:$port?pin=$encodedPin" else "ws://$host:$port"
        _state.update {
            it.copy(
                reconnecting = isRetry,
                status = if (isRetry) ConnectionStatus.RECONNECTING else ConnectionStatus.CONNECTING,
                statusDetail = "$host:$port",
            )
        }
        val request = Request.Builder().url(url).build()
        val socket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (this@BridgeClient.webSocket !== webSocket) return
                reconnectAttempt = 0
                _state.update {
                    it.copy(
                        connected = true,
                        reconnecting = false,
                        status = ConnectionStatus.CONNECTED,
                        statusDetail = "$host:$port",
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (this@BridgeClient.webSocket !== webSocket) return
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (this@BridgeClient.webSocket !== webSocket) return
                _state.update {
                    it.copy(
                        connected = false,
                        status = ConnectionStatus.ERROR,
                        statusDetail = t.message ?: "",
                    )
                }
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (this@BridgeClient.webSocket !== webSocket) return
                _state.update {
                    it.copy(
                        connected = false,
                        status = ConnectionStatus.DISCONNECTED,
                        statusDetail = "",
                    )
                }
                if (!userDisconnected && code != 4001) {
                    scheduleReconnect()
                }
            }
        })
        webSocket = socket
    }

    private fun scheduleReconnect() {
        if (userDisconnected) return
        val host = lastHost ?: return
        val port = lastPort
        val pin = lastPin
        cancelReconnect()
        val delays = longArrayOf(1L, 2L, 4L, 8L, 15L)
        val delaySec = delays[reconnectAttempt.coerceAtMost(delays.lastIndex)]
        reconnectAttempt++
        _state.update {
            it.copy(
                reconnecting = true,
                status = ConnectionStatus.RECONNECTING,
                statusDetail = "${delaySec}s",
            )
        }
        reconnectTask = reconnectExecutor.schedule({
            if (!userDisconnected) {
                lastLocalEditMs.clear()
                openSocket(host, port, pin, isRetry = true)
            }
        }, delaySec, TimeUnit.SECONDS)
    }

    private fun cancelReconnect() {
        reconnectTask?.cancel(false)
        reconnectTask = null
    }

    fun disconnect() {
        userDisconnected = true
        isDemoMode = false
        cancelReconnect()
        reconnectAttempt = 0
        val prev = webSocket
        webSocket = null
        prev?.close(1000, "user disconnect")
        lastSentMs.clear()
        lastLocalEditMs.clear()
        _state.update {
            it.copy(
                connected = false,
                reconnecting = false,
                demoMode = false,
                status = ConnectionStatus.DISCONNECTED,
                statusDetail = "",
            )
        }
    }

    fun clearNotice() {
        _state.update { it.copy(noticeText = null) }
    }

    fun requestSync() {
        val payload = JSONObject().put("type", "get_state")
        webSocket?.send(payload.toString())
    }

    fun selectTrack(trackIndex: Int) {
        _state.update { it.copy(selectedTrackIndex = trackIndex, selectedDeviceIndex = 0) }
    }

    fun selectDevice(deviceIndex: Int) {
        _state.update { it.copy(selectedDeviceIndex = deviceIndex) }
    }

    fun restoreSelection(trackIndex: Int, deviceIndex: Int) {
        _state.update { it.copy(selectedTrackIndex = trackIndex, selectedDeviceIndex = deviceIndex) }
    }

    fun setParam(trackIndex: Int, deviceIndex: Int, paramIndex: Int, value: Float, force: Boolean = false) {
        val clamped = value.coerceIn(0f, 1f)
        val key = "$trackIndex:$deviceIndex:$paramIndex"
        val now = System.currentTimeMillis()
        lastLocalEditMs[key] = now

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
        updateDeviceToggle(trackIndex, deviceIndex, enabled)
        val payload = JSONObject()
            .put("type", "toggle_device")
            .put("track", trackIndex)
            .put("device", deviceIndex)
            .put("enabled", enabled)
        webSocket?.send(payload.toString())
    }

    fun togglePlay() {
        val nextPlaying = !_state.value.isPlaying
        _state.update { it.copy(isPlaying = nextPlaying) }
        val action = if (nextPlaying) "play" else "stop"
        val payload = JSONObject().put("type", "transport").put("action", action)
        webSocket?.send(payload.toString())
    }

    fun sendTransportAction(action: String) {
        when (action) {
            "metronome" -> _state.update { it.copy(metronome = !it.metronome) }
            "loop" -> _state.update { it.copy(loopEnabled = !it.loopEnabled) }
            "record" -> _state.update { it.copy(sessionRecord = !it.sessionRecord) }
        }
        val payload = JSONObject().put("type", "transport").put("action", action)
        webSocket?.send(payload.toString())
    }

    fun setTempo(bpm: Float, force: Boolean = false) {
        val clamped = bpm.coerceIn(20f, 999f)
        val key = "song:tempo"
        val now = System.currentTimeMillis()
        lastLocalEditMs[key] = now
        _state.update { it.copy(tempo = clamped) }
        val lastSent = lastSentMs[key] ?: 0L
        if (!force && (now - lastSent) < sendIntervalMs) return
        lastSentMs[key] = now
        val payload = JSONObject().put("type", "set_tempo").put("tempo", clamped.toDouble())
        webSocket?.send(payload.toString())
    }

    fun tapTempo() {
        if (isDemoMode) {
            val now = System.currentTimeMillis()
            if (demoTapTimes.isNotEmpty() && now - demoTapTimes.last() > 2500L) {
                demoTapTimes.clear()
            }
            demoTapTimes.addLast(now)
            while (demoTapTimes.size > 5) demoTapTimes.removeFirst()
            if (demoTapTimes.size >= 2) {
                val span = (demoTapTimes.last() - demoTapTimes.first()).toFloat()
                val avgInterval = span / (demoTapTimes.size - 1)
                if (avgInterval > 100f) {
                    val bpm = (60000f / avgInterval).coerceIn(40f, 300f)
                    _state.update { it.copy(tempo = bpm) }
                }
            }
            return
        }
        val payload = JSONObject().put("type", "tap_tempo")
        webSocket?.send(payload.toString())
    }

    fun setMaster(field: String, value: Float, force: Boolean = false) {
        val clamped = value.coerceIn(0f, 1f)
        val key = "master:$field"
        val now = System.currentTimeMillis()
        lastLocalEditMs[key] = now
        _state.update {
            when (field) {
                "volume" -> it.copy(masterVolume = clamped)
                "cue" -> it.copy(cueVolume = clamped)
                else -> it
            }
        }
        val lastSent = lastSentMs[key] ?: 0L
        if (!force && (now - lastSent) < sendIntervalMs) return
        lastSentMs[key] = now
        val payload = JSONObject()
            .put("type", "set_master")
            .put("field", field)
            .put("value", clamped.toDouble())
        webSocket?.send(payload.toString())
    }

    fun setReturn(index: Int, field: String, value: Any, force: Boolean = false) {
        val isContinuous = field == "volume" || field == "pan"
        val key = "return:$index:$field"
        val now = System.currentTimeMillis()
        if (isContinuous) {
            lastLocalEditMs[key] = now
        }
        updateReturnLocally(index, field, value)
        if (!force && isContinuous) {
            val lastSent = lastSentMs[key] ?: 0L
            if ((now - lastSent) < sendIntervalMs) return
            lastSentMs[key] = now
        }
        val payload = JSONObject()
            .put("type", "set_return")
            .put("index", index)
            .put("field", field)
            .put("value", value)
        webSocket?.send(payload.toString())
    }

    fun createTrack(trackType: String, name: String = "") {
        if (isDemoMode) {
            _state.update { cur ->
                val idx = (cur.tracks.maxOfOrNull { it.index } ?: -1) + 1
                val label = name.ifBlank {
                    if (trackType == "audio") "Audio ${idx + 1}" else "MIDI ${idx + 1}"
                }
                val color = if (trackType == "audio") "#10E8A8" else "#22D3EE"
                val newTrack = AbletonTrack(
                    index = idx,
                    name = label,
                    type = trackType,
                    colorHex = color,
                    clips = cur.scenes.map { AbletonClip(slot = it.index, name = "", state = "empty") },
                    devices = emptyList(),
                )
                cur.copy(tracks = cur.tracks + newTrack)
            }
            return
        }
        val payload = JSONObject()
            .put("type", "create_track")
            .put("track_type", trackType)
            .put("name", name)
        webSocket?.send(payload.toString())
    }

    fun setMixer(trackIndex: Int, field: String, value: Any, force: Boolean = false) {
        val isContinuous = field == "volume" || field == "pan" || field == "send_a" || field == "send_b"
        val key = "mixer:$trackIndex:$field"
        val now = System.currentTimeMillis()
        if (isContinuous) {
            lastLocalEditMs[key] = now
        }
        updateMixerLocally(trackIndex, field, value)
        if (!force && isContinuous) {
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
        if (isDemoMode) {
            _state.update { cur ->
                val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
                if (tPos < 0) return@update cur
                val track = cur.tracks[tPos]
                val devIdx = (track.devices.maxOfOrNull { it.index } ?: -1) + 1
                val newDev = AbletonDevice(
                    index = devIdx,
                    name = name,
                    enabled = true,
                    params = listOf(
                        MacroParam(1, "Macro 1", 0.5f, "50%"),
                        MacroParam(2, "Macro 2", 0.5f, "50%"),
                        MacroParam(3, "Dry/Wet", 0.5f, "50%"),
                        MacroParam(4, "Output", 0.75f, "75%"),
                    ),
                )
                val updatedTracks = cur.tracks.toMutableList().apply {
                    set(tPos, track.copy(devices = track.devices + newDev))
                }
                cur.copy(
                    tracks = updatedTracks,
                    selectedTrackIndex = trackIndex,
                    selectedDeviceIndex = devIdx,
                )
            }
            return
        }
        val payload = JSONObject()
            .put("type", "load_device")
            .put("track", trackIndex)
            .put("name", name)
            .put("category", category)
        webSocket?.send(payload.toString())
    }

    fun fireClip(trackIndex: Int, slot: Int) {
        if (isDemoMode) {
            _state.update { cur ->
                val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
                if (tPos < 0) return@update cur
                val track = cur.tracks[tPos]
                val updatedClips = track.clips.map { clip ->
                    if (clip.state == "empty") clip
                    else clip.copy(state = if (clip.slot == slot) "playing" else "stopped")
                }
                val updatedTracks = cur.tracks.toMutableList().apply {
                    set(tPos, track.copy(clips = updatedClips))
                }
                cur.copy(tracks = updatedTracks, isPlaying = true)
            }
            return
        }
        val payload = JSONObject()
            .put("type", "fire_clip")
            .put("track", trackIndex)
            .put("slot", slot)
        webSocket?.send(payload.toString())
    }

    fun stopTrackClips(trackIndex: Int) {
        if (isDemoMode) {
            _state.update { cur ->
                val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
                if (tPos < 0) return@update cur
                val track = cur.tracks[tPos]
                val updatedClips = track.clips.map { clip ->
                    if (clip.state == "empty") clip else clip.copy(state = "stopped")
                }
                val updatedTracks = cur.tracks.toMutableList().apply {
                    set(tPos, track.copy(clips = updatedClips))
                }
                cur.copy(tracks = updatedTracks)
            }
            return
        }
        val payload = JSONObject()
            .put("type", "stop_track_clips")
            .put("track", trackIndex)
        webSocket?.send(payload.toString())
    }

    fun stopAllClips() {
        if (isDemoMode) {
            _state.update { cur ->
                val updatedTracks = cur.tracks.map { track ->
                    track.copy(
                        clips = track.clips.map { clip ->
                            if (clip.state == "empty") clip else clip.copy(state = "stopped")
                        }
                    )
                }
                cur.copy(tracks = updatedTracks)
            }
            return
        }
        val payload = JSONObject().put("type", "stop_all_clips")
        webSocket?.send(payload.toString())
    }

    fun fireScene(sceneIndex: Int) {
        if (isDemoMode) {
            _state.update { cur ->
                val updatedTracks = cur.tracks.map { track ->
                    track.copy(
                        clips = track.clips.map { clip ->
                            if (clip.state == "empty") clip
                            else clip.copy(state = if (clip.slot == sceneIndex) "playing" else "stopped")
                        }
                    )
                }
                cur.copy(tracks = updatedTracks, isPlaying = true)
            }
            return
        }
        val payload = JSONObject()
            .put("type", "fire_scene")
            .put("scene", sceneIndex)
        webSocket?.send(payload.toString())
    }

    fun shutdown() {
        disconnect()
        reconnectExecutor.shutdownNow()
        httpClient.dispatcher.executorService.shutdown()
    }

    private fun handleMessage(raw: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (json.optString("type")) {
            "state" -> json.optJSONObject("data")?.let { parseFullState(it) }
            "param_updated" -> {
                val trackIdx = json.optInt("track", -1)
                val deviceIdx = json.optInt("device", -1)
                val paramIdx = json.optInt("param", -1)
                if (trackIdx < 0 || deviceIdx < 0 || paramIdx < 0) return
                val display = json.optString("display", "")
                val key = "$trackIdx:$deviceIdx:$paramIdx"
                val lastEdit = lastLocalEditMs[key] ?: 0L
                if ((System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    updateParamLocally(
                        trackIdx,
                        deviceIdx,
                        paramIdx,
                        json.optDouble("value", 0.0).toFloat(),
                        display,
                    )
                } else if (display.isNotEmpty() && !display.endsWith("%")) {
                    // Refresh real unit label (e.g. "2.4 kHz") without moving the knob mid-drag
                    updateParamDisplayLocally(trackIdx, deviceIdx, paramIdx, display)
                }
            }
            "device_toggled" -> updateDeviceToggle(
                json.optInt("track", -1),
                json.optInt("device", -1),
                json.optBoolean("enabled", true),
            )
            "mixer_updated" -> {
                val trackIdx = json.optInt("track", -1)
                val field = json.optString("field")
                val rawValue = json.opt("value") ?: return
                if (trackIdx < 0 || field.isEmpty()) return
                val isContinuous = field == "volume" || field == "pan" || field == "send_a" || field == "send_b"
                val key = "mixer:$trackIdx:$field"
                val lastEdit = lastLocalEditMs[key] ?: 0L
                if (!isContinuous || (System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    updateMixerLocally(trackIdx, field, rawValue)
                }
            }
            "return_updated" -> {
                val retIdx = json.optInt("index", -1)
                val field = json.optString("field")
                val rawValue = json.opt("value") ?: return
                if (retIdx < 0 || field.isEmpty()) return
                val isContinuous = field == "volume" || field == "pan"
                val key = "return:$retIdx:$field"
                val lastEdit = lastLocalEditMs[key] ?: 0L
                if (!isContinuous || (System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    updateReturnLocally(retIdx, field, rawValue)
                }
            }
            "master_updated" -> {
                val field = json.optString("field")
                val value = json.optDouble("value", 0.85).toFloat().coerceIn(0f, 1f)
                val lastEdit = lastLocalEditMs["master:$field"] ?: 0L
                if ((System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    _state.update {
                        when (field) {
                            "volume" -> it.copy(masterVolume = value)
                            "cue" -> it.copy(cueVolume = value)
                            else -> it
                        }
                    }
                }
            }
            "transport" -> _state.update { it.copy(isPlaying = json.optBoolean("is_playing")) }
            "transport_flags" -> _state.update { cur ->
                cur.copy(
                    metronome = if (json.has("metronome")) json.optBoolean("metronome", cur.metronome) else cur.metronome,
                    loopEnabled = if (json.has("loop_enabled")) json.optBoolean("loop_enabled", cur.loopEnabled) else cur.loopEnabled,
                    sessionRecord = if (json.has("session_record")) json.optBoolean("session_record", cur.sessionRecord) else cur.sessionRecord,
                )
            }
            "selection_updated" -> {
                if (followAbleton) {
                    _state.update { cur ->
                        val nextTrack = if (json.has("track")) json.optInt("track", cur.selectedTrackIndex) else cur.selectedTrackIndex
                        val nextDev = if (json.has("device")) json.optInt("device", cur.selectedDeviceIndex) else 0
                        cur.copy(selectedTrackIndex = nextTrack, selectedDeviceIndex = nextDev)
                    }
                }
            }
            "tempo" -> {
                val lastEdit = lastLocalEditMs["song:tempo"] ?: 0L
                if ((System.currentTimeMillis() - lastEdit) >= echoSuppressMs) {
                    _state.update { it.copy(tempo = json.optDouble("tempo", it.tempo.toDouble()).toFloat()) }
                }
            }
            "notice" -> {
                val msg = json.optString("message").takeIf { it.isNotBlank() }
                if (msg != null) _state.update { it.copy(noticeText = msg) }
            }
            "auth_error" -> {
                val msg = json.optString("message", "Invalid or missing bridge PIN.")
                userDisconnected = true
                cancelReconnect()
                _state.update {
                    it.copy(
                        connected = false,
                        reconnecting = false,
                        status = ConnectionStatus.ERROR,
                        statusDetail = msg,
                        noticeText = msg,
                    )
                }
            }
        }
    }

    private fun isRecentlyEdited(key: String, nowMs: Long): Boolean {
        val lastEdit = lastLocalEditMs[key] ?: return false
        return (nowMs - lastEdit) < echoSuppressMs
    }

    private fun parseFullState(data: JSONObject) {
        val tracksJson = data.optJSONArray("tracks") ?: return
        val nowMs = System.currentTimeMillis()
        val prevState = _state.value
        val prevTracksByIdx = prevState.tracks.associateBy { it.index }

        val tracks = ArrayList<AbletonTrack>(tracksJson.length())
        for (i in 0 until tracksJson.length()) {
            val t = tracksJson.getJSONObject(i)
            val tIdx = t.getInt("index")
            val prevTrack = prevTracksByIdx[tIdx]
            val prevDevsByIdx = prevTrack?.devices?.associateBy { it.index }.orEmpty()

            val devicesJson = t.optJSONArray("devices")
            val devices = ArrayList<AbletonDevice>(devicesJson?.length() ?: 0)
            if (devicesJson != null) {
                for (j in 0 until devicesJson.length()) {
                    val d = devicesJson.getJSONObject(j)
                    val dIdx = d.getInt("index")
                    val prevParamsByIdx = prevDevsByIdx[dIdx]?.params?.associateBy { it.index }.orEmpty()
                    val paramsJson = d.optJSONArray("params")
                    val params = ArrayList<MacroParam>(paramsJson?.length() ?: 0)
                    if (paramsJson != null) {
                        for (k in 0 until paramsJson.length()) {
                            val p = paramsJson.getJSONObject(k)
                            val pIdx = p.getInt("index")
                            val prevParam = prevParamsByIdx[pIdx]
                            val keepLocal = prevParam != null && isRecentlyEdited("$tIdx:$dIdx:$pIdx", nowMs)
                            params.add(
                                MacroParam(
                                    index = pIdx,
                                    name = p.getString("name"),
                                    value = if (keepLocal) prevParam!!.value else p.getDouble("value").toFloat(),
                                    display = if (keepLocal) prevParam!!.display else p.optString("display", ""),
                                )
                            )
                        }
                    }
                    devices.add(
                        AbletonDevice(
                            index = dIdx,
                            name = d.getString("name"),
                            enabled = d.optBoolean("enabled", true),
                            params = params,
                        )
                    )
                }
            }
            val clipsJson = t.optJSONArray("clips")
            val clips = ArrayList<AbletonClip>(clipsJson?.length() ?: 0)
            if (clipsJson != null) {
                for (c in 0 until clipsJson.length()) {
                    val cj = clipsJson.getJSONObject(c)
                    clips.add(
                        AbletonClip(
                            slot = cj.getInt("slot"),
                            name = cj.optString("name", ""),
                            state = cj.optString("state", "empty"),
                            colorHex = cj.optString("color", ""),
                        )
                    )
                }
            }
            val vol = if (prevTrack != null && isRecentlyEdited("mixer:$tIdx:volume", nowMs))
                prevTrack.volume else t.optDouble("volume", 0.85).toFloat()
            val pan = if (prevTrack != null && isRecentlyEdited("mixer:$tIdx:pan", nowMs))
                prevTrack.pan else t.optDouble("pan", 0.0).toFloat()
            val sendA = if (prevTrack != null && isRecentlyEdited("mixer:$tIdx:send_a", nowMs))
                prevTrack.sendA else t.optDouble("send_a", 0.0).toFloat()
            val sendB = if (prevTrack != null && isRecentlyEdited("mixer:$tIdx:send_b", nowMs))
                prevTrack.sendB else t.optDouble("send_b", 0.0).toFloat()

            tracks.add(
                AbletonTrack(
                    index = tIdx,
                    name = t.getString("name"),
                    type = t.optString("type", "midi"),
                    colorHex = t.optString("color", "#D946EF"),
                    volume = vol,
                    pan = pan,
                    sendA = sendA,
                    sendB = sendB,
                    mute = t.optBoolean("mute", false),
                    solo = t.optBoolean("solo", false),
                    arm = t.optBoolean("arm", false),
                    clips = clips,
                    devices = devices,
                )
            )
        }
        val prevReturnsByIdx = prevState.returnTracks.associateBy { it.index }
        val returnsJson = data.optJSONArray("return_tracks")
        val returnTracks = ArrayList<ReturnTrack>(returnsJson?.length() ?: 0)
        if (returnsJson != null) {
            for (r in 0 until returnsJson.length()) {
                val rj = returnsJson.getJSONObject(r)
                val rIdx = rj.optInt("index", r)
                val prevRet = prevReturnsByIdx[rIdx]
                val rVol = if (prevRet != null && isRecentlyEdited("return:$rIdx:volume", nowMs))
                    prevRet.volume else rj.optDouble("volume", 0.75).toFloat()
                val rPan = if (prevRet != null && isRecentlyEdited("return:$rIdx:pan", nowMs))
                    prevRet.pan else rj.optDouble("pan", 0.0).toFloat()
                returnTracks.add(
                    ReturnTrack(
                        index = rIdx,
                        name = rj.optString("name", "Return ${rIdx + 1}"),
                        colorHex = rj.optString("color", if (rIdx == 0) "#9B6BFF" else "#22D3EE"),
                        volume = rVol.coerceIn(0f, 1f),
                        pan = rPan.coerceIn(-1f, 1f),
                        mute = rj.optBoolean("mute", false),
                        solo = rj.optBoolean("solo", false),
                    )
                )
            }
        }
        val scenesJson = data.optJSONArray("scenes")
        val scenes = ArrayList<AbletonScene>(scenesJson?.length() ?: 0)
        if (scenesJson != null) {
            for (s in 0 until scenesJson.length()) {
                val sj = scenesJson.getJSONObject(s)
                scenes.add(AbletonScene(index = sj.getInt("index"), name = sj.optString("name", "Scene ${s + 1}")))
            }
        }
        val availJson = data.optJSONArray("available_devices")
        val available = ArrayList<AvailableDevice>(availJson?.length() ?: 0)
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
        _state.update { cur ->
            // Preserve restored selection when bridge sends an initial empty tracks snapshot
            val safeTrackIdx = if (tracks.isEmpty()) {
                cur.selectedTrackIndex
            } else if (tracks.any { it.index == cur.selectedTrackIndex }) {
                cur.selectedTrackIndex
            } else {
                tracks.first().index
            }
            val safeDevIdx = if (tracks.isEmpty()) {
                cur.selectedDeviceIndex
            } else {
                tracks.firstOrNull { it.index == safeTrackIdx }?.devices
                    ?.let { devs -> if (devs.any { it.index == cur.selectedDeviceIndex }) cur.selectedDeviceIndex else devs.firstOrNull()?.index ?: 0 }
                    ?: cur.selectedDeviceIndex
            }
            val nextTempo = if (isRecentlyEdited("song:tempo", nowMs))
                cur.tempo else data.optDouble("tempo", cur.tempo.toDouble()).toFloat()
            val nextMaster = if (isRecentlyEdited("master:volume", nowMs))
                cur.masterVolume else data.optDouble("master_volume", cur.masterVolume.toDouble()).toFloat()
            val nextCue = if (isRecentlyEdited("master:cue", nowMs))
                cur.cueVolume else data.optDouble("cue_volume", cur.cueVolume.toDouble()).toFloat()

            cur.copy(
                isPlaying = data.optBoolean("is_playing"),
                metronome = if (data.has("metronome")) data.optBoolean("metronome", cur.metronome) else cur.metronome,
                loopEnabled = if (data.has("loop_enabled")) data.optBoolean("loop_enabled", cur.loopEnabled) else cur.loopEnabled,
                sessionRecord = if (data.has("session_record")) data.optBoolean("session_record", cur.sessionRecord) else cur.sessionRecord,
                tempo = nextTempo,
                masterVolume = nextMaster,
                cueVolume = nextCue,
                oscConnected = if (data.has("osc_connected")) data.optBoolean("osc_connected", cur.oscConnected) else cur.oscConnected,
                liveVersion = if (data.has("live_version")) data.optString("live_version", cur.liveVersion) else cur.liveVersion,
                supportsDeviceLoad = if (data.has("supports_device_load")) data.optBoolean("supports_device_load", cur.supportsDeviceLoad) else cur.supportsDeviceLoad,
                tracks = tracks,
                returnTracks = if (returnsJson != null) returnTracks else cur.returnTracks,
                selectedTrackIndex = safeTrackIdx,
                selectedDeviceIndex = safeDevIdx,
                scenes = if (scenes.isNotEmpty()) scenes else cur.scenes,
                availableDevices = if (available.isNotEmpty()) available else cur.availableDevices,
            )
        }
    }

    private fun updateReturnLocally(retIndex: Int, field: String, value: Any) {
        _state.update { cur ->
            val pos = cur.returnTracks.indexOfFirst { it.index == retIndex }
            if (pos < 0) return@update cur
            val ret = cur.returnTracks[pos]
            val next = when (field) {
                "volume" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: ret.volume).coerceIn(0f, 1f)
                    if (v == ret.volume) return@update cur
                    ret.copy(volume = v)
                }
                "pan" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: ret.pan).coerceIn(-1f, 1f)
                    if (v == ret.pan) return@update cur
                    ret.copy(pan = v)
                }
                "mute" -> {
                    val b = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: ret.mute)
                    if (b == ret.mute) return@update cur
                    ret.copy(mute = b)
                }
                "solo" -> {
                    val b = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: ret.solo)
                    if (b == ret.solo) return@update cur
                    ret.copy(solo = b)
                }
                else -> return@update cur
            }
            val updated = cur.returnTracks.toMutableList()
            updated[pos] = next
            cur.copy(returnTracks = updated)
        }
    }

    private fun updateMixerLocally(trackIndex: Int, field: String, value: Any) {
        _state.update { cur ->
            val pos = cur.tracks.indexOfFirst { it.index == trackIndex }
            if (pos < 0) return@update cur
            val track = cur.tracks[pos]
            val next = when (field) {
                "volume" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.volume).coerceIn(0f, 1f)
                    if (v == track.volume) return@update cur
                    track.copy(volume = v)
                }
                "pan" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.pan).coerceIn(-1f, 1f)
                    if (v == track.pan) return@update cur
                    track.copy(pan = v)
                }
                "send_a" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.sendA).coerceIn(0f, 1f)
                    if (v == track.sendA) return@update cur
                    track.copy(sendA = v)
                }
                "send_b" -> {
                    val v = ((value as? Number)?.toFloat() ?: value.toString().toFloatOrNull() ?: track.sendB).coerceIn(0f, 1f)
                    if (v == track.sendB) return@update cur
                    track.copy(sendB = v)
                }
                "mute" -> {
                    val b = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.mute)
                    if (b == track.mute) return@update cur
                    track.copy(mute = b)
                }
                "solo" -> {
                    val b = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.solo)
                    if (b == track.solo) return@update cur
                    track.copy(solo = b)
                }
                "arm" -> {
                    val b = (value as? Boolean) ?: (value.toString().toBooleanStrictOrNull() ?: track.arm)
                    if (b == track.arm) return@update cur
                    track.copy(arm = b)
                }
                else -> return@update cur
            }
            val updatedTracks = cur.tracks.toMutableList()
            updatedTracks[pos] = next
            cur.copy(tracks = updatedTracks)
        }
    }

    private fun updateParamDisplayLocally(
        trackIndex: Int,
        deviceIndex: Int,
        paramIndex: Int,
        display: String,
    ) {
        _state.update { cur ->
            val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
            if (tPos < 0) return@update cur
            val track = cur.tracks[tPos]
            val dPos = track.devices.indexOfFirst { it.index == deviceIndex }
            if (dPos < 0) return@update cur
            val dev = track.devices[dPos]
            val pPos = dev.params.indexOfFirst { it.index == paramIndex }
            if (pPos < 0) return@update cur
            val param = dev.params[pPos]
            if (param.display == display) return@update cur

            val updatedParams = dev.params.toMutableList().apply { set(pPos, param.copy(display = display)) }
            val updatedDevs = track.devices.toMutableList().apply { set(dPos, dev.copy(params = updatedParams)) }
            val updatedTracks = cur.tracks.toMutableList().apply { set(tPos, track.copy(devices = updatedDevs)) }
            cur.copy(tracks = updatedTracks)
        }
    }

    private fun updateParamLocally(
        trackIndex: Int,
        deviceIndex: Int,
        paramIndex: Int,
        value: Float,
        display: String,
    ) {
        val nextDisplay = display.ifEmpty { "${(value * 100).toInt()}%" }
        _state.update { cur ->
            val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
            if (tPos < 0) return@update cur
            val track = cur.tracks[tPos]
            val dPos = track.devices.indexOfFirst { it.index == deviceIndex }
            if (dPos < 0) return@update cur
            val dev = track.devices[dPos]
            val pPos = dev.params.indexOfFirst { it.index == paramIndex }
            if (pPos < 0) return@update cur
            val param = dev.params[pPos]
            if (param.value == value && param.display == nextDisplay) return@update cur

            val updatedParams = dev.params.toMutableList().apply {
                set(pPos, param.copy(value = value, display = nextDisplay))
            }
            val updatedDevs = track.devices.toMutableList().apply { set(dPos, dev.copy(params = updatedParams)) }
            val updatedTracks = cur.tracks.toMutableList().apply { set(tPos, track.copy(devices = updatedDevs)) }
            cur.copy(tracks = updatedTracks)
        }
    }

    private fun updateDeviceToggle(trackIndex: Int, deviceIndex: Int, enabled: Boolean) {
        _state.update { cur ->
            val tPos = cur.tracks.indexOfFirst { it.index == trackIndex }
            if (tPos < 0) return@update cur
            val track = cur.tracks[tPos]
            val dPos = track.devices.indexOfFirst { it.index == deviceIndex }
            if (dPos < 0) return@update cur
            val dev = track.devices[dPos]
            if (dev.enabled == enabled) return@update cur

            val updatedDevs = track.devices.toMutableList().apply { set(dPos, dev.copy(enabled = enabled)) }
            val updatedTracks = cur.tracks.toMutableList().apply { set(tPos, track.copy(devices = updatedDevs)) }
            cur.copy(tracks = updatedTracks)
        }
    }

    private fun buildDemoState(statusDetail: String): BridgeState = BridgeState(
        connected = true,
        reconnecting = false,
        demoMode = true,
        isPlaying = false,
        metronome = false,
        loopEnabled = true,
        sessionRecord = false,
        tempo = 124f,
        masterVolume = 0.85f,
        cueVolume = 0.80f,
        oscConnected = true,
        liveVersion = "Demo 12",
        supportsDeviceLoad = true,
        status = ConnectionStatus.CONNECTED,
        statusDetail = statusDetail,
        scenes = listOf(
            AbletonScene(0, "Intro"),
            AbletonScene(1, "Verse"),
            AbletonScene(2, "Drop"),
            AbletonScene(3, "Outro"),
        ),
        returnTracks = listOf(
            ReturnTrack(0, "A Reverb", "#9B6BFF", 0.72f, 0f),
            ReturnTrack(1, "B Delay", "#22D3EE", 0.65f, 0f),
        ),
        availableDevices = listOf(
            AvailableDevice("EQ Eight", "FX"),
            AvailableDevice("Compressor", "FX"),
            AvailableDevice("Reverb", "FX"),
            AvailableDevice("Delay", "FX"),
            AvailableDevice("Echo", "FX"),
            AvailableDevice("Saturator", "FX"),
            AvailableDevice("Auto Filter", "FX"),
            AvailableDevice("Drum Buss", "FX"),
            AvailableDevice("Wavetable", "Instrumento"),
            AvailableDevice("Operator", "Instrumento"),
            AvailableDevice("Serum (VST3)", "Plugin"),
            AvailableDevice("Valhalla VintageVerb", "Plugin"),
        ),
        tracks = listOf(
            AbletonTrack(
                index = 0,
                name = "Lead Synth",
                type = "midi",
                colorHex = "#D946EF",
                volume = 0.82f,
                pan = 0f,
                sendA = 0.25f,
                sendB = 0.10f,
                clips = listOf(
                    AbletonClip(0, "Pad Intro", "stopped", "#D946EF"),
                    AbletonClip(1, "Arp A", "playing", "#10E8A8"),
                    AbletonClip(2, "Lead Hook", "stopped", "#E879F9"),
                    AbletonClip(3, "Fade Out", "stopped", "#9B6BFF"),
                ),
                devices = listOf(
                    AbletonDevice(
                        index = 0,
                        name = "Audio Effect Rack",
                        enabled = true,
                        params = listOf(
                            MacroParam(1, "Cutoff", 0.65f, "2.4 kHz"),
                            MacroParam(2, "Resonance", 0.30f, "30%"),
                            MacroParam(3, "Drive", 0.45f, "45%"),
                            MacroParam(4, "Reverb", 0.25f, "25%"),
                            MacroParam(5, "Delay Mix", 0.40f, "40%"),
                            MacroParam(6, "Chorus", 0.20f, "20%"),
                            MacroParam(7, "Width", 0.70f, "70%"),
                            MacroParam(8, "Output", 0.85f, "0.0 dB"),
                        ),
                    ),
                    AbletonDevice(
                        index = 1,
                        name = "Echo",
                        enabled = true,
                        params = listOf(
                            MacroParam(1, "Feedback", 0.42f, "42%"),
                            MacroParam(2, "Dry/Wet", 0.35f, "35%"),
                            MacroParam(3, "Filter HP", 0.20f, "180 Hz"),
                            MacroParam(4, "Reverb", 0.15f, "15%"),
                        ),
                    ),
                ),
            ),
            AbletonTrack(
                index = 1,
                name = "Bass",
                type = "midi",
                colorHex = "#22D3EE",
                volume = 0.85f,
                pan = 0f,
                sendA = 0.05f,
                sendB = 0f,
                clips = listOf(
                    AbletonClip(0, "", "empty"),
                    AbletonClip(1, "Sub Pulse", "playing", "#22D3EE"),
                    AbletonClip(2, "Drop Bass", "stopped", "#22D3EE"),
                    AbletonClip(3, "", "empty"),
                ),
                devices = listOf(
                    AbletonDevice(
                        index = 0,
                        name = "Bass Rack",
                        enabled = true,
                        params = listOf(
                            MacroParam(1, "Sub Level", 0.80f, "80%"),
                            MacroParam(2, "Glide", 0.25f, "25%"),
                            MacroParam(3, "Low Pass", 0.50f, "640 Hz"),
                            MacroParam(4, "Saturation", 0.35f, "35%"),
                        ),
                    ),
                ),
            ),
            AbletonTrack(
                index = 2,
                name = "Drums",
                type = "audio",
                colorHex = "#10E8A8",
                volume = 0.80f,
                pan = 0f,
                sendA = 0.15f,
                sendB = 0.20f,
                clips = listOf(
                    AbletonClip(0, "Hat Loop", "stopped", "#10E8A8"),
                    AbletonClip(1, "Main Groove", "playing", "#10E8A8"),
                    AbletonClip(2, "Full Kit", "stopped", "#10E8A8"),
                    AbletonClip(3, "Perc Outro", "stopped", "#10E8A8"),
                ),
                devices = listOf(
                    AbletonDevice(
                        index = 0,
                        name = "Drum Buss",
                        enabled = true,
                        params = listOf(
                            MacroParam(1, "Crunch", 0.30f, "30%"),
                            MacroParam(2, "Boom", 0.45f, "45%"),
                            MacroParam(3, "Transients", 0.60f, "60%"),
                            MacroParam(4, "Dry/Wet", 0.75f, "75%"),
                        ),
                    ),
                ),
            ),
        ),
    )
}
