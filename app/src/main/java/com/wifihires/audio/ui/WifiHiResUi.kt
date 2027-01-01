package com.wifihires.audio.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.app.Activity
import android.view.WindowManager
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifihires.audio.AppSettings
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.NotificationUiHelper
import com.wifihires.audio.R
import com.wifihires.audio.core.AppUpdater
import com.wifihires.audio.model.AppRole
import com.wifihires.audio.model.AudioQualityTier
import com.wifihires.audio.model.AudioTrackItem
import com.wifihires.audio.model.DiscoveredReceiver
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.SenderMode
import com.wifihires.audio.model.SenderTelemetry
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.NetworkUtils

// Daybase-inspired Pure Matte Black & Vibrant Tangerine Orange palette
private val PureBlack = Color(0xFF000000)
private val MatteCard = Color(0xFF1C1C1E)
private val MatteCardElevated = Color(0xFF242426)
private val MatteDock = Color(0xFF19191B)
private val SubtleLine = Color(0xFF2C2C2E)

private val Tangerine = Color(0xFFFF7A2F)
private val TangerineDeep = Color(0xFFFF681A)
private val InkOnOrange = Color(0xFF140B04)
private val SubInkOnOrange = Color(0xFF5A2B0E)
private val PillOnOrange = Color(0x22140B04)

private val TextWhite = Color(0xFFF5F5F7)
private val TextMuted = Color(0xFF8E8E93)

private val DaybaseColorScheme = darkColorScheme(
    primary = Tangerine,
    secondary = Color(0xFF00E5FF),
    background = PureBlack,
    surface = MatteCard,
    onPrimary = InkOnOrange,
    onBackground = TextWhite,
    onSurface = TextWhite
)

/**
 * Single-focus-stop D-Pad modifier for Android TV / Mi Box remotes.
 * Avoids the Compose double-focus trap caused by chaining `.focusable().clickable()`.
 * Intercepts DPAD_CENTER / ENTER / NUMPAD_ENTER / SPACE cleanly on KeyUp via onPreviewKeyEvent.
 */
private fun Modifier.tvClickable(
    onFocusChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit
): Modifier = this
    .onFocusChanged { onFocusChanged(it.isFocused) }
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp &&
            (event.key == Key.DirectionCenter ||
                event.key == Key.Enter ||
                event.key == Key.NumPadEnter ||
                event.key == Key.Spacebar)
        ) {
            onClick()
            true
        } else {
            false
        }
    }
    .clickable(onClick = onClick)

private fun Modifier.tvKeyStep(
    onStepLeft: () -> Unit,
    onStepRight: () -> Unit
): Modifier = this.onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown) {
        when (event.key) {
            Key.DirectionLeft -> {
                onStepLeft()
                true
            }
            Key.DirectionRight -> {
                onStepRight()
                true
            }
            else -> false
        }
    } else {
        false
    }
}

private enum class BottomTab {
    DASHBOARD,
    LIBRARY,
    LOGS
}

data class MainUiCallbacks(
    val onSelectRole: (AppRole) -> Unit,
    val onConnectReceiver: (ip: String, port: Int, name: String) -> Unit,
    val onDisconnectReceiver: () -> Unit,
    val onStartSystemCapture: () -> Unit,
    val onStopStream: () -> Unit,
    val onTogglePause: () -> Unit,
    val onSeekMs: (Long) -> Unit,
    val onPlayTrackIndex: (Int) -> Unit,
    val onPrevTrack: () -> Unit,
    val onNextTrack: () -> Unit,
    val onScanLibrary: () -> Unit,
    val onOpenFilePicker: () -> Unit,
    val onSetStreamProfile: (StreamProfile) -> Unit,
    val onToggleProfileNotification: (Boolean) -> Unit,
    val onSetSystemRateHz: (Int) -> Unit,
    val onToggleMuteLocal: (Boolean) -> Unit,
    val onToggleRootCapture: (Boolean) -> Unit,
    val onToggleDoP: (Boolean) -> Unit,
    val onSetDacVolumeDb: (Float) -> Unit,
    val onSetVolumePercent: (Int, Boolean) -> Unit,
    val onToggleAutoStreamDefault: (Boolean) -> Unit,
    val onToggleReceiverService: (Boolean) -> Unit,
    val onRescanUsbDac: () -> Unit,
    val onTogglePreferDirectUsb: (Boolean) -> Unit,
    val onToggleAutoBootReceiver: (Boolean) -> Unit
)

