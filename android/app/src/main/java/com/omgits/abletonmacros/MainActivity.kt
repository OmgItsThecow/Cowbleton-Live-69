package com.omgits.abletonmacros

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val bridgeClient = BridgeClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AbletonLiveTheme {
                AbletonMacrosScreen(bridgeClient)
            }
        }
    }

    override fun onDestroy() {
        bridgeClient.disconnect()
        super.onDestroy()
    }
}

@Composable
fun AbletonMacrosScreen(client: BridgeClient) {
    val state by client.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var availableUpdate by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0f) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            AndroidAppUpdater.checkForUpdate(context)
        }
        result.getOrNull()?.let { info ->
            availableUpdate = info
        }
    }

    availableUpdate?.let { info ->
        AlertDialog(
            onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
            title = { Text("Actualización disponible: v${info.version}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Versión actual: v${AndroidAppUpdater.currentVersion}",
                        color = Color(0xFF9E9EA6),
                        fontSize = 12.sp,
                    )
                    if (info.notes.isNotBlank()) {
                        Text(info.notes.take(400), fontSize = 13.sp)
                    }
                    if (isDownloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { updateProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    updateStatusMessage?.let { msg ->
                        Text(msg, color = Color(0xFFFF2BD6), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        scope.launch {
                            isDownloadingUpdate = true
                            updateProgress = 0f
                            updateStatusMessage = "Descargando APK..."
                            val downloadRes = withContext(Dispatchers.IO) {
                                AndroidAppUpdater.downloadApk(context, info) { downloaded, total ->
                                    if (total > 0L) {
                                        updateProgress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    }
                                }
                            }
                            isDownloadingUpdate = false
                            downloadRes.onSuccess { file ->
                                val installRes = AndroidAppUpdater.installDownloadedApk(context, file)
                                updateStatusMessage = installRes.getOrElse { it.message ?: "Error al instalar" }
                            }.onFailure { err ->
                                updateStatusMessage = err.message ?: "Error al descargar"
                            }
                        }
                    },
                ) {
                    Text(if (isDownloadingUpdate) "Descargando..." else "Descargar e instalar")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        AndroidAppUpdater.setSkippedVersion(context, info.version)
                        availableUpdate = null
                    },
                ) {
                    Text("Omitir")
                }
            },
        )
    }

    var manualHost by remember { mutableStateOf("192.168.1.100") }
    var discovered by remember { mutableStateOf<List<DiscoveredBridge>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var showXyPad by remember { mutableStateOf(false) }
    var xParamIdx by remember { mutableStateOf(0) }
    var yParamIdx by remember { mutableStateOf(1) }
    var expandXMenu by remember { mutableStateOf(false) }
    var expandYMenu by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(3) } // 3=Clips, 1=Mixer, 0=Macros, 2=FX/Plugins
    var selectedCategory by remember { mutableStateOf("Todos") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F1418))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header + Transport
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Cowbleton Live 69", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(state.statusText, color = Color(0xFF9E9EA6), fontSize = 12.sp)
            }
            if (state.connected) {
                Button(
                    onClick = { client.togglePlay() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isPlaying) Color(0xFF00F5B8) else Color(0xFFFF2BD6)
                    ),
                ) {
                    Text(if (state.isPlaying) "STOP" else "PLAY")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!state.connected) {
            // Connection & Auto-Discovery panel
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = manualHost,
                    onValueChange = { manualHost = it },
                    label = { Text("IP de la PC") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { client.connect(manualHost.trim()) }) {
                    Text("Conectar")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    scope.launch {
                        scanning = true
                        discovered = client.discoverBridges()
                        scanning = false
                    }
                },
                enabled = !scanning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (scanning) "Buscando PCs en Wi-Fi..." else "Autodescubrir Ableton en Red Local")
            }

            discovered.forEach { bridge ->
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = { client.connect(bridge.host, bridge.port) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2433)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("${bridge.name} (${bridge.host}:${bridge.port})", color = Color.White)
                }
            }
        } else {
            // Top-level compact navigation tabs
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeTab == 3,
                    onClick = { activeTab = 3 },
                    label = { Text("Clips") },
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("Mixer") },
                )
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("Macros") },
                )
                FilterChip(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    label = { Text("+ FX") },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val activeDeviceParams = state.tracks
                .firstOrNull { it.index == state.selectedTrackIndex }
                ?.devices?.firstOrNull { it.index == state.selectedDeviceIndex }
                ?.params.orEmpty()
            LaunchedEffect(state.selectedTrackIndex, state.selectedDeviceIndex, activeDeviceParams.size) {
                if (activeDeviceParams.isNotEmpty()) {
                    if (xParamIdx >= activeDeviceParams.size) xParamIdx = 0
                    if (yParamIdx >= activeDeviceParams.size) yParamIdx = if (activeDeviceParams.size > 1) 1 else 0
                }
            }

            if (activeTab == 3) {
                ClipsScreen(
                    tracks = state.tracks,
                    scenes = state.scenes,
                    onFireClip = { trackIdx, slot -> client.fireClip(trackIdx, slot) },
                    onStopTrack = { trackIdx -> client.stopTrackClips(trackIdx) },
                    onFireScene = { sceneIdx -> client.fireScene(sceneIdx) },
                )
                return@Column
            }

            if (activeTab == 1) {
                MixerScreen(
                    tracks = state.tracks,
                    selectedTrackIndex = state.selectedTrackIndex,
                    onSelectTrack = { idx ->
                        client.selectTrack(idx)
                        activeTab = 0
                    },
                    onCreateTrack = { type -> client.createTrack(type) },
                    onSetMixer = { trackIdx, field, value -> client.setMixer(trackIdx, field, value) },
                )
                return@Column
            }

            if (activeTab == 2) {
                val categories = listOf("Todos", "FX", "Instrumento", "Plugin")
                val currentTrack = state.tracks.firstOrNull { it.index == state.selectedTrackIndex }
                Text(
                    text = "Agregar a: ${currentTrack?.name ?: "Ningún canal"}",
                    color = Color(0xFFFF2BD6),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val filtered = state.availableDevices.filter {
                    selectedCategory == "Todos" || it.category == selectedCategory
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 140.dp),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered) { dev ->
                        Button(
                            onClick = {
                                if (currentTrack != null) {
                                    client.loadDevice(currentTrack.index, dev.name, dev.category)
                                    activeTab = 0
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF171C24)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(dev.name, color = Color.White, fontSize = 12.sp, maxLines = 1)
                                Text(dev.category, color = Color(0xFF9E9EA6), fontSize = 10.sp)
                            }
                        }
                    }
                }
                return@Column
            }

            // Track selector (Macros view)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.tracks.forEach { track ->
                    FilterChip(
                        selected = track.index == state.selectedTrackIndex,
                        onClick = { client.selectTrack(track.index) },
                        label = { Text(track.name) },
                    )
                }
            }

            val currentTrack = state.tracks.firstOrNull { it.index == state.selectedTrackIndex }
            val currentDevice = currentTrack?.devices?.firstOrNull { it.index == state.selectedDeviceIndex }

            if (currentTrack != null && currentTrack.devices.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    currentTrack.devices.forEach { dev ->
                        FilterChip(
                            selected = dev.index == state.selectedDeviceIndex,
                            onClick = { client.selectDevice(dev.index) },
                            label = { Text(dev.name) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // View mode switcher (Knobs vs XY Pad) + active device ON/OFF toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showXyPad,
                        onClick = { showXyPad = false },
                        label = { Text("Knobs") },
                    )
                    FilterChip(
                        selected = showXyPad,
                        onClick = { showXyPad = true },
                        label = { Text("XY Pad") },
                    )
                }
                if (currentTrack != null && currentDevice != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (currentDevice.enabled) "ON" else "OFF",
                            color = if (currentDevice.enabled) Color(0xFF00F5B8) else Color(0xFF9EA6BD),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = currentDevice.enabled,
                            onCheckedChange = { enabled ->
                                client.toggleDevice(currentTrack.index, currentDevice.index, enabled)
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Macros / FX Knobs grid or XY Pad
            if (currentTrack != null && currentDevice != null) {
                val params = currentDevice.params
                if (showXyPad && params.size >= 2) {
                    val safeX = params.getOrNull(xParamIdx) ?: params[0]
                    val safeY = params.getOrNull(yParamIdx) ?: params[1]

                    // Compact side-by-side X/Y axis pickers (saves vertical space on small screens)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { expandXMenu = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("X: ${safeX.name} ▾", color = Color(0xFFFF2BD6), fontSize = 12.sp, maxLines = 1)
                            }
                            DropdownMenu(expanded = expandXMenu, onDismissRequest = { expandXMenu = false }) {
                                params.forEachIndexed { idx, p ->
                                    DropdownMenuItem(
                                        text = { Text(p.name) },
                                        onClick = {
                                            xParamIdx = idx
                                            expandXMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { expandYMenu = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Y: ${safeY.name} ▾", color = Color(0xFF00E5FF), fontSize = 12.sp, maxLines = 1)
                            }
                            DropdownMenu(expanded = expandYMenu, onDismissRequest = { expandYMenu = false }) {
                                params.forEachIndexed { idx, p ->
                                    DropdownMenuItem(
                                        text = { Text(p.name) },
                                        onClick = {
                                            yParamIdx = idx
                                            expandYMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    XYPad(
                        xLabel = safeX.name,
                        yLabel = safeY.name,
                        xValue = safeX.value,
                        yValue = safeY.value,
                        accentColor = if (currentDevice.enabled) Color(0xFFFF2BD6) else Color(0xFF56607E),
                        onValuesChange = { nx, ny ->
                            client.setParam(currentTrack.index, currentDevice.index, safeX.index, nx)
                            client.setParam(currentTrack.index, currentDevice.index, safeY.index, ny)
                        },
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 140.dp),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(params, key = { it.index }) { param ->
                            RotaryKnob(
                                label = param.name,
                                value = param.value,
                                displayValue = param.display,
                                accentColor = if (currentDevice.enabled) Color(0xFFFF2BD6) else Color(0xFF56607E),
                                onValueChange = { newVal ->
                                    client.setParam(currentTrack.index, currentDevice.index, param.index, newVal)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
