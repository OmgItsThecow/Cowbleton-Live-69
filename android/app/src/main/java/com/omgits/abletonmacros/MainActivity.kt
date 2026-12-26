package com.omgits.abletonmacros

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

@Immutable
data class DeepLinkTarget(val host: String, val port: Int, val pin: String)

private enum class FxCategory {
    ALL,
    FX,
    INSTRUMENT,
    PLUGIN;

    fun matches(rawCategory: String): Boolean = when (this) {
        ALL -> true
        FX -> rawCategory.equals("FX", ignoreCase = true)
        INSTRUMENT -> rawCategory.equals("Instrumento", ignoreCase = true) || rawCategory.equals("Instrument", ignoreCase = true)
        PLUGIN -> rawCategory.equals("Plugin", ignoreCase = true)
    }
}

@Immutable
private data class HeaderSlice(
    val connected: Boolean = false,
    val reconnecting: Boolean = false,
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusDetail: String = "",
    val tempo: Float = 120f,
    val isPlaying: Boolean = false,
)

@Immutable
private data class TransportSlice(
    val metronome: Boolean = false,
    val loopEnabled: Boolean = false,
    val sessionRecord: Boolean = false,
    val oscConnected: Boolean = false,
    val liveVersion: String = "",
)

@Immutable
private data class SelectionSlice(
    val hasTracks: Boolean = false,
    val selectedTrackIndex: Int = 0,
    val selectedDeviceIndex: Int = 0,
)