@Composable
fun WifiHiResRootScreen(callbacks: MainUiCallbacks) {
    val settings by BridgeStateRepository.settings.collectAsState()
    val discovered by BridgeStateRepository.discoveredReceivers.collectAsState()
    val receiverRunning by BridgeStateRepository.receiverRunning.collectAsState()
    val receiverTelemetry by BridgeStateRepository.receiverTelemetry.collectAsState()
    val senderTelemetry by BridgeStateRepository.senderTelemetry.collectAsState()
    val tracks by BridgeStateRepository.libraryTracks.collectAsState()
    val currentTrackIdx by BridgeStateRepository.currentTrackIndex.collectAsState()
    val isScanning by BridgeStateRepository.isScanningLibrary.collectAsState()
    val isRoot by BridgeStateRepository.isRootAvailable.collectAsState()
    val logs by BridgeStateRepository.diagnosticLog.collectAsState()
    val nowPlaying by BridgeStateRepository.nowPlaying.collectAsState()
    val hasNotifAccess by BridgeStateRepository.notificationAccessGranted.collectAsState()
    val updateState by AppUpdater.state.collectAsState()

    val context = LocalContext.current
    val activity = context as? Activity
    var isScreenOffMode by remember { mutableStateOf(false) }

    // Apply OLED-style pure black screen-off listening mode WITHOUT letting the device sleep!
    androidx.compose.runtime.DisposableEffect(isScreenOffMode, activity) {
        val win = activity?.window
        if (win != null) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            if (isScreenOffMode) {
                val lp = win.attributes
                lp.screenBrightness = 0.004f
                win.attributes = lp
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                val lp = win.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = lp
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (win != null && isScreenOffMode) {
                val lp = win.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = lp
                WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val localIps = remember { NetworkUtils.getLocalIpv4Addresses() }
    val deviceName = remember { BridgeStateRepository.deviceDisplayName() }
    var activeTab by remember { mutableStateOf(BottomTab.DASHBOARD) }
    val isTvMode = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
    val roleBtnFocusRequester = remember { FocusRequester() }
    val senderListState = rememberLazyListState()
    val receiverListState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()

    val scrollDashboardToTop: () -> Unit = {
        val targetState = if (settings.role == AppRole.SENDER) senderListState else receiverListState
        if (targetState.firstVisibleItemIndex > 0 || targetState.firstVisibleItemScrollOffset > 0) {
            uiScope.launch { targetState.animateScrollToItem(0) }
        }
    }

    // Android TV / Mi Box: Back from Screen-Off exits overlay; Back from Library/Logs returns to Dashboard
    BackHandler(enabled = isScreenOffMode) {
        isScreenOffMode = false
    }
    BackHandler(enabled = !isScreenOffMode && activeTab != BottomTab.DASHBOARD) {
        activeTab = BottomTab.DASHBOARD
    }

    // Give immediate visible D-Pad focus highlight on Android TV / Mi Box launch
    LaunchedEffect(isTvMode) {
        if (isTvMode) {
            kotlinx.coroutines.delay(180)
            try { roleBtnFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    val previewFx by ConnectionFxController.previewEvent.collectAsState()
    val (connectFxEvent, dismissConnectFx) = rememberConnectionFxState(
        role = settings.role,
        senderConnected = senderTelemetry.connected,
        senderTargetName = senderTelemetry.targetName,
        senderRemoteDacName = senderTelemetry.remoteTelemetry?.dacName,
        receiverSenderConnected = receiverTelemetry.senderConnected,
        receiverSenderName = receiverTelemetry.senderName,
        receiverSenderIp = receiverTelemetry.senderIp,
        activeProfileLabel = "${settings.streamProfile.label} · ${settings.streamProfile.targetLatencyMs}ms",
        previewEvent = previewFx
    )

    MaterialTheme(colorScheme = DaybaseColorScheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = PureBlack) {
            NameDropConnectionHost(
                event = connectFxEvent,
                onDismiss = dismissConnectFx
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Clean Daybase Top Bar: "OBE X7D Pro 169" style bold + muted
                    DaybaseTopHeader(
                        deviceName = deviceName,
                        localIp = localIps.firstOrNull() ?: "Offline",
                        role = settings.role,
                        isRoot = isRoot,
                        roleFocusRequester = roleBtnFocusRequester,
                        onRoleFocused = scrollDashboardToTop,
                        onScreenOffClick = { isScreenOffMode = true },
                        onToggleRole = {
                            val next = if (settings.role == AppRole.SENDER) AppRole.RECEIVER else AppRole.SENDER
                            activeTab = BottomTab.DASHBOARD
                            callbacks.onSelectRole(next)
                            uiScope.launch {
                                senderListState.scrollToItem(0)
                                receiverListState.scrollToItem(0)
                            }
                        }
                    )

                    UpdateAvailableBanner(
                        state = updateState,
                        onOpenDialog = { AppUpdater.openDialog() },
                        onDismiss = { AppUpdater.dismissBanner(context) }
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (settings.role == AppRole.SENDER) {
                            when (activeTab) {
                                BottomTab.DASHBOARD -> SenderBentoDashboard(
                                    settings = settings,
                                    discovered = discovered,
                                    telemetry = senderTelemetry,
                                    tracks = tracks,
                                    isRoot = isRoot,
                                    nowPlaying = nowPlaying,
                                    hasNotifAccess = hasNotifAccess,
                                    listState = senderListState,
                                    onRevealTop = scrollDashboardToTop,
                                    onOpenLibrary = { activeTab = BottomTab.LIBRARY },
                                    onEnterScreenOff = { isScreenOffMode = true },
                                    callbacks = callbacks
                                )
                                BottomTab.LIBRARY -> SenderLibraryTab(
                                    settings = settings,
                                    telemetry = senderTelemetry,
                                    tracks = tracks,
                                    currentTrackIdx = currentTrackIdx,
                                    isScanning = isScanning,
                                    callbacks = callbacks
                                )
                                BottomTab.LOGS -> DiagnosticLogsTab(
                                    title = "Nhật ký & Thông số Máy phát",
                                    logs = logs,
                                    activeTier = senderTelemetry.activeFormat?.tier
                                )
                            }
                        } else {
                            when (activeTab) {
                                BottomTab.DASHBOARD -> ReceiverBentoDashboard(
                                    settings = settings,
                                    receiverRunning = receiverRunning,
                                    telemetry = receiverTelemetry,
                                    localIps = localIps,
                                    isRoot = isRoot,
                                    nowPlaying = nowPlaying,
                                    listState = receiverListState,
                                    onRevealTop = scrollDashboardToTop,
                                    onEnterScreenOff = { isScreenOffMode = true },
                                    callbacks = callbacks
                                )
                                BottomTab.LIBRARY -> ReceiverSpecsTab(
                                    telemetry = receiverTelemetry,
                                    callbacks = callbacks
                                )
                                BottomTab.LOGS -> DiagnosticLogsTab(
                                    title = "Nhật ký & Thông số USB DAC",
                                    logs = logs,
                                    activeTier = receiverTelemetry.activeFormat?.tier
                                )
                            }
                        }
                    }
                }

                // Daybase Signature Floating Bottom Dock + Circular Action FAB
                DaybaseFloatingDock(
                    activeTab = activeTab,
                    isSender = settings.role == AppRole.SENDER,
                    onSelectTab = { activeTab = it },
                    onFabClick = {
                        if (settings.role == AppRole.SENDER) {
                            callbacks.onOpenFilePicker()
                        } else {
                            callbacks.onRescanUsbDac()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                )

                // Pure-Black OLED Screen-Off Music Listening Overlay (keeps device/Wi-Fi awake!)
                if (isScreenOffMode) {
                    val activeFmt = if (settings.role == AppRole.SENDER) senderTelemetry.activeFormat else receiverTelemetry.activeFormat
                    val screenTitle = nowPlaying?.title?.takeIf { it.isNotBlank() }
                        ?: activeFmt?.title?.takeIf { it.isNotBlank() && it != "Âm thanh toàn hệ thống (Live)" }
                        ?: "Đang phát nhạc Hi-Res"
                    val screenSub = buildString {
                        val artist = nowPlaying?.artist?.takeIf { it.isNotBlank() } ?: activeFmt?.artist.orEmpty()
                        if (artist.isNotBlank() && !artist.contains("Real-time")) {
                            append(artist)
                        }
                        if (activeFmt != null) {
                            if (isNotEmpty()) append(" · ")
                            append("${activeFmt.tier.badge} · ${activeFmt.codecName} ${activeFmt.formatRateLabel()}")
                        }
                    }
                    ScreenOffListeningOverlay(
                        title = screenTitle,
                        subtitle = screenSub,
                        onExit = { isScreenOffMode = false }
                    )
                }

                if (updateState.showDialog) {
                    UpdateDialog(
                        state = updateState,
                        onCheckNow = { AppUpdater.checkForUpdate(context, manual = true, notifyIfNew = false) },
                        onDownload = { info -> AppUpdater.downloadAndInstall(context, info) },
                        onInstall = { AppUpdater.installDownloaded(context) },
                        onOpenBrowser = { info -> AppUpdater.openReleasePage(context, info) },
                        onDismiss = { AppUpdater.dismissDialog() }
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun ScreenOffListeningOverlay(
    title: String,
    subtitle: String,
    onExit: () -> Unit
) {
    var showHint by remember { mutableStateOf(true) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) {}
    }
    LaunchedEffect(showHint) {
        if (showHint) {
            delay(3500L)
            showHint = false
        }
    }
    val clockStr = remember(showHint) {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.Back || ev.key == Key.Escape)
                ) {
                    onExit()
                    true
                } else false
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onExit() },
                    onTap = { showHint = true }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (showHint) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 32.dp)
            ) {
                Text(
                    text = clockStr,
                    color = Color.White.copy(alpha = 0.28f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Light
                )
                Text(
                    text = title,
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = Tangerine.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Chạm đúp (hoặc nhấn Back/OK) để mở lại màn hình",
                    color = Color.White.copy(alpha = 0.22f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun DaybaseTopHeader(
    deviceName: String,
    localIp: String,
    role: AppRole,
    isRoot: Boolean,
    roleFocusRequester: FocusRequester,
    onRoleFocused: () -> Unit = {},
    onScreenOffClick: () -> Unit = {},
    onToggleRole: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Golden-ratio (phi = 1.618) liquid metaball brand mark
        Box(
            modifier = Modifier
                .size(width = 42.dp, height = 34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF13151B))
                .border(1.dp, Color(0xFF282019), RoundedCornerShape(10.dp))
                .padding(horizontal = 5.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_brand_mark),
                contentDescription = "Wi-Fi Hi-Res Bridge Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (role == AppRole.SENDER) "Wi-Fi Hi-Res" else "USB DAC Hub",
                color = TextWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$deviceName · $localIp" + if (isRoot) " · ROOT" else "",
                color = TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Quick Screen-Off Music Mode pill button (keeps device & Wi-Fi awake while screen goes black!)
        var sleepBtnFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (sleepBtnFocused) MatteCardElevated else MatteCard)
                .border(
                    width = if (sleepBtnFocused) 2.dp else 1.dp,
                    color = if (sleepBtnFocused) Tangerine else SubtleLine,
                    shape = CircleShape
                )
                .tvClickable(
                    onFocusChanged = { sleepBtnFocused = it },
                    onClick = onScreenOffClick
                )
                .padding(9.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Bedtime,
                contentDescription = "Tắt màn hình nghe nhạc",
                tint = TextWhite,
                modifier = Modifier.size(16.dp)
            )
        }

        // Minimalist role switcher pill
        var focused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (focused) MatteCardElevated else MatteCard)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) Tangerine else SubtleLine,
                    shape = RoundedCornerShape(50)
                )
                .focusRequester(roleFocusRequester)
                .tvClickable(
                    onFocusChanged = {
                        focused = it
                        if (it) onRoleFocused()
                    },
                    onClick = onToggleRole
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.SwapHoriz,
                contentDescription = null,
                tint = Tangerine,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (role == AppRole.SENDER) "MÁY PHÁT" else "MÁY NHẬN DAC",
                color = TextWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun DaybaseFloatingDock(
    activeTab: BottomTab,
    isSender: Boolean,
    onSelectTab: (BottomTab) -> Unit,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth < 460.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left rounded matte pill dock
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(50))
                    .background(MatteDock.copy(alpha = 0.96f))
                    .border(1.dp, SubtleLine, RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockIconButton(
                    icon = Icons.Default.Dashboard,
                    label = if (compact) "Chính" else "Tổng quan",
                    selected = activeTab == BottomTab.DASHBOARD,
                    compact = compact,
                    onClick = { onSelectTab(BottomTab.DASHBOARD) }
                )
                DockIconButton(
                    icon = if (isSender) Icons.Default.LibraryMusic else Icons.Default.Tune,
                    label = if (isSender) {
                        if (compact) "Nhạc" else "Nhạc Hi-Res"
                    } else {
                        if (compact) "5 cấp" else "5 Cấp độ"
                    },
                    selected = activeTab == BottomTab.LIBRARY,
                    compact = compact,
                    onClick = { onSelectTab(BottomTab.LIBRARY) }
                )
                DockIconButton(
                    icon = Icons.Default.Terminal,
                    label = if (compact) "Log" else "Nhật ký",
                    selected = activeTab == BottomTab.LOGS,
                    compact = compact,
                    onClick = { onSelectTab(BottomTab.LOGS) }
                )
            }

            Spacer(Modifier.width(10.dp))

            // Right circular FAB matching Daybase `+` button
            var fabFocused by remember { mutableStateOf(false) }
            val fabScale by animateFloatAsState(
                targetValue = if (fabFocused) 1.08f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "fabScale"
            )
            Box(
                modifier = Modifier
                    .scale(fabScale)
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(if (fabFocused) Tangerine else MatteDock.copy(alpha = 0.96f))
                    .border(
                        width = if (fabFocused) 2.dp else 1.dp,
                        color = if (fabFocused) TextWhite else SubtleLine,
                        shape = CircleShape
                    )
                    .tvClickable(
                        onFocusChanged = { fabFocused = it },
                        onClick = onFabClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSender) Icons.Default.Add else Icons.Default.Usb,
                    contentDescription = if (isSender) "Mở tệp nhạc" else "Quét USB DAC",
                    tint = if (fabFocused) InkOnOrange else TextWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            selected -> Color(0xFF2B211A)
            focused -> MatteCardElevated
            else -> Color.Transparent
        },
        label = "dockBg"
    )
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Tangerine else Color.Transparent,
                shape = RoundedCornerShape(50)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = if (compact) 11.dp else 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Tangerine else TextMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = if (selected) Tangerine else TextMuted,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Daybase signature Hero Card in vibrant tangerine orange with huge bold dual metrics.
 */
@Composable
private fun DaybaseHeroCard(
    eyebrow: String,
    headline: String,
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    activeTier: AudioQualityTier?,
    peakLevel: Float,
    statusFooter: String?,
    dacMaxLine: String? = null
) {
    val isNarrow = LocalConfiguration.current.screenWidthDp < 500
    val metricFontSize = if (isNarrow) 21.sp else 33.sp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(listOf(Tangerine, TangerineDeep))
            )
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = eyebrow.uppercase(),
                    color = SubInkOnOrange,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activeTier != null) {
                    Spacer(Modifier.width(8.dp))
                    QualityTierBadge(
                        tier = activeTier,
                        large = false,
                        onOrangeBackground = true
                    )
                }
            }

            Text(
                text = headline,
                color = InkOnOrange,
                fontSize = if (isNarrow) 20.sp else 23.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Subtle hairline divider like Daybase
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(InkOnOrange.copy(alpha = 0.14f))
            )

            // Dual Daybase metrics: Source kHz-Bit | Actual transport kHz-Bit per active mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(if (isNarrow) 0.82f else 1f)) {
                    Text(
                        text = leftLabel.uppercase(),
                        color = SubInkOnOrange,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = leftValue,
                        color = InkOnOrange,
                        fontSize = metricFontSize,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(modifier = Modifier.weight(if (isNarrow) 1.32f else 1.15f)) {
                    Text(
                        text = rightLabel.uppercase(),
                        color = SubInkOnOrange,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = rightValue,
                        color = InkOnOrange,
                        fontSize = metricFontSize,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.8).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Full DAC max kHz/bit capability pill + Hires-DAC catalog count (synced on BOTH devices!)
            if (!dacMaxLine.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(InkOnOrange.copy(alpha = 0.10f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = dacMaxLine,
                        color = InkOnOrange,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 14.5.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Minimalist dark-ink live peak bar
            if (peakLevel > 0.002f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(InkOnOrange.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(peakLevel.coerceIn(0.04f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(InkOnOrange.copy(alpha = 0.85f))
                    )
                }
            }

            if (!statusFooter.isNullOrBlank()) {
                Text(
                    text = statusFooter,
                    color = SubInkOnOrange,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Daybase Bento Tile: smoothly animates from Matte Charcoal (#1C1C1E) -> Vibrant Tangerine (#FF7A2F) when active,
 * with the signature bottom-right circular `+` / `✓` indicator and D-Pad focus elevation.
 */
@Composable
private fun BentoTile(
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detailText: String? = null,
    badge: @Composable (() -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (active) Tangerine else if (focused) MatteCardElevated else MatteCard,
        animationSpec = tween(durationMillis = 240),
        label = "bentoBg"
    )
    val titleColor by animateColorAsState(
        targetValue = if (active) InkOnOrange else TextWhite,
        animationSpec = tween(durationMillis = 220),
        label = "bentoTitle"
    )
    val subColor by animateColorAsState(
        targetValue = if (active) SubInkOnOrange else TextMuted,
        animationSpec = tween(durationMillis = 220),
        label = "bentoSub"
    )
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.015f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bentoScale"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) (if (active) TextWhite else Tangerine) else Color.Transparent,
                shape = RoundedCornerShape(24.dp)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = titleColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (badge != null) {
                        Spacer(Modifier.width(8.dp))
                        badge()
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = subColor,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = detailText.orEmpty(),
                    color = if (active) InkOnOrange else TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(8.dp))

                // Daybase signature circular `+` / `✓` button (locked aspect ratio so it never squishes)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (active) PillOnOrange else Color(0xFF2C2C2E)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (active) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = null,
                        tint = if (active) InkOnOrange else TextWhite,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QualityTierBadge(
    tier: AudioQualityTier,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onOrangeBackground: Boolean = false
) {
    val borderBrush = if (tier == AudioQualityTier.MASTER_DSD) {
        Brush.horizontalGradient(listOf(if (onOrangeBackground) Color(0xFFFFFFFF) else tier.primaryColor, tier.secondaryColor))
    } else {
        Brush.horizontalGradient(listOf(tier.primaryColor, tier.primaryColor))
    }
    val textColor = if (onOrangeBackground) InkOnOrange else tier.primaryColor
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .border(
                width = if (onOrangeBackground) 1.8.dp else 1.5.dp,
                brush = borderBrush,
                shape = shape
            )
            .padding(
                horizontal = if (large) 14.dp else 10.dp,
                vertical = if (large) 6.dp else 4.dp
            )
    ) {
        Text(
            text = tier.badge,
            color = textColor,
            fontSize = if (large) 13.sp else 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun StreamProfileSelectorSection(
    activeProfile: StreamProfile,
    isWide: Boolean,
    onProfileFocused: () -> Unit = {},
    onSelectProfile: (StreamProfile) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CHẾ ĐỘ TRUYỀN · ĐỒNG BỘ 2 CHIỀU",
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Text(
                text = activeProfile.shortSpec,
                color = Tangerine,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StreamProfile.entries.forEach { profile ->
                    StreamProfileCard(
                        profile = profile,
                        selected = profile == activeProfile,
                        compact = false,
                        onFocused = onProfileFocused,
                        onClick = { onSelectProfile(profile) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StreamProfile.entries.forEach { profile ->
                    StreamProfileCard(
                        profile = profile,
                        selected = profile == activeProfile,
                        compact = true,
                        onFocused = onProfileFocused,
                        onClick = { onSelectProfile(profile) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamProfileCard(
    profile: StreamProfile,
    selected: Boolean,
    compact: Boolean,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (selected) Tangerine else if (focused) MatteCardElevated else MatteCard,
        animationSpec = tween(durationMillis = 220),
        label = "profileBg"
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) InkOnOrange else TextWhite,
        animationSpec = tween(durationMillis = 200),
        label = "profileTitle"
    )
    val subColor by animateColorAsState(
        targetValue = if (selected) SubInkOnOrange else TextMuted,
        animationSpec = tween(durationMillis = 200),
        label = "profileSub"
    )
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.015f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "profileScale"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(if (compact) 18.dp else 22.dp))
            .background(bg)
            .border(
                width = if (focused) 2.dp else if (selected) 0.dp else 1.dp,
                color = if (focused) (if (selected) TextWhite else Tangerine) else SubtleLine,
                shape = RoundedCornerShape(if (compact) 18.dp else 22.dp)
            )
            .tvClickable(
                onFocusChanged = {
                    focused = it
                    if (it) onFocused()
                },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = if (compact) 11.dp else 14.dp)
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.label,
                            color = titleColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) PillOnOrange else Color(0xFF2C2C2E))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = profile.shortSpec,
                                color = if (selected) InkOnOrange else TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = profile.subtitle,
                        color = subColor,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = profile.maxFormatSpec,
                        color = if (selected) InkOnOrange else Tangerine,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (selected) PillOnOrange else Color(0xFF2C2C2E)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = null,
                        tint = if (selected) InkOnOrange else TextWhite,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = profile.label,
                            color = titleColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (selected) PillOnOrange else Color(0xFF2C2C2E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Default.Check else Icons.Default.Add,
                                contentDescription = null,
                                tint = if (selected) InkOnOrange else TextWhite,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = profile.subtitle,
                        color = subColor,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = profile.maxFormatSpec,
                        color = if (selected) InkOnOrange else Tangerine,
                        fontSize = 10.5.sp,
                        lineHeight = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) PillOnOrange else Color(0xFF2C2C2E))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (profile == StreamProfile.DEFAULT) "${profile.shortSpec} · Mặc định" else profile.shortSpec,
                        color = if (selected) InkOnOrange else TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun VolumeControlCard(
    volumePercent: Int,
    muted: Boolean,
    onSetVolume: (Int, Boolean) -> Unit
) {
    val displayVol = if (muted) 0 else volumePercent.coerceIn(0, 100)
    val db = NotificationUiHelper.volumePercentToDb(displayVol)
    val statusText = when {
        muted || displayVol == 0 -> "TẮT TIẾNG"
        displayVol >= 100 -> "100% · BIT-PERFECT"
        else -> "$displayVol% · ${db.toInt()} dB"
    }

    var sliderFocused by remember { mutableStateOf(false) }
    var muteFocused by remember { mutableStateOf(false) }
    var minusFocused by remember { mutableStateOf(false) }
    var plusFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MatteCard)
            .border(1.dp, SubtleLine, RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (muted || displayVol == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    tint = if (muted || displayVol == 0) TextMuted else Tangerine,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Âm lượng · Đồng bộ 2 chiều",
                    color = TextWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = statusText,
                color = if (muted || displayVol == 0) TextMuted else Tangerine,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (muted) Tangerine else MatteCardElevated)
                    .border(
                        width = if (muteFocused) 2.dp else 0.dp,
                        color = if (muteFocused) (if (muted) TextWhite else Tangerine) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .tvClickable(
                        onFocusChanged = { muteFocused = it },
                        onClick = { onSetVolume(volumePercent, !muted) }
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (muted) "Bật" else "Tắt",
                    color = if (muted) InkOnOrange else TextWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MatteCardElevated)
                    .border(
                        width = if (minusFocused) 2.dp else 0.dp,
                        color = if (minusFocused) Tangerine else Color.Transparent,
                        shape = CircleShape
                    )
                    .tvClickable(
                        onFocusChanged = { minusFocused = it },
                        onClick = {
                            val base = if (muted) 0 else volumePercent
                            val next = (base - NotificationUiHelper.VOLUME_STEP_PCT).coerceAtLeast(0)
                            onSetVolume(next, next == 0)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("−", color = TextWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            Slider(
                value = displayVol.toFloat(),
                valueRange = 0f..100f,
                onValueChange = { raw ->
                    val next = raw.toInt().coerceIn(0, 100)
                    onSetVolume(next, next == 0)
                },
                colors = SliderDefaults.colors(
                    thumbColor = Tangerine,
                    activeTrackColor = Tangerine,
                    inactiveTrackColor = SubtleLine
                ),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = if (sliderFocused) 1.5.dp else 0.dp,
                        color = if (sliderFocused) Tangerine else Color.Transparent,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .onFocusChanged { sliderFocused = it.isFocused }
                    .tvKeyStep(
                        onStepLeft = {
                            val base = if (muted) 0 else volumePercent
                            val next = (base - NotificationUiHelper.VOLUME_STEP_PCT).coerceAtLeast(0)
                            onSetVolume(next, next == 0)
                        },
                        onStepRight = {
                            val base = if (muted) 0 else volumePercent
                            val next = (base + NotificationUiHelper.VOLUME_STEP_PCT).coerceAtMost(100)
                            onSetVolume(next, false)
                        }
                    )
            )

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MatteCardElevated)
                    .border(
                        width = if (plusFocused) 2.dp else 0.dp,
                        color = if (plusFocused) Tangerine else Color.Transparent,
                        shape = CircleShape
                    )
                    .tvClickable(
                        onFocusChanged = { plusFocused = it },
                        onClick = {
                            val base = if (muted) 0 else volumePercent
                            val next = (base + NotificationUiHelper.VOLUME_STEP_PCT).coerceAtMost(100)
                            onSetVolume(next, false)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = TextWhite, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AutoStreamToggleStrip(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) MatteCardElevated else MatteCard)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Tangerine else SubtleLine,
                shape = RoundedCornerShape(18.dp)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = { onToggle(!enabled) }
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Truyền toàn hệ thống · Mặc định luôn bật",
                color = TextWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (enabled) "Tự nối máy nhận & phát âm thanh ngay khi mở" else "Chỉ nối & phát khi bấm thủ công",
                color = TextMuted,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (enabled) Tangerine else Color(0xFF2C2C2E))
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Text(
                text = if (enabled) "ĐANG BẬT" else "ĐANG TẮT",
                color = if (enabled) InkOnOrange else TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun NotificationModesToggleStrip(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) MatteCardElevated else MatteCard)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Tangerine else SubtleLine,
                shape = RoundedCornerShape(18.dp)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = { onToggle(!enabled) }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (enabled) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                contentDescription = null,
                tint = if (enabled) Tangerine else TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "3 chế độ trên thanh thông báo (Notification)",
                    color = TextWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (enabled) "Đang hiện: Movie · Music Video · Audiophile" else "Đã ẩn khỏi thanh thông báo · Nhấn để bật lại",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (enabled) Tangerine else Color(0xFF2C2C2E))
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Text(
                text = if (enabled) "ĐANG BẬT" else "ĐÃ ẨN",
                color = if (enabled) InkOnOrange else TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun FiveTierPillStrip(activeTier: AudioQualityTier?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AudioQualityTier.entries.forEach { tier ->
            val isActive = activeTier == tier
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isActive) MatteCardElevated else MatteCard)
                    .border(
                        width = if (isActive) 1.5.dp else 0.dp,
                        color = if (isActive) tier.primaryColor else Color.Transparent,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QualityTierBadge(tier = tier)
                Spacer(Modifier.width(7.dp))
                Text(
                    text = tier.bitrateRange,
                    color = if (isActive) TextWhite else TextMuted,
                    fontSize = 11.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun SenderBentoDashboard(
    settings: AppSettings,
    discovered: List<DiscoveredReceiver>,
    telemetry: SenderTelemetry,
    tracks: List<AudioTrackItem>,
    isRoot: Boolean,
    nowPlaying: com.wifihires.audio.model.NowPlayingMeta? = null,
    hasNotifAccess: Boolean = true,
    listState: LazyListState,
    onRevealTop: () -> Unit,
    onOpenLibrary: () -> Unit,
    onEnterScreenOff: () -> Unit = {},
    callbacks: MainUiCallbacks
) {
    val context = LocalContext.current
    var manualIp by remember(settings.preferredReceiverIp) {
        mutableStateOf(settings.preferredReceiverIp)
    }
    var showManualIp by remember { mutableStateOf(false) }
    var dacVolDb by remember { mutableFloatStateOf(0f) }

    val fmt = telemetry.activeFormat
    val remote = telemetry.remoteTelemetry
    val isSysLive = telemetry.isStreaming && telemetry.mode == SenderMode.SYSTEM_LIVE
    val isFileLive = telemetry.isStreaming && telemetry.mode == SenderMode.DIRECT_FILE

    // Prefer real playing song title from Hires-DAC / active media session!
    val liveTitle = nowPlaying?.title?.takeIf { it.isNotBlank() }
        ?: fmt?.title?.takeIf { it.isNotBlank() && it != "Âm thanh toàn hệ thống (Live)" }
    val liveArtist = nowPlaying?.artist?.takeIf { it.isNotBlank() }
        ?: fmt?.artist?.takeIf { it.isNotBlank() && !it.contains("Real-time") && !it.contains("Mọi ứng dụng") }

    val heroHeadline = when {
        liveTitle != null -> if (!liveArtist.isNullOrBlank()) "$liveTitle — $liveArtist" else liveTitle
        telemetry.isStreaming && fmt != null -> fmt.title.ifBlank { "Đang truyền Bit-Perfect" }
        telemetry.connected -> "Sẵn sàng → ${remote?.dacName ?: telemetry.targetName}"
        discovered.isNotEmpty() -> "Tìm thấy ${discovered.first().name}"
        else -> "Chọn máy nhận DAC để phát"
    }

    val effectiveFmt = if (isSysLive && fmt?.captureMode != "DIRECT_HIRES_BYPASS" && nowPlaying != null && nowPlaying.hasRealFormat && fmt != null) {
        com.wifihires.audio.sender.ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(fmt, nowPlaying)
    } else fmt

    val leftVal = when {
        effectiveFmt != null && effectiveFmt.isDsd && effectiveFmt.dsdRateHz > 0 -> "DSD${effectiveFmt.dsdRateHz / 44100}"
        effectiveFmt != null -> com.wifihires.audio.audio.DacCatalogLookup.formatKhz(effectiveFmt.sampleRateHz)
        remote?.dacConnected == true -> {
            val maxR = remote.maxSampleRateHz.takeIf { it > 0 } ?: (remote.supportedRatesHz.maxOrNull() ?: 96000)
            com.wifihires.audio.audio.DacCatalogLookup.formatKhz(maxR)
        }
        else -> "0 kHz"
    }

    val (txRightLabel, txRightVal) = com.wifihires.audio.audio.DacCatalogLookup.formatTransportMetric(
        fmt = effectiveFmt,
        profile = settings.streamProfile,
        throughputKbps = 0,
        lockedRateHz = remote?.lockedSampleRateHz ?: 0,
        lockedBitDepth = remote?.lockedBitDepth ?: 0
    )
    val senderDacMaxLine = com.wifihires.audio.audio.DacCatalogLookup.formatDacMaxSummary(remote)

    val heroFooter = when {
        telemetry.isStreaming && remote != null -> {
            val lock = if (remote.isBitPerfect) "BIT-PERFECT" else remote.backend.label
            val lockStr = com.wifihires.audio.audio.DacCatalogLookup.formatRateBit(
                remote.lockedSampleRateHz,
                remote.lockedBitDepth
            )
            "DAC Clock: $lockStr · ${telemetry.throughputKbps} kbps · Đệm ${remote.bufferMs}ms · Ping ${telemetry.rttMs}ms · $lock · Drop ${remote.underruns}"
        }
        nowPlaying != null && nowPlaying.rawSpecs.isNotBlank() ->
            "${nowPlaying.sourceAppLabel.ifBlank { "Nguồn" }}: ${nowPlaying.rawSpecs} · Ping ${telemetry.rttMs}ms"
        telemetry.connected -> "Đã kết nối ${telemetry.targetName} (${telemetry.targetIp}) · Ping ${telemetry.rttMs}ms"
        else -> telemetry.errorMessage ?: "Tự dò mọi máy nhận Wi-Fi Hi-Res (USB DAC) trong cùng mạng Wi-Fi"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. Compact full-width orange line-art schematic showing MÁY PHÁT state
            item(key = "sender_line_art") {
                RoleLineArtDiagram(
                    role = AppRole.SENDER,
                    isActive = telemetry.isStreaming || telemetry.connected
                )
            }

            // 1. Daybase Signature Hero Card
            item(key = "sender_hero") {
                val activeProfile = settings.streamProfile
                DaybaseHeroCard(
                    eyebrow = if (telemetry.isStreaming) {
                        if (isSysLive) "${activeProfile.label} · ${activeProfile.shortSpec}" else "BIT-PERFECT FILE · ${activeProfile.label}"
                    } else {
                        "WI-FI HI-RES · ${activeProfile.label} (${activeProfile.shortSpec})"
                    },
                    headline = heroHeadline,
                    leftLabel = if (effectiveFmt != null) "${effectiveFmt.codecName} · ${effectiveFmt.bitDepth}-bit (Nguồn)" else "Tần số mẫu DAC",
                    leftValue = leftVal,
                    rightLabel = txRightLabel,
                    rightValue = if (telemetry.isStreaming || telemetry.connected) txRightVal else "Chờ",
                    activeTier = effectiveFmt?.tier,
                    peakLevel = telemetry.peakLevel,
                    statusFooter = heroFooter,
                    dacMaxLine = senderDacMaxLine
                )
            }

            // 1.1 One-tap permission banner when Notification Access isn't enabled yet (for Hires-DAC title & exact quality!)
            if (!hasNotifAccess) {
                item(key = "notif_perm_banner") {
                    BentoTile(
                        title = "Cấp quyền đọc tên bài & chất lượng Hires-DAC",
                        subtitle = "Chạm để bật Notification Access cho Wi-Fi Hi-Res → tự hiện tên bài & chất lượng gốc thực tế",
                        detailText = "Mở cài đặt quyền thông báo",
                        active = false,
                        badge = {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = Tangerine,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = { com.wifihires.audio.sender.ActiveMediaMetadataWatcher.openNotificationAccessSettings(context) }
                    )
                }
            }

            // 1.2 Screen-Off Music Mode quick tile
            item(key = "sender_screen_off") {
                BentoTile(
                    title = "Tắt màn hình nghe nhạc",
                    subtitle = "Chế độ nền đen tuyệt đối · giữ thiết bị & Wi-Fi không ngủ",
                    detailText = "Chạm đúp / Back để mở lại",
                    active = false,
                    badge = {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = Tangerine,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = onEnterScreenOff
                )
            }

            // 1.5 3 Streaming Modes (Movie / Music Video / Audiophile Master) synced 2-way!
            item(key = "sender_profiles") {
                StreamProfileSelectorSection(
                    activeProfile = settings.streamProfile,
                    isWide = isWide,
                    onProfileFocused = onRevealTop,
                    onSelectProfile = callbacks.onSetStreamProfile
                )
            }

            // 1.8 Always-visible draggable touch Volume Bar synced 2-way with Notification & Receiver!
            item(key = "sender_volume") {
                VolumeControlCard(
                    volumePercent = settings.streamVolumePercent,
                    muted = settings.streamMuted,
                    onSetVolume = callbacks.onSetVolumePercent
                )
            }

            // 1.9 Always stream by default toggle
            item(key = "sender_auto_stream") {
                AutoStreamToggleStrip(
                    enabled = settings.autoStreamByDefault,
                    onToggle = callbacks.onToggleAutoStreamDefault
                )
            }

            // 2. 5-Tier Audio Quality Spec Strip
            item(key = "tier_strip") {
                FiveTierPillStrip(activeTier = effectiveFmt?.tier)
            }

            // 2.5 Discovered Wi-Fi Receivers Strip (supports ANY Android device running Receiver mode!)
            if (discovered.isNotEmpty()) {
                item(key = "discovered_strip") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        discovered.forEach { rx ->
                            val isCurrent = telemetry.connected && telemetry.targetIp == rx.ip
                            var chipFocused by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isCurrent) Tangerine else if (chipFocused) MatteCardElevated else MatteCard)
                                    .border(
                                        width = if (chipFocused) 2.dp else if (isCurrent) 0.dp else 1.dp,
                                        color = if (chipFocused) (if (isCurrent) TextWhite else Tangerine) else SubtleLine,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .tvClickable(onFocusChanged = { chipFocused = it }) {
                                        manualIp = rx.ip
                                        callbacks.onConnectReceiver(rx.ip, rx.port, rx.name)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Usb,
                                    contentDescription = null,
                                    tint = if (isCurrent) InkOnOrange else Tangerine,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${rx.name} (${rx.ip}) · ${rx.dacName}",
                                    color = if (isCurrent) InkOnOrange else TextWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 3. Asymmetric Bento Grid (Wide TV 3-col / Compact 2-col matching Daybase!)
            item(key = "bento_main") {
                val primaryRx = discovered.firstOrNull()
                val activeProfile = settings.streamProfile
                val sysModeLabel = if (activeProfile.useTcpForLive) {
                    "TCP Bit-Exact · ${activeProfile.targetLatencyMs}ms"
                } else {
                    "AirPlay2 FEC + NACK · ${activeProfile.targetLatencyMs}ms"
                }

                if (isWide) {
                    // Wide Landscape Bento
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Left Tall Featured Tile: Live System Audio (Any app on any Android device!)
                        BentoTile(
                            title = if (isSysLive) "Đang truyền toàn hệ thống" else "Truyền toàn hệ thống",
                            subtitle = if (isSysLive) {
                                "Mọi ứng dụng đang phát ra USB DAC · Nhấn để trả về loa thiết bị"
                            } else {
                                "Bắt toàn bộ âm thanh (YouTube, SmartTube, Spotify, Phim...) sang máy nhận DAC"
                            },
                            detailText = if (isSysLive) "${activeProfile.label} · Nhấn dừng → Loa máy" else sysModeLabel,
                            active = isSysLive,
                            onClick = {
                                if (isSysLive) {
                                    callbacks.onStopStream()
                                } else {
                                    if (!telemetry.connected) {
                                        val ip = primaryRx?.ip ?: manualIp.trim()
                                        if (ip.isNotEmpty()) {
                                            val port = primaryRx?.port ?: 49211
                                            val name = primaryRx?.name ?: "Máy nhận DAC"
                                            callbacks.onConnectReceiver(ip, port, name)
                                        }
                                    }
                                    callbacks.onStartSystemCapture()
                                }
                            },
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                        )

                        // Middle Stacked Bento Pair
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoTile(
                                title = if (telemetry.connected) telemetry.targetName else (primaryRx?.name ?: "Kết nối máy nhận DAC"),
                                subtitle = if (telemetry.connected) {
                                    "${remote?.dacName ?: "USB DAC"} · ${telemetry.targetIp}"
                                } else if (primaryRx != null) {
                                    "Tìm thấy ${primaryRx.ip} · ${primaryRx.dacName}"
                                } else {
                                    "Tự dò LAN hoặc nhập IP máy nhận"
                                },
                                detailText = if (telemetry.connected) "Đã kết nối · Nhấn để ngắt" else "Kết nối 1 chạm",
                                active = telemetry.connected,
                                onClick = {
                                    if (telemetry.connected) {
                                        callbacks.onDisconnectReceiver()
                                    } else if (primaryRx != null) {
                                        callbacks.onConnectReceiver(primaryRx.ip, primaryRx.port, primaryRx.name)
                                    } else if (manualIp.isNotBlank()) {
                                        callbacks.onConnectReceiver(manualIp.trim(), 49211, "Máy nhận DAC")
                                    } else {
                                        showManualIp = true
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                            )

                            BentoTile(
                                title = "3 chế độ trên thông báo",
                                subtitle = if (settings.showProfileNotification) {
                                    "Movie · Music Video · Audiophile luôn sẵn sàng"
                                } else {
                                    "Đã ẩn nút chọn nhanh khỏi thanh thông báo"
                                },
                                detailText = if (settings.showProfileNotification) "Đang bật · Nhấn để ẩn" else "Đã ẩn · Nhấn để bật",
                                active = settings.showProfileNotification,
                                onClick = {
                                    callbacks.onToggleProfileNotification(!settings.showProfileNotification)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                            )
                        }

                        // Right Stacked Bento Pair
                        Column(
                            modifier = Modifier.weight(0.95f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoTile(
                                title = "Nhạc Bit-Perfect",
                                subtitle = "FLAC · ALAC · WAV · DSD64+ nguyên bản (đủ 5 cấp)",
                                detailText = "${tracks.size} bài đã quét",
                                active = isFileLive,
                                onClick = onOpenLibrary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                            )

                            BentoTile(
                                title = "Loa máy / IP thủ công",
                                subtitle = if (settings.muteLocalSpeakerWhenStreaming) "Tự tắt loa máy phát khi truyền DAC" else "Giữ loa máy phát mở",
                                detailText = if (showManualIp) "Ẩn ô nhập IP" else (manualIp.ifBlank { "Nhập IP máy nhận" }),
                                active = showManualIp,
                                onClick = { showManualIp = !showManualIp },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                            )
                        }
                    }
                } else {
                    // Portrait / Compact Daybase 2-column Bento Grid
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BentoTile(
                            title = if (isSysLive) "Đang truyền toàn hệ thống" else "Truyền toàn hệ thống",
                            subtitle = if (!isSysLive && !telemetry.errorMessage.isNullOrBlank()) {
                                telemetry.errorMessage
                            } else {
                                "YouTube · SmartTube · Spotify · Apple Music · Phim → USB DAC"
                            },
                            detailText = if (isSysLive) "${activeProfile.label} · Dừng → Loa máy" else sysModeLabel,
                            active = isSysLive,
                            onClick = {
                                if (isSysLive) {
                                    callbacks.onStopStream()
                                } else {
                                    if (!telemetry.connected) {
                                        val ip = primaryRx?.ip ?: manualIp.trim()
                                        if (ip.isNotEmpty()) {
                                            callbacks.onConnectReceiver(
                                                ip,
                                                primaryRx?.port ?: 49211,
                                                primaryRx?.name ?: "Máy nhận DAC"
                                            )
                                        }
                                    }
                                    callbacks.onStartSystemCapture()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(142.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoTile(
                                title = if (telemetry.connected) telemetry.targetName else (primaryRx?.name ?: "Máy nhận DAC"),
                                subtitle = remote?.dacName ?: (primaryRx?.dacName ?: manualIp.ifBlank { "Nhập IP LAN" }),
                                detailText = if (telemetry.connected) "Đã nối" else "Kết nối",
                                active = telemetry.connected,
                                onClick = {
                                    if (telemetry.connected) {
                                        callbacks.onDisconnectReceiver()
                                    } else {
                                        val ip = primaryRx?.ip ?: manualIp.trim()
                                        if (ip.isNotEmpty()) {
                                            callbacks.onConnectReceiver(
                                                ip,
                                                primaryRx?.port ?: 49211,
                                                primaryRx?.name ?: "Máy nhận DAC"
                                            )
                                        } else {
                                            showManualIp = true
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BentoTile(
                                    title = "Thông báo",
                                    subtitle = "3 chế độ chọn nhanh",
                                    detailText = if (settings.showProfileNotification) "Đang bật" else "Đã ẩn",
                                    active = settings.showProfileNotification,
                                    onClick = {
                                        callbacks.onToggleProfileNotification(!settings.showProfileNotification)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(114.dp)
                                )
                                BentoTile(
                                    title = "Nhạc 5 cấp",
                                    subtitle = "${tracks.size} tệp Hi-Res/DSD",
                                    detailText = "Mở thư viện",
                                    active = isFileLive,
                                    onClick = onOpenLibrary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(114.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Optional Manual IP Input + DAC Hardware Volume / Transport Strip when streaming
            if (showManualIp || (!telemetry.connected && discovered.isEmpty())) {
                item(key = "manual_ip_card") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(MatteCard)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text("IP máy nhận (vd: 192.168.1.165)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Tangerine,
                                unfocusedBorderColor = SubtleLine,
                                focusedTextColor = TextWhite,
                                unfocusedTextColor = TextWhite
                            )
                        )
                        var connectBtnFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Tangerine)
                                .border(
                                    width = if (connectBtnFocused) 2.dp else 0.dp,
                                    color = if (connectBtnFocused) TextWhite else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .tvClickable(onFocusChanged = { connectBtnFocused = it }) {
                                    if (manualIp.isNotBlank()) {
                                        callbacks.onConnectReceiver(manualIp.trim(), 49211, "Máy nhận DAC")
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Text("Kết nối", color = InkOnOrange, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 5. Sleek Transport & DAC Hardware Volume Pill when active
            if (telemetry.isStreaming) {
                item(key = "transport_bar") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(MatteCard)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isFileLive && telemetry.durationMs > 0L) {
                            val frac = (telemetry.positionMs.toFloat() / telemetry.durationMs.toFloat()).coerceIn(0f, 1f)
                            var seekFocused by remember { mutableStateOf(false) }
                            Slider(
                                value = frac,
                                onValueChange = { callbacks.onSeekMs((it * telemetry.durationMs).toLong()) },
                                colors = SliderDefaults.colors(
                                    thumbColor = Tangerine,
                                    activeTrackColor = Tangerine,
                                    inactiveTrackColor = SubtleLine
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (seekFocused) 1.5.dp else 0.dp,
                                        color = if (seekFocused) Tangerine else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .onFocusChanged { seekFocused = it.isFocused }
                                    .tvKeyStep(
                                        onStepLeft = {
                                            callbacks.onSeekMs((telemetry.positionMs - 5000L).coerceAtLeast(0L))
                                        },
                                        onStepRight = {
                                            callbacks.onSeekMs((telemetry.positionMs + 5000L).coerceAtMost(telemetry.durationMs))
                                        }
                                    )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatTimeMs(telemetry.positionMs), color = TextMuted, fontSize = 11.sp)
                                Text(formatTimeMs(telemetry.durationMs), color = TextMuted, fontSize = 11.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isFileLive) {
                                    var prevFocused by remember { mutableStateOf(false) }
                                    IconButton(
                                        onClick = callbacks.onPrevTrack,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .border(
                                                width = if (prevFocused) 2.dp else 0.dp,
                                                color = if (prevFocused) Tangerine else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .onFocusChanged { prevFocused = it.isFocused }
                                    ) {
                                        Icon(Icons.Default.SkipPrevious, "Bài trước", tint = TextWhite)
                                    }
                                }
                                var pauseFocused by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Tangerine)
                                        .border(
                                            width = if (pauseFocused) 2.dp else 0.dp,
                                            color = if (pauseFocused) TextWhite else Color.Transparent,
                                            shape = RoundedCornerShape(50)
                                        )
                                        .tvClickable(
                                            onFocusChanged = { pauseFocused = it },
                                            onClick = callbacks.onTogglePause
                                        )
                                        .padding(horizontal = 18.dp, vertical = 10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (telemetry.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                            null,
                                            tint = InkOnOrange,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (telemetry.isPaused) "Tiếp tục" else "Tạm dừng",
                                            color = InkOnOrange,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                if (isFileLive) {
                                    var nextFocused by remember { mutableStateOf(false) }
                                    IconButton(
                                        onClick = callbacks.onNextTrack,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .border(
                                                width = if (nextFocused) 2.dp else 0.dp,
                                                color = if (nextFocused) Tangerine else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .onFocusChanged { nextFocused = it.isFocused }
                                    ) {
                                        Icon(Icons.Default.SkipNext, "Bài tiếp", tint = TextWhite)
                                    }
                                }
                                var stopFocused by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MatteCardElevated)
                                        .border(
                                            width = if (stopFocused) 2.dp else 0.dp,
                                            color = if (stopFocused) Tangerine else Color.Transparent,
                                            shape = RoundedCornerShape(50)
                                        )
                                        .tvClickable(
                                            onFocusChanged = { stopFocused = it },
                                            onClick = callbacks.onStopStream
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Stop, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Dừng → Loa máy", color = TextWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SenderLibraryTab(
    settings: AppSettings,
    telemetry: SenderTelemetry,
    tracks: List<AudioTrackItem>,
    currentTrackIdx: Int,
    isScanning: Boolean,
    callbacks: MainUiCallbacks
) {
    var selectedTier by remember { mutableStateOf<AudioQualityTier?>(null) }
    val filtered = remember(tracks, selectedTier) {
        if (selectedTier == null) tracks else tracks.filter { it.formatInfo.tier == selectedTier }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "lib_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoTile(
                    title = if (isScanning) "Đang quét nhạc..." else "Quét bộ nhớ & USB",
                    subtitle = "Tìm FLAC, ALAC, WAV, DSD64+, MP3, AAC, OGG",
                    detailText = "${tracks.size} bài sẵn sàng",
                    active = isScanning,
                    onClick = callbacks.onScanLibrary,
                    modifier = Modifier
                        .weight(1f)
                        .height(116.dp)
                )
                BentoTile(
                    title = "Mở file trực tiếp",
                    subtitle = "Chọn tệp bất kỳ từ bộ nhớ trong hoặc USB",
                    detailText = if (settings.preferDoPForDsd) "DoP DSD gốc: BẬT" else "DSD → PCM",
                    active = false,
                    onClick = callbacks.onOpenFilePicker,
                    modifier = Modifier
                        .weight(1f)
                        .height(116.dp)
                )
            }
        }

        item(key = "lib_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TierFilterChip(
                    label = "Tất cả (${tracks.size})",
                    selected = selectedTier == null,
                    accent = Tangerine,
                    onClick = { selectedTier = null }
                )
                AudioQualityTier.entries.reversed().forEach { tier ->
                    val count = tracks.count { it.formatInfo.tier == tier }
                    TierFilterChip(
                        label = "${tier.badge} ($count)",
                        selected = selectedTier == tier,
                        accent = tier.primaryColor,
                        onClick = { selectedTier = if (selectedTier == tier) null else tier }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "lib_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MatteCard)
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(color = Tangerine)
                    } else {
                        Text(
                            text = "Chưa có tệp nhạc ở cấp độ này. Bấm 'Quét bộ nhớ & USB' hoặc nút '+' góc phải dưới để mở file.",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filtered,
                key = { idx, item -> "${idx}_${item.id}" }
            ) { _, track ->
                val globalIndex = tracks.indexOfFirst { it.id == track.id }
                val isPlaying = telemetry.isStreaming &&
                    telemetry.mode == SenderMode.DIRECT_FILE &&
                    globalIndex == currentTrackIdx
                DaybaseTrackCard(
                    track = track,
                    isPlaying = isPlaying,
                    onClick = { if (globalIndex >= 0) callbacks.onPlayTrackIndex(globalIndex) }
                )
            }
        }
    }
}

@Composable
private fun TierFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else MatteCard)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) TextWhite else Color.Transparent,
                shape = RoundedCornerShape(50)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (selected) InkOnOrange else TextWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun DaybaseTrackCard(
    track: AudioTrackItem,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fmt = track.formatInfo
    val bg by animateColorAsState(
        if (isPlaying) Tangerine else if (focused) MatteCardElevated else MatteCard,
        label = "trkBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) (if (isPlaying) TextWhite else Tangerine) else Color.Transparent,
                shape = RoundedCornerShape(20.dp)
            )
            .tvClickable(
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (isPlaying) PillOnOrange else MatteCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.GraphicEq else Icons.Default.AudioFile,
                contentDescription = null,
                tint = if (isPlaying) InkOnOrange else fmt.tier.primaryColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isPlaying) InkOnOrange else TextWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${fmt.codecName} · ${fmt.formatRateLabel()} · ${fmt.formatBitrateLabel()}",
                color = if (isPlaying) SubInkOnOrange else TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        QualityTierBadge(tier = fmt.tier)
    }
}

@Composable
private fun ReceiverBentoDashboard(
    settings: AppSettings,
    receiverRunning: Boolean,
    telemetry: ReceiverTelemetry,
    localIps: List<String>,
    isRoot: Boolean,
    nowPlaying: com.wifihires.audio.model.NowPlayingMeta? = null,
    listState: LazyListState,
    onRevealTop: () -> Unit,
    onEnterScreenOff: () -> Unit = {},
    callbacks: MainUiCallbacks
) {
    val fmt = telemetry.activeFormat
    val lockRateStr = if (telemetry.lockedSampleRateHz > 0) {
        val khz = if (telemetry.lockedSampleRateHz % 1000 == 0) {
            "${telemetry.lockedSampleRateHz / 1000}"
        } else {
            "%.1f".format(telemetry.lockedSampleRateHz / 1000.0)
        }
        "$khz kHz"
    } else if (telemetry.supportedRatesHz.isNotEmpty()) {
        "${telemetry.supportedRatesHz.max() / 1000} kHz"
    } else {
        "Chờ DAC"
    }

    val bitStr = if (telemetry.lockedBitDepth > 0) {
        "${telemetry.lockedBitDepth}-bit"
    } else if (telemetry.dacConnected) {
        "24-bit"
    } else {
        "—"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 640.dp
        val activeProfile = settings.streamProfile

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. Compact full-width orange line-art schematic showing MÁY NHẬN DAC state
            item(key = "rx_line_art") {
                RoleLineArtDiagram(
                    role = AppRole.RECEIVER,
                    isActive = receiverRunning && (telemetry.senderConnected || telemetry.dacConnected)
                )
            }

            // 1. Hero Orange Card for USB DAC Receiver
            item(key = "rx_hero") {
                val rxEffectiveFmt = if (fmt != null && fmt.captureMode == "SYSTEM_LIVE" && nowPlaying != null && nowPlaying.hasRealFormat) {
                    com.wifihires.audio.sender.ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(fmt, nowPlaying)
                } else fmt
                val isDirectFile = rxEffectiveFmt?.captureMode == "DIRECT_FILE"
                val rxTitle = if (isDirectFile) {
                    rxEffectiveFmt?.title?.takeIf { it.isNotBlank() }
                } else {
                    rxEffectiveFmt?.title?.takeIf { it.isNotBlank() && it != "Âm thanh toàn hệ thống (Live)" }
                        ?: nowPlaying?.title?.takeIf { it.isNotBlank() }
                }
                val rxArtist = if (isDirectFile) {
                    rxEffectiveFmt?.artist?.takeIf { it.isNotBlank() }
                } else {
                    rxEffectiveFmt?.artist?.takeIf { it.isNotBlank() && !it.contains("Real-time") && !it.contains("Mọi ứng dụng") }
                        ?: nowPlaying?.artist?.takeIf { it.isNotBlank() }
                }
                val rxHeadline = when {
                    rxTitle != null -> if (!rxArtist.isNullOrBlank()) "$rxTitle — $rxArtist" else rxTitle
                    rxEffectiveFmt != null -> rxEffectiveFmt.title.ifBlank { "Luồng âm thanh trực tiếp" }
                    else -> telemetry.dacName
                }
                val rxSourceLeftLabel = if (rxEffectiveFmt != null && rxEffectiveFmt.sourceSpecsLabel.isNotBlank()) {
                    "${rxEffectiveFmt.codecName} · ${rxEffectiveFmt.bitDepth}-bit (${rxEffectiveFmt.sourceAppLabel.ifBlank { "Nguồn" }})"
                } else {
                    "Xung Clock DAC"
                }
                val rxSourceLeftVal = if (rxEffectiveFmt != null && rxEffectiveFmt.sourceSpecsLabel.isNotBlank()) {
                    if (rxEffectiveFmt.isDsd && rxEffectiveFmt.dsdRateHz > 0) "DSD${rxEffectiveFmt.dsdRateHz / 44100}"
                    else com.wifihires.audio.audio.DacCatalogLookup.formatKhz(rxEffectiveFmt.sampleRateHz)
                } else lockRateStr

                val (rxRightLabel, rxRightVal) = com.wifihires.audio.audio.DacCatalogLookup.formatTransportMetric(
                    fmt = rxEffectiveFmt,
                    profile = activeProfile,
                    lockedRateHz = telemetry.lockedSampleRateHz,
                    lockedBitDepth = telemetry.lockedBitDepth
                )
                val rxDacMaxLine = com.wifihires.audio.audio.DacCatalogLookup.formatDacMaxSummary(telemetry)
                val rxLockLine = if (telemetry.senderConnected) {
                    val lockStr = com.wifihires.audio.audio.DacCatalogLookup.formatRateBit(
                        telemetry.lockedSampleRateHz,
                        telemetry.lockedBitDepth
                    )
                    "DAC Clock: $lockStr · Đệm ${telemetry.bufferMs}ms · Từ ${telemetry.senderName.ifBlank { telemetry.senderIp }} · Drop ${telemetry.underruns}"
                } else {
                    "IP nhận: ${localIps.joinToString(", ").ifBlank { "Chưa có Wi-Fi" }} · ${telemetry.dacName}"
                }

                DaybaseHeroCard(
                    eyebrow = when {
                        telemetry.isDoP -> "DOP DSD · ${activeProfile.label}"
                        telemetry.isBitPerfect -> "BIT-PERFECT · ${activeProfile.label} (${activeProfile.shortSpec})"
                        receiverRunning -> "RECEIVER · ${activeProfile.label} (${activeProfile.shortSpec})"
                        else -> "RECEIVER ĐANG TẮT"
                    },
                    headline = rxHeadline,
                    leftLabel = rxSourceLeftLabel,
                    leftValue = rxSourceLeftVal,
                    rightLabel = rxRightLabel,
                    rightValue = if (telemetry.senderConnected) rxRightVal else bitStr,
                    activeTier = rxEffectiveFmt?.tier,
                    peakLevel = telemetry.peakLevel,
                    statusFooter = rxLockLine,
                    dacMaxLine = rxDacMaxLine
                )
            }

            // 1.2 Screen-Off Music Mode quick tile on Receiver too
            item(key = "rx_screen_off") {
                BentoTile(
                    title = "Tắt màn hình nghe nhạc",
                    subtitle = "Chế độ nền đen tuyệt đối · giữ DAC & Wi-Fi không ngủ",
                    detailText = "Chạm đúp / Back để mở lại",
                    active = false,
                    badge = {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = Tangerine,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = onEnterScreenOff
                )
            }

            // 1.5 3 Streaming Modes (Movie / Music Video / Audiophile Master) synced 2-way!
            item(key = "rx_profiles") {
                StreamProfileSelectorSection(
                    activeProfile = activeProfile,
                    isWide = isWide,
                    onProfileFocused = onRevealTop,
                    onSelectProfile = callbacks.onSetStreamProfile
                )
            }

            // 1.8 Always-visible draggable touch Volume Bar synced 2-way with Notification & Sender!
            item(key = "rx_volume") {
                VolumeControlCard(
                    volumePercent = settings.streamVolumePercent,
                    muted = settings.streamMuted,
                    onSetVolume = callbacks.onSetVolumePercent
                )
            }

            // 2. Supported DAC Clock Pills
            if (telemetry.supportedRatesHz.isNotEmpty()) {
                item(key = "dac_rates") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        telemetry.supportedRatesHz.forEach { hz ->
                            val locked = telemetry.lockedSampleRateHz == hz
                            val label = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(hz / 1000.0)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (locked) Tangerine else MatteCard)
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (locked) InkOnOrange else TextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 3. Asymmetric Daybase Bento Grid
            item(key = "rx_bento") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoTile(
                        title = if (receiverRunning) "Máy nhận đang BẬT" else "Bật máy nhận Wi-Fi",
                        subtitle = "Lắng nghe mọi thiết bị phát qua AirPlay2 UDP + TCP Bit-Perfect",
                        detailText = if (receiverRunning) "Chạy nền 24/7 · Nhấn để tắt" else "Nhấn để bật",
                        active = receiverRunning,
                        onClick = { callbacks.onToggleReceiverService(!receiverRunning) },
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoTile(
                            title = "USB DAC Direct (UAC)",
                            subtitle = if (settings.preferDirectUsbDac) "Bỏ qua Android Mixer 48kHz" else "Dùng bộ trộn Android",
                            detailText = if (telemetry.dacConnected) telemetry.dacName else "Nhấn để bật/tắt",
                            active = settings.preferDirectUsbDac,
                            onClick = { callbacks.onTogglePreferDirectUsb(!settings.preferDirectUsbDac) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(126.dp)
                        )
                        BentoTile(
                            title = "Tự bật khi khởi động",
                            subtitle = if (isRoot) "${BridgeStateRepository.deviceDisplayName()} · Root sẵn sàng" else "Tự mở dịch vụ nhận nhạc khi bật máy",
                            detailText = if (settings.autoStartReceiverOnBoot) "Đang bật" else "Đang tắt",
                            active = settings.autoStartReceiverOnBoot,
                            onClick = { callbacks.onToggleAutoBootReceiver(!settings.autoStartReceiverOnBoot) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(118.dp)
                        )
                    }
                }
            }

            // 4. Toggle 3 modes in Notification (default ON, hideable)
            item(key = "rx_notif_toggle") {
                NotificationModesToggleStrip(
                    enabled = settings.showProfileNotification,
                    onToggle = callbacks.onToggleProfileNotification
                )
            }
        }
    }
}

@Composable
private fun ReceiverSpecsTab(
    telemetry: ReceiverTelemetry,
    callbacks: MainUiCallbacks
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "dac_rescan_tile") {
            BentoTile(
                title = telemetry.dacName,
                subtitle = "Nhấn để quét lại & xin quyền USB UAC1/UAC2 trực tiếp",
                detailText = telemetry.backend.label,
                active = telemetry.dacConnected,
                onClick = callbacks.onRescanUsbDac,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )
        }
        itemsIndexed(AudioQualityTier.entries, key = { i, t -> "${i}_${t.name}" }) { _, tier ->
            val isActive = telemetry.activeFormat?.tier == tier
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isActive) Tangerine else MatteCard)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cấp ${tier.level} · ${tier.technicalSpec}",
                        color = if (isActive) InkOnOrange else TextWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Bitrate tham chiếu: ${tier.bitrateRange}",
                        color = if (isActive) SubInkOnOrange else TextMuted,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(10.dp))
                QualityTierBadge(tier = tier)
            }
        }
    }
}

@Composable
private fun DiagnosticLogsTab(
    title: String,
    logs: List<String>,
    activeTier: AudioQualityTier?
) {
    val context = LocalContext.current
    val updateState by AppUpdater.state.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "app_update_card") {
            AppVersionUpdateCard(
                state = updateState,
                onCheckNow = { AppUpdater.checkForUpdate(context, manual = true, notifyIfNew = false) },
                onOpenDialog = { AppUpdater.openDialog() }
            )
        }
        item(key = "diag_tiers") {
            FiveTierPillStrip(activeTier = activeTier)
        }
        item(key = "diag_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MatteCard)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(title, color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                if (logs.isEmpty()) {
                    Text("Chưa có sự kiện nào được ghi nhận.", color = TextMuted, fontSize = 13.sp)
                } else {
                    logs.reversed().forEach { line ->
                        Text(line, color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}