class MainActivity : ComponentActivity() {
    private val bridgeClient = BridgeClient()
    private val pendingDeepLink = MutableStateFlow<DeepLinkTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLink(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            AbletonLiveTheme {
                val deepLink by pendingDeepLink.collectAsState()
                AbletonMacrosScreen(
                    client = bridgeClient,
                    deepLink = deepLink,
                    onDeepLinkConsumed = { pendingDeepLink.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (!uri.scheme.equals("cowbleton", ignoreCase = true)) return
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) return
        val port = if (uri.port > 0) uri.port else 8765
        val pin = uri.getQueryParameter("pin").orEmpty().trim()
        pendingDeepLink.value = DeepLinkTarget(host, port, pin)
    }

    override fun onDestroy() {
        bridgeClient.shutdown()
        super.onDestroy()
    }
}

@Composable
fun AbletonMacrosScreen(
    client: BridgeClient,
    deepLink: DeepLinkTarget? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val headerFlow = remember(client) {
        client.state.map {
            HeaderSlice(
                connected = it.connected,
                reconnecting = it.reconnecting,
                status = it.status,
                statusDetail = it.statusDetail,
                tempo = it.tempo,
                isPlaying = it.isPlaying,
            )
        }.distinctUntilChanged()
    }
    val header by headerFlow.collectAsState(initial = HeaderSlice())
    val selectionFlow = remember(client) {
        client.state.map {
            SelectionSlice(
                hasTracks = it.tracks.isNotEmpty(),
                selectedTrackIndex = it.selectedTrackIndex,
                selectedDeviceIndex = it.selectedDeviceIndex,
            )
        }.distinctUntilChanged()
    }
    val selection by selectionFlow.collectAsState(initial = SelectionSlice())

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || configuration.screenWidthDp >= 640
    val haptics = LocalHapticFeedback.current
    val prefs = remember { context.getSharedPreferences("cowbleton_prefs", Context.MODE_PRIVATE) }

    // Keep screen awake while connected or reconnecting during a live session
    val keepAwake = header.connected || header.reconnecting
    DisposableEffect(context, keepAwake) {
        val window = (context as? Activity)?.window
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var selectedLanguage by remember {
        mutableStateOf(AppLanguage.fromCode(prefs.getString("app_language", null)))
    }
    var showLanguageDialog by remember { mutableStateOf(selectedLanguage == null) }
    val strings = stringsFor(selectedLanguage)

    fun setLanguage(lang: AppLanguage) {
        selectedLanguage = lang
        prefs.edit().putString("app_language", lang.code).apply()
        showLanguageDialog = false
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { if (selectedLanguage != null) showLanguageDialog = false },
            containerColor = AbletonColors.Surface,
            titleContentColor = AbletonColors.TextPrimary,
            textContentColor = AbletonColors.TextSecondary,
            title = {
                Text(
                    "Choose language / Elige tu idioma",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "You can change this anytime from the top bar.\nPuedes cambiarlo cuando quieras desde la barra superior.",
                        fontSize = 12.sp,
                        color = AbletonColors.TextSecondary,
                    )
                    Button(
                        onClick = { setLanguage(AppLanguage.EN) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.Amber),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("English", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { setLanguage(AppLanguage.ES) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AbletonColors.Violet.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                    ) {
                        Text("Español", color = AbletonColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {},
        )
    }

    var showTempoDialog by remember { mutableStateOf(false) }
    if (showTempoDialog && (header.connected || header.reconnecting)) {
        var tempoDraft by remember(showTempoDialog) { mutableStateOf(header.tempo) }
        var draggingTempo by remember(showTempoDialog) { mutableStateOf(false) }
        LaunchedEffect(header.tempo, draggingTempo) {
            if (!draggingTempo) {
                tempoDraft = header.tempo
            }
        }
        AlertDialog(
            onDismissRequest = { showTempoDialog = false },
            containerColor = AbletonColors.Surface,
            titleContentColor = AbletonColors.TextPrimary,
            textContentColor = AbletonColors.TextSecondary,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.tempoTitle, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${tempoDraft.roundToInt()} BPM",
                        color = AbletonColors.AccentSoft,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Slider(
                        value = tempoDraft.coerceIn(60f, 200f),
                        onValueChange = {
                            draggingTempo = true
                            tempoDraft = it
                            client.setTempo(it, force = false)
                        },
                        onValueChangeFinished = {
                            draggingTempo = false
                            client.setTempo(tempoDraft, force = true)
                        },
                        valueRange = 60f..200f,
                        colors = SliderDefaults.colors(
                            thumbColor = AbletonColors.AccentSoft,
                            activeTrackColor = AbletonColors.Amber,
                            inactiveTrackColor = AbletonColors.SurfaceHeader,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(-5f to "-5", -1f to "-1", 1f to "+1", 5f to "+5").forEach { (delta, label) ->
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val next = (tempoDraft + delta).roundToInt().toFloat().coerceIn(20f, 999f)
                                    tempoDraft = next
                                    client.setTempo(next, force = true)
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                                contentPadding = PaddingValues(vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(label, color = AbletonColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            client.tapTempo()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.Amber),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(strings.tapTempo, color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTempoDialog = false }) {
                    Text(strings.done, color = AbletonColors.AccentSoft, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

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

    if (!showLanguageDialog) {
        availableUpdate?.let { info ->
            AlertDialog(
                onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
                containerColor = AbletonColors.Surface,
                titleContentColor = AbletonColors.TextPrimary,
                textContentColor = AbletonColors.TextSecondary,
                title = { Text("${strings.updateTitle}: v${info.version}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${strings.updateCurrentVersion}: v${AndroidAppUpdater.currentVersion}",
                            color = AbletonColors.TextMuted,
                            fontSize = 12.sp,
                        )
                        if (info.notes.isNotBlank()) {
                            Text(info.notes.take(400), fontSize = 13.sp, color = AbletonColors.TextPrimary)
                        }
                        if (isDownloadingUpdate) {
                            LinearProgressIndicator(
                                progress = { updateProgress },
                                color = AbletonColors.Amber,
                                trackColor = AbletonColors.SurfaceHeader,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        updateStatusMessage?.let { msg ->
                            Text(msg, color = AbletonColors.AccentSoft, fontSize = 12.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isDownloadingUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.Amber),
                        onClick = {
                            scope.launch {
                                isDownloadingUpdate = true
                                updateProgress = 0f
                                updateStatusMessage = strings.updateDownloading
                                val downloadRes = withContext(Dispatchers.IO) {
                                    AndroidAppUpdater.downloadApk(context, info) { downloaded, total ->
                                        if (total > 0L) {
                                            val p = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                            scope.launch(Dispatchers.Main) { updateProgress = p }
                                        }
                                    }
                                }
                                isDownloadingUpdate = false
                                downloadRes.onSuccess { file ->
                                    val installRes = AndroidAppUpdater.installDownloadedApk(context, file)
                                    updateStatusMessage = installRes.getOrElse { it.message ?: strings.updateInstallError }
                                }.onFailure { err ->
                                    updateStatusMessage = err.message ?: strings.updateDownloadError
                                }
                            }
                        },
                    ) {
                        Text(
                            if (isDownloadingUpdate) strings.updateDownloading else strings.updateDownloadInstall,
                            color = Color.White,
                        )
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
                        Text(strings.updateSkip, color = AbletonColors.TextSecondary)
                    }
                },
            )
        }
    }

    var manualHost by remember { mutableStateOf(prefs.getString("last_host", "192.168.1.100") ?: "192.168.1.100") }
    var bridgePin by remember { mutableStateOf(prefs.getString("last_pin", "") ?: "") }
    var discovered by remember { mutableStateOf<List<DiscoveredBridge>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var showXyPad by remember { mutableStateOf(prefs.getBoolean("last_xy_pad", false)) }
    var followAbleton by remember { mutableStateOf(prefs.getBoolean("follow_ableton", false)) }
    var favorites by remember { mutableStateOf(loadFavorites(prefs.getString("favorite_macros", null))) }
    var xParamIdx by remember { mutableStateOf(0) }
    var yParamIdx by remember { mutableStateOf(1) }
    var expandXMenu by remember { mutableStateOf(false) }
    var expandYMenu by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(prefs.getInt("last_tab", 3)) } // 3=Clips, 1=Mixer, 0=Macros, 4=Favs, 2=FX
    var selectedCategory by remember { mutableStateOf(FxCategory.ALL) }

    fun saveFavoritesList(next: List<FavoriteMacro>) {
        favorites = next
        prefs.edit().putString("favorite_macros", saveFavorites(next)).apply()
    }

    fun isFavoriteMacro(trackIdx: Int, devIdx: Int, paramIdx: Int): Boolean =
        favorites.any { it.trackIndex == trackIdx && it.deviceIndex == devIdx && it.paramIndex == paramIdx }

    fun toggleFavoriteMacro(trackIdx: Int, devIdx: Int, paramIdx: Int, label: String) {
        val exists = isFavoriteMacro(trackIdx, devIdx, paramIdx)
        val next = if (exists) {
            favorites.filterNot { it.trackIndex == trackIdx && it.deviceIndex == devIdx && it.paramIndex == paramIdx }
        } else {
            favorites + FavoriteMacro(trackIdx, devIdx, paramIdx, label)
        }
        saveFavoritesList(next)
    }

    // Restore last selected track/device once on launch
    LaunchedEffect(Unit) {
        val lastTrack = prefs.getInt("last_track", 0)
        val lastDevice = prefs.getInt("last_device", 0)
        client.restoreSelection(lastTrack, lastDevice)
    }

    // Sync Follow Ableton preference into BridgeClient
    LaunchedEffect(followAbleton) {
        client.setFollowAbleton(followAbleton)
        prefs.edit().putBoolean("follow_ableton", followAbleton).apply()
    }

    // Auto-connect when launched via cowbleton:// QR code deep link
    LaunchedEffect(deepLink) {
        val target = deepLink ?: return@LaunchedEffect
        manualHost = target.host
        bridgePin = target.pin
        prefs.edit()
            .putString("last_host", target.host)
            .putString("last_pin", target.pin)
            .apply()
        client.connect(target.host, target.port, target.pin)
        onDeepLinkConsumed()
    }

    // Persist tab, track, device, and XY mode (don't overwrite track/device while disconnected/empty)
    LaunchedEffect(activeTab) {
        prefs.edit().putInt("last_tab", activeTab).apply()
    }
    LaunchedEffect(showXyPad) {
        prefs.edit().putBoolean("last_xy_pad", showXyPad).apply()
    }
    LaunchedEffect(selection.hasTracks, selection.selectedTrackIndex, selection.selectedDeviceIndex) {
        if (selection.hasTracks) {
            prefs.edit()
                .putInt("last_track", selection.selectedTrackIndex)
                .putInt("last_device", selection.selectedDeviceIndex)
                .apply()
        }
    }

    fun connectAndRemember(host: String, port: Int = 8765) {
        val clean = host.trim()
        val cleanPin = bridgePin.trim()
        if (clean.isNotEmpty()) {
            prefs.edit()
                .putString("last_host", clean)
                .putString("last_pin", cleanPin)
                .apply()
            manualHost = clean
            client.connect(clean, port, cleanPin)
        }
    }

    val isInSession = header.connected || header.reconnecting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AbletonColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // Studio Header + Transport Bar (scoped to HeaderSlice; never recomposes on knob/fader drag)
        StudioHeaderBar(
            header = header,
            strings = strings,
            isInSession = isInSession,
            onTempoClick = { showTempoDialog = true },
            onLanguageClick = { showLanguageDialog = true },
            onDisconnectClick = remember(client) { { client.disconnect() } },
            onTogglePlay = remember(client, haptics) {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    client.togglePlay()
                }
            },
        )

        // Expanded Transport + AbletonOSC diagnostics bar (scoped to TransportSlice)
        if (isInSession) {
            Spacer(modifier = Modifier.height(6.dp))
            TransportDiagnosticsBar(
                client = client,
                strings = strings,
            )
        }

        // Optional notice banner (scoped to noticeText)
        NoticeBanner(client = client)

        Spacer(modifier = Modifier.height(10.dp))

        if (!isInSession) {
            // Connection & Auto-Discovery Studio Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AbletonColors.Surface)
                    .border(1.dp, AbletonColors.Border, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.connectTitle,
                        color = AbletonColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = strings.connectSubtitle,
                        color = AbletonColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }

                Button(
                    onClick = {
                        scope.launch {
                            scanning = true
                            discovered = client.discoverBridges()
                            scanning = false
                        }
                    },
                    enabled = !scanning,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.Amber),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (scanning) strings.autoDiscovering else strings.autoDiscover,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (discovered.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.pcsFound,
                            color = AbletonColors.AccentSoft,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        discovered.forEach { bridge ->
                            Button(
                                onClick = { connectAndRemember(bridge.host, bridge.port) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, AbletonColors.Violet.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                            ) {
                                Text(
                                    "${if (bridge.pinRequired) "🔒 " else ""}${bridge.name}  ·  ${bridge.host}:${bridge.port}",
                                    color = AbletonColors.TextPrimary,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = manualHost,
                        onValueChange = { manualHost = it },
                        label = { Text(strings.manualIpLabel, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AbletonColors.Amber,
                            unfocusedBorderColor = AbletonColors.Border,
                            focusedLabelColor = AbletonColors.AccentSoft,
                            unfocusedLabelColor = AbletonColors.TextSecondary,
                            focusedTextColor = AbletonColors.TextPrimary,
                            unfocusedTextColor = AbletonColors.TextPrimary,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { connectAndRemember(manualHost) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.border(1.dp, AbletonColors.BorderActive, RoundedCornerShape(10.dp)),
                    ) {
                        Text(strings.connectBtn, color = AbletonColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }

                OutlinedTextField(
                    value = bridgePin,
                    onValueChange = { bridgePin = it },
                    label = { Text(strings.pinLabel, fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AbletonColors.Violet,
                        unfocusedBorderColor = AbletonColors.Border,
                        focusedLabelColor = AbletonColors.AccentSoft,
                        unfocusedLabelColor = AbletonColors.TextMuted,
                        focusedTextColor = AbletonColors.TextPrimary,
                        unfocusedTextColor = AbletonColors.TextPrimary,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedButton(
                    onClick = { client.startDemoMode(strings.demoStatus) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 11.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = strings.tryDemo,
                        color = AbletonColors.AccentSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else {
            SessionWorkspace(
                client = client,
                strings = strings,
                isLandscape = isLandscape,
                activeTab = activeTab,
                onActiveTabChange = { activeTab = it },
                showXyPad = showXyPad,
                onShowXyPadChange = { showXyPad = it },
                followAbleton = followAbleton,
                onFollowAbletonChange = { followAbleton = it },
                favoritesHolder = remember(favorites) { ImmutableListHolder(favorites) },
                isFavorite = ::isFavoriteMacro,
                onToggleFavorite = ::toggleFavoriteMacro,
                xParamIdx = xParamIdx,
                yParamIdx = yParamIdx,
                onXParamChange = { xParamIdx = it },
                onYParamChange = { yParamIdx = it },
                expandXMenu = expandXMenu,
                expandYMenu = expandYMenu,
                onExpandXChange = { expandXMenu = it },
                onExpandYChange = { expandYMenu = it },
                selectedCategory = selectedCategory,
                onSelectCategory = { selectedCategory = it },
            )
        }
    }
}

@Composable
private fun StudioHeaderBar(
    header: HeaderSlice,
    strings: AppStrings,
    isInSession: Boolean,
    onTempoClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onTogglePlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AbletonColors.Surface)
            .border(1.dp, AbletonColors.Border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                header.connected -> AbletonColors.Green
                                header.reconnecting -> AbletonColors.Violet
                                else -> AbletonColors.TextMuted
                            }
                        )
                )
                Text(
                    text = "Cowbleton Live 69",
                    color = AbletonColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val statusLabel = when (header.status) {
                    ConnectionStatus.DISCONNECTED -> strings.statusDisconnected
                    ConnectionStatus.CONNECTING ->
                        if (header.statusDetail.isNotEmpty()) "${strings.statusConnecting} ${header.statusDetail}..."
                        else strings.statusConnecting
                    ConnectionStatus.CONNECTED ->
                        if (header.statusDetail.isNotEmpty()) "${strings.statusConnected} (${header.statusDetail})"
                        else strings.statusConnected
                    ConnectionStatus.RECONNECTING ->
                        if (header.statusDetail.isNotEmpty()) "${strings.reconnecting} (${header.statusDetail})"
                        else strings.reconnecting
                    ConnectionStatus.ERROR ->
                        if (header.statusDetail.isNotEmpty()) "${strings.statusError}: ${header.statusDetail}"
                        else strings.statusError
                }
                Text(
                    text = statusLabel,
                    color = if (header.reconnecting) AbletonColors.Violet else AbletonColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isInSession) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AbletonColors.AccentDim)
                            .border(1.dp, AbletonColors.Violet.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .clickable(onClick = onTempoClick)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "${header.tempo.roundToInt()} BPM",
                            color = AbletonColors.AccentSoft,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AbletonColors.SurfaceHeader)
                    .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onLanguageClick)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = strings.languageCode.uppercase(),
                    color = AbletonColors.AccentSoft,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (isInSession) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AbletonColors.SurfaceHeader)
                        .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDisconnectClick)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", color = AbletonColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onTogglePlay,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (header.isPlaying) AbletonColors.Green else AbletonColors.Amber
                    ),
                ) {
                    Text(
                        text = if (header.isPlaying) strings.stop else strings.play,
                        color = if (header.isPlaying) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportDiagnosticsBar(
    client: BridgeClient,
    strings: AppStrings,
) {
    val haptics = LocalHapticFeedback.current
    val transportFlow = remember(client) {
        client.state.map {
            TransportSlice(
                metronome = it.metronome,
                loopEnabled = it.loopEnabled,
                sessionRecord = it.sessionRecord,
                oscConnected = it.oscConnected,
                liveVersion = it.liveVersion,
            )
        }.distinctUntilChanged()
    }
    val transport by transportFlow.collectAsState(initial = TransportSlice())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TransportChip(
            label = strings.metronome,
            active = transport.metronome,
            activeColor = AbletonColors.Violet,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                client.sendTransportAction("metronome")
            },
        )
        TransportChip(
            label = strings.loop,
            active = transport.loopEnabled,
            activeColor = AbletonColors.Cyan,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                client.sendTransportAction("loop")
            },
        )
        TransportChip(
            label = strings.record,
            active = transport.sessionRecord,
            activeColor = AbletonColors.Red,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                client.sendTransportAction("record")
            },
        )
        TransportChip(
            label = "↶ ${strings.undo}",
            active = false,
            activeColor = AbletonColors.Amber,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                client.sendTransportAction("undo")
            },
        )
        TransportChip(
            label = "↷ ${strings.redo}",
            active = false,
            activeColor = AbletonColors.Amber,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                client.sendTransportAction("redo")
            },
        )
        TransportChip(
            label = strings.captureMidi,
            active = false,
            activeColor = AbletonColors.Green,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                client.sendTransportAction("capture_midi")
            },
        )
        val oscColor = if (transport.oscConnected) AbletonColors.Green else AbletonColors.Red
        val oscText = when {
            transport.oscConnected && transport.liveVersion.isNotBlank() -> "Live ${transport.liveVersion}"
            transport.oscConnected -> strings.oscOk
            else -> strings.oscMissing
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(oscColor.copy(alpha = 0.14f))
                .border(1.dp, oscColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = oscText,
                color = oscColor,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun NoticeBanner(client: BridgeClient) {
    val noticeFlow = remember(client) {
        client.state.map { it.noticeText }.distinctUntilChanged()
    }
    val noticeText by noticeFlow.collectAsState(initial = null)
    noticeText?.let { notice ->
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(AbletonColors.AccentDim)
                .border(1.dp, AbletonColors.Violet.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = notice,
                color = AbletonColors.TextPrimary,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "✕",
                color = AbletonColors.AccentSoft,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { client.clearNotice() },
            )
        }
    }
}

@Composable
private fun SessionWorkspace(
    client: BridgeClient,
    strings: AppStrings,
    isLandscape: Boolean,
    activeTab: Int,
    onActiveTabChange: (Int) -> Unit,
    showXyPad: Boolean,
    onShowXyPadChange: (Boolean) -> Unit,
    followAbleton: Boolean,
    onFollowAbletonChange: (Boolean) -> Unit,
    favoritesHolder: ImmutableListHolder<FavoriteMacro>,
    isFavorite: (Int, Int, Int) -> Boolean,
    onToggleFavorite: (Int, Int, Int, String) -> Unit,
    xParamIdx: Int,
    yParamIdx: Int,
    onXParamChange: (Int) -> Unit,
    onYParamChange: (Int) -> Unit,
    expandXMenu: Boolean,
    expandYMenu: Boolean,
    onExpandXChange: (Boolean) -> Unit,
    onExpandYChange: (Boolean) -> Unit,
    selectedCategory: FxCategory,
    onSelectCategory: (FxCategory) -> Unit,
) {
    val state by client.state.collectAsState()
    val tracksHolder = remember(state.tracks) { ImmutableListHolder(state.tracks) }
    val returnTracksHolder = remember(state.returnTracks) { ImmutableListHolder(state.returnTracks) }
    val scenesHolder = remember(state.scenes) { ImmutableListHolder(state.scenes) }

    val onFireClip = remember(client) { { trackIdx: Int, slot: Int -> client.fireClip(trackIdx, slot) } }
    val onStopTrack = remember(client) { { trackIdx: Int -> client.stopTrackClips(trackIdx) } }
    val onStopAllClips = remember(client) { { client.stopAllClips() } }
    val onFireScene = remember(client) { { sceneIdx: Int -> client.fireScene(sceneIdx) } }
    val onToggleMute = remember(client) { { trackIdx: Int, mute: Boolean -> client.setMixer(trackIdx, "mute", mute, true) } }
    val onToggleSolo = remember(client) { { trackIdx: Int, solo: Boolean -> client.setMixer(trackIdx, "solo", solo, true) } }
    val onRefresh = remember(client) { { client.requestSync() } }
    val onCreateTrack = remember(client) { { type: String -> client.createTrack(type) } }
    val onSetMixer = remember(client) { { trackIdx: Int, field: String, value: Any, force: Boolean -> client.setMixer(trackIdx, field, value, force) } }
    val onSetReturn = remember(client) { { retIdx: Int, field: String, value: Any, force: Boolean -> client.setReturn(retIdx, field, value, force) } }
    val onSetMaster = remember(client) { { field: String, value: Float, force: Boolean -> client.setMaster(field, value, force) } }
    val onSelectTrackLandscape = remember(client) { { idx: Int -> client.selectTrack(idx) } }
    val onSelectTrackPortrait = remember(client, onActiveTabChange) {
        { idx: Int ->
            client.selectTrack(idx)
            onActiveTabChange(0)
        }
    }
    val onLoadDeviceLandscape = remember(client) { { trackIdx: Int, name: String, cat: String -> client.loadDevice(trackIdx, name, cat) } }
    val onLoadDevicePortrait = remember(client, onActiveTabChange) {
        { trackIdx: Int, name: String, cat: String ->
            client.loadDevice(trackIdx, name, cat)
            onActiveTabChange(0)
        }
    }

    val activeDeviceParams = state.tracks
        .firstOrNull { it.index == state.selectedTrackIndex }
        ?.devices?.firstOrNull { it.index == state.selectedDeviceIndex }
        ?.params.orEmpty()
    LaunchedEffect(state.selectedTrackIndex, state.selectedDeviceIndex, activeDeviceParams.size) {
        if (activeDeviceParams.isNotEmpty()) {
            if (xParamIdx >= activeDeviceParams.size) onXParamChange(0)
            if (yParamIdx >= activeDeviceParams.size) onYParamChange(if (activeDeviceParams.size > 1) 1 else 0)
        }
    }

    LaunchedEffect(state.supportsDeviceLoad, activeTab) {
        if (!state.supportsDeviceLoad && activeTab == 2) {
            onActiveTabChange(3)
        }
    }

    // Segmented Top Navigation Bar (hide + FX when bridge does not support browser device loading)
    val tabs = remember(isLandscape, strings, state.supportsDeviceLoad) {
        buildList {
            add(3 to strings.tabClips)
            add(1 to strings.tabMixer)
            if (!isLandscape) add(0 to strings.tabMacros)
            add(4 to strings.tabFavs)
            if (state.supportsDeviceLoad) add(2 to strings.tabFx)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AbletonColors.SurfaceRecessed)
            .border(1.dp, AbletonColors.Border, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { (tabId, label) ->
            val selected = activeTab == tabId || (isLandscape && activeTab == 0 && tabId == 3)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) AbletonColors.Amber else Color.Transparent)
                    .clickable { onActiveTabChange(tabId) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else AbletonColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    val macrosPanel: @Composable () -> Unit = {
        MacrosPanel(
            state = state,
            strings = strings,
            showXyPad = showXyPad,
            onShowXyPadChange = onShowXyPadChange,
            followAbleton = followAbleton,
            onFollowAbletonChange = onFollowAbletonChange,
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            xParamIdx = xParamIdx,
            yParamIdx = yParamIdx,
            onXParamChange = onXParamChange,
            onYParamChange = onYParamChange,
            expandXMenu = expandXMenu,
            expandYMenu = expandYMenu,
            onExpandXChange = onExpandXChange,
            onExpandYChange = onExpandYChange,
            client = client,
        )
    }

    if (isLandscape) {
        // Split-screen tablet / landscape layout: Clips, Mixer, Favs, or FX on left, Macros pinned on right
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.weight(1.15f).fillMaxHeight()) {
                when (activeTab) {
                    1 -> MixerScreen(
                        tracksHolder = tracksHolder,
                        returnTracksHolder = returnTracksHolder,
                        selectedTrackIndex = state.selectedTrackIndex,
                        masterVolume = state.masterVolume,
                        cueVolume = state.cueVolume,
                        strings = strings,
                        onSelectTrack = onSelectTrackLandscape,
                        onCreateTrack = onCreateTrack,
                        onSetMixer = onSetMixer,
                        onSetReturn = onSetReturn,
                        onSetMaster = onSetMaster,
                    )
                    4 -> FavoritesPanel(
                        state = state,
                        favoritesHolder = favoritesHolder,
                        strings = strings,
                        onToggleFavorite = onToggleFavorite,
                        client = client,
                    )
                    2 -> FxBrowserPanel(
                        state = state,
                        strings = strings,
                        selectedCategory = selectedCategory,
                        onSelectCategory = onSelectCategory,
                        onLoadDevice = onLoadDeviceLandscape,
                    )
                    else -> ClipsScreen(
                        tracksHolder = tracksHolder,
                        scenesHolder = scenesHolder,
                        strings = strings,
                        onFireClip = onFireClip,
                        onStopTrack = onStopTrack,
                        onStopAllClips = onStopAllClips,
                        onFireScene = onFireScene,
                        onToggleMute = onToggleMute,
                        onToggleSolo = onToggleSolo,
                        onRefresh = onRefresh,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AbletonColors.SurfaceRecessed.copy(alpha = 0.5f))
                    .border(1.dp, AbletonColors.Border, RoundedCornerShape(14.dp))
                    .padding(10.dp),
            ) {
                macrosPanel()
            }
        }
    } else {
        when (activeTab) {
            3 -> ClipsScreen(
                tracksHolder = tracksHolder,
                scenesHolder = scenesHolder,
                strings = strings,
                onFireClip = onFireClip,
                onStopTrack = onStopTrack,
                onStopAllClips = onStopAllClips,
                onFireScene = onFireScene,
                onToggleMute = onToggleMute,
                onToggleSolo = onToggleSolo,
                onRefresh = onRefresh,
            )
            1 -> MixerScreen(
                tracksHolder = tracksHolder,
                returnTracksHolder = returnTracksHolder,
                selectedTrackIndex = state.selectedTrackIndex,
                masterVolume = state.masterVolume,
                cueVolume = state.cueVolume,
                strings = strings,
                onSelectTrack = onSelectTrackPortrait,
                onCreateTrack = onCreateTrack,
                onSetMixer = onSetMixer,
                onSetReturn = onSetReturn,
                onSetMaster = onSetMaster,
            )
            4 -> FavoritesPanel(
                state = state,
                favoritesHolder = favoritesHolder,
                strings = strings,
                onToggleFavorite = onToggleFavorite,
                client = client,
            )
            2 -> FxBrowserPanel(
                state = state,
                strings = strings,
                selectedCategory = selectedCategory,
                onSelectCategory = onSelectCategory,
                onLoadDevice = onLoadDevicePortrait,
            )
            else -> macrosPanel()
        }
    }
}

@Composable
private fun FxBrowserPanel(
    state: BridgeState,
    strings: AppStrings,
    selectedCategory: FxCategory,
    onSelectCategory: (FxCategory) -> Unit,
    onLoadDevice: (Int, String, String) -> Unit,
) {
    val categories = remember(strings) {
        listOf(
            FxCategory.ALL to strings.catAll,
            FxCategory.FX to strings.catFx,
            FxCategory.INSTRUMENT to strings.catInstrument,
            FxCategory.PLUGIN to strings.catPlugin,
        )
    }
    val currentTrack = state.tracks.firstOrNull { it.index == state.selectedTrackIndex }
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "${strings.addToTrack}: ${currentTrack?.name ?: strings.noTrackSelected}",
            color = AbletonColors.AccentSoft,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            categories.forEach { (catKey, catLabel) ->
                PillChip(
                    label = catLabel,
                    selected = selectedCategory == catKey,
                    onClick = { onSelectCategory(catKey) },
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        val filtered = remember(state.availableDevices, selectedCategory) {
            state.availableDevices.filter { selectedCategory.matches(it.category) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filtered, key = { "${it.category}:${it.name}" }) { dev ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AbletonColors.Surface)
                        .border(1.dp, AbletonColors.Border, RoundedCornerShape(12.dp))
                        .clickable {
                            if (currentTrack != null) {
                                onLoadDevice(currentTrack.index, dev.name, dev.category)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = dev.name,
                        color = AbletonColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(dev.category, color = AbletonColors.TextMuted, fontSize = 10.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MacrosPanel(
    state: BridgeState,
    strings: AppStrings,
    showXyPad: Boolean,
    onShowXyPadChange: (Boolean) -> Unit,
    followAbleton: Boolean,
    onFollowAbletonChange: (Boolean) -> Unit,
    isFavorite: (Int, Int, Int) -> Boolean,
    onToggleFavorite: (Int, Int, Int, String) -> Unit,
    xParamIdx: Int,
    yParamIdx: Int,
    onXParamChange: (Int) -> Unit,
    onYParamChange: (Int) -> Unit,
    expandXMenu: Boolean,
    expandYMenu: Boolean,
    onExpandXChange: (Boolean) -> Unit,
    onExpandYChange: (Boolean) -> Unit,
    client: BridgeClient,
) {
    val haptics = LocalHapticFeedback.current
    var fineMode by remember { mutableStateOf(false) }
    var activeKnobDrags by remember { mutableStateOf(0) }
    // 4-slot macro snapshots (A/B/C/D) keyed by "track:device:slot" -> Map<paramIndex, value>
    var snapshots by remember { mutableStateOf<Map<String, Map<Int, Float>>>(emptyMap()) }
    var activeSnapSlot by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Track selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.tracks.forEach { track ->
                PillChip(
                    label = track.name,
                    selected = track.index == state.selectedTrackIndex,
                    onClick = { client.selectTrack(track.index) },
                )
            }
        }

        val currentTrack = state.tracks.firstOrNull { it.index == state.selectedTrackIndex }
        val currentDevice = currentTrack?.devices?.firstOrNull { it.index == state.selectedDeviceIndex }

        if (currentTrack != null && currentTrack.devices.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                currentTrack.devices.forEach { dev ->
                    PillChip(
                        label = dev.name,
                        selected = dev.index == state.selectedDeviceIndex,
                        selectedColor = AbletonColors.Violet,
                        onClick = { client.selectDevice(dev.index) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AbletonColors.SurfaceRecessed)
                        .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    MiniSegment(strings.knobs, !showXyPad) { onShowXyPadChange(false) }
                    MiniSegment(strings.xyPad, showXyPad) { onShowXyPadChange(true) }
                }

                PillChip(
                    label = if (followAbleton) "● ${strings.followAbleton}" else strings.followAbleton,
                    selected = followAbleton,
                    selectedColor = AbletonColors.Cyan,
                    onClick = { onFollowAbletonChange(!followAbleton) },
                )

                if (!showXyPad) {
                    PillChip(
                        label = strings.fineMode,
                        selected = fineMode,
                        selectedColor = AbletonColors.Violet,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fineMode = !fineMode
                        },
                    )
                }
            }

            if (currentTrack != null && currentDevice != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (currentDevice.enabled) strings.on else strings.off,
                        color = if (currentDevice.enabled) AbletonColors.Green else AbletonColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = currentDevice.enabled,
                        onCheckedChange = { enabled ->
                            client.toggleDevice(currentTrack.index, currentDevice.index, enabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AbletonColors.Amber,
                            uncheckedThumbColor = AbletonColors.TextSecondary,
                            uncheckedTrackColor = AbletonColors.SurfaceHeader,
                            uncheckedBorderColor = AbletonColors.Border,
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (currentTrack != null && currentDevice != null) {
            val params = currentDevice.params
            val devKey = "${currentTrack.index}:${currentDevice.index}"
            LaunchedEffect(devKey) { activeSnapSlot = null }

            // 4-slot Macro Snapshot recall bar (A/B/C/D): tap to recall (or save if empty), hold to overwrite
            if (params.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.snapshotsLabel,
                        color = AbletonColors.TextMuted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                    )
                    listOf("A", "B", "C", "D").forEachIndexed { slotIdx, slotLabel ->
                        val slotKey = "$devKey:$slotIdx"
                        val saved = snapshots[slotKey]
                        val isFilled = saved != null
                        val isActive = activeSnapSlot == slotIdx && isFilled
                        val slotShape = RoundedCornerShape(7.dp)
                        Box(
                            modifier = Modifier
                                .clip(slotShape)
                                .background(
                                    when {
                                        isActive -> AbletonColors.Amber
                                        isFilled -> AbletonColors.AccentDim
                                        else -> AbletonColors.Surface
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = when {
                                        isActive -> AbletonColors.AccentSoft
                                        isFilled -> AbletonColors.Violet.copy(alpha = 0.65f)
                                        else -> AbletonColors.Border
                                    },
                                    shape = slotShape,
                                )
                                .combinedClickable(
                                    onClick = {
                                        if (saved != null) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            saved.forEach { (pIdx, v) ->
                                                client.setParam(currentTrack.index, currentDevice.index, pIdx, v, force = true)
                                            }
                                            activeSnapSlot = slotIdx
                                        } else {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            snapshots = snapshots + (slotKey to params.associate { it.index to it.value })
                                            activeSnapSlot = slotIdx
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        snapshots = snapshots + (slotKey to params.associate { it.index to it.value })
                                        activeSnapSlot = slotIdx
                                    },
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isFilled) "$slotLabel●" else slotLabel,
                                color = when {
                                    isActive -> Color.White
                                    isFilled -> AbletonColors.AccentSoft
                                    else -> AbletonColors.TextSecondary
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = strings.snapshotsHint,
                        color = AbletonColors.TextMuted,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (showXyPad && params.size >= 2) {
                val safeX = params.getOrNull(xParamIdx) ?: params[0]
                val safeY = params.getOrNull(yParamIdx) ?: params[1]

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { onExpandXChange(true) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "X: ${safeX.name} ▾",
                                color = AbletonColors.AccentSoft,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        DropdownMenu(expanded = expandXMenu, onDismissRequest = { onExpandXChange(false) }) {
                            params.forEachIndexed { idx, p ->
                                DropdownMenuItem(
                                    text = { Text(p.name) },
                                    onClick = {
                                        onXParamChange(idx)
                                        onExpandXChange(false)
                                    },
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { onExpandYChange(true) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "Y: ${safeY.name} ▾",
                                color = AbletonColors.Cyan,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        DropdownMenu(expanded = expandYMenu, onDismissRequest = { onExpandYChange(false) }) {
                            params.forEachIndexed { idx, p ->
                                DropdownMenuItem(
                                    text = { Text(p.name) },
                                    onClick = {
                                        onYParamChange(idx)
                                        onExpandYChange(false)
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
                    accentColor = if (currentDevice.enabled) AbletonColors.Amber else AbletonColors.TextMuted,
                    onValuesChange = { nx, ny ->
                        client.setParam(currentTrack.index, currentDevice.index, safeX.index, nx, force = false)
                        client.setParam(currentTrack.index, currentDevice.index, safeY.index, ny, force = false)
                    },
                    onValuesChangeFinished = { nx, ny ->
                        client.setParam(currentTrack.index, currentDevice.index, safeX.index, nx, force = true)
                        client.setParam(currentTrack.index, currentDevice.index, safeY.index, ny, force = true)
                    },
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 136.dp),
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = activeKnobDrags == 0,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(params, key = { "${currentTrack.index}:${currentDevice.index}:${it.index}" }) { param ->
                        val fav = isFavorite(currentTrack.index, currentDevice.index, param.index)
                        RotaryKnob(
                            label = param.name,
                            value = param.value,
                            displayValue = param.display,
                            accentColor = AbletonColors.Amber,
                            enabled = currentDevice.enabled,
                            fineMode = fineMode,
                            pointerKey = "${currentTrack.index}:${currentDevice.index}:${param.index}",
                            isFavorite = fav,
                            onDragStateChange = { dragging ->
                                activeKnobDrags = (activeKnobDrags + if (dragging) 1 else -1).coerceAtLeast(0)
                            },
                            onToggleFavorite = {
                                onToggleFavorite(
                                    currentTrack.index,
                                    currentDevice.index,
                                    param.index,
                                    "${currentTrack.name} · ${param.name}",
                                )
                            },
                            onValueChange = { newVal ->
                                client.setParam(currentTrack.index, currentDevice.index, param.index, newVal, force = false)
                            },
                            onValueChangeFinished = { finalVal ->
                                client.setParam(currentTrack.index, currentDevice.index, param.index, finalVal, force = true)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesPanel(
    state: BridgeState,
    favoritesHolder: ImmutableListHolder<FavoriteMacro>,
    strings: AppStrings,
    onToggleFavorite: (Int, Int, Int, String) -> Unit,
    client: BridgeClient,
) {
    val favorites = favoritesHolder.items
    if (favorites.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AbletonColors.Surface)
                .border(1.dp, AbletonColors.Border, RoundedCornerShape(14.dp))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = strings.favsEmptyHint,
                color = AbletonColors.TextSecondary,
                fontSize = 13.sp,
            )
        }
        return
    }

    var activeFavDrags by remember { mutableStateOf(0) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = activeFavDrags == 0,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(favorites, key = { "${it.trackIndex}:${it.deviceIndex}:${it.paramIndex}" }) { fav ->
            val track = state.tracks.firstOrNull { it.index == fav.trackIndex }
            val device = track?.devices?.firstOrNull { it.index == fav.deviceIndex }
            val param = device?.params?.firstOrNull { it.index == fav.paramIndex }
            val enabled = device?.enabled ?: false
            val displayLabel = if (track != null && param != null) "${track.name} · ${param.name}" else fav.label
            RotaryKnob(
                label = displayLabel,
                value = param?.value ?: 0f,
                displayValue = param?.display ?: "--",
                accentColor = AbletonColors.Violet,
                enabled = enabled && param != null,
                pointerKey = "fav:${fav.trackIndex}:${fav.deviceIndex}:${fav.paramIndex}",
                isFavorite = true,
                onDragStateChange = { dragging ->
                    activeFavDrags = (activeFavDrags + if (dragging) 1 else -1).coerceAtLeast(0)
                },
                onToggleFavorite = {
                    onToggleFavorite(fav.trackIndex, fav.deviceIndex, fav.paramIndex, displayLabel)
                },
                onValueChange = { newVal ->
                    if (param != null) {
                        client.setParam(fav.trackIndex, fav.deviceIndex, fav.paramIndex, newVal, force = false)
                    }
                },
                onValueChangeFinished = { finalVal ->
                    if (param != null) {
                        client.setParam(fav.trackIndex, fav.deviceIndex, fav.paramIndex, finalVal, force = true)
                    }
                },
            )
        }
    }
}

@Composable
private fun TransportChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) activeColor.copy(alpha = 0.25f) else AbletonColors.Surface)
            .border(1.dp, if (active) activeColor else AbletonColors.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) Color.White else AbletonColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

private fun loadFavorites(raw: String?): List<FavoriteMacro> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val out = ArrayList<FavoriteMacro>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            out.add(
                FavoriteMacro(
                    trackIndex = obj.getInt("t"),
                    deviceIndex = obj.getInt("d"),
                    paramIndex = obj.getInt("p"),
                    label = obj.optString("l", "Macro"),
                )
            )
        }
        out
    }.getOrDefault(emptyList())
}

private fun saveFavorites(list: List<FavoriteMacro>): String {
    val arr = JSONArray()
    list.forEach { f ->
        arr.put(
            JSONObject()
                .put("t", f.trackIndex)
                .put("d", f.deviceIndex)
                .put("p", f.paramIndex)
                .put("l", f.label)
        )
    }
    return arr.toString()
}

@Composable
private fun PillChip(
    label: String,
    selected: Boolean,
    selectedColor: Color = AbletonColors.Amber,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) selectedColor.copy(alpha = 0.22f) else AbletonColors.Surface)
            .border(
                width = 1.dp,
                color = if (selected) selectedColor else AbletonColors.Border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) AbletonColors.TextPrimary else AbletonColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) AbletonColors.SurfaceHeader else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) AbletonColors.AccentSoft else AbletonColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}
