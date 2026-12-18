package com.dronepeak.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private val Graphite = DP.Night
private val Panel = DP.Surface
private val Raised = DP.Raised
private val Line = DP.Hairline
private val Ink = DP.Ink
private val Muted = DP.Muted
private val Link = DP.Sky
private val Fcc = DP.Mint
private val Warning = DP.Amber
private val Danger = DP.Coral
private val Radius = DP.ControlShape
private val PanelShape = DP.PanelShape

class MainActivity : ComponentActivity() {
    private val viewModel: FccViewModel by viewModels()
    private var controlRequest by mutableIntStateOf(0)
    private var shortcutCloseRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeControlIntent(intent)
        // No ViewModel init before the activation gate: init() starts auto-FCC
        // (a hardware operation) and the update check. AppRoot calls it again
        // right after a successful activation; the core's own initialized
        // guard makes the second call a no-op.
        if (ActivationManager.isActivated(this)) viewModel.init()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(10, 14, 17)),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(10, 14, 17))
        )
        setContent {
            DronePeakTheme { AppRoot(viewModel, controlRequest, shortcutCloseRequested) { shortcutCloseRequested = false } }
        }
    }

    override fun onResume() {
        super.onResume()
        FloatingShortcutController.visible(this, true)
    }

    override fun onStop() {
        super.onStop()
        FloatingShortcutController.visible(this, false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeControlIntent(intent)
    }

    private fun consumeControlIntent(intent: Intent) {
        if (intent.getBooleanExtra("close_shortcut", false)) {
            shortcutCloseRequested = true
            intent.removeExtra("close_shortcut")
        }
        if (intent.getBooleanExtra("open_control", false)) {
            controlRequest++
            intent.removeExtra("open_control")
        }
    }
}

@Composable
internal fun DronePeakTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Link, onPrimary = Graphite,
        background = Graphite, onBackground = Ink,
        surface = Panel, onSurface = Ink,
        surfaceVariant = Raised, onSurfaceVariant = Muted,
        outline = Line, error = Danger
    ), content = content)
}

/** UI callback adapter. A null delegate is used only by the debug visual harness. */
internal class ControllerActions(private val delegate: FccViewModel?) {
    fun connect() { delegate?.connect() }
    fun enableFcc() { delegate?.enableFcc() }
    fun disableFcc() { delegate?.disableFcc() }
    fun probeSerial() { delegate?.probeSerial() }
    fun setLed(on: Boolean) { delegate?.setLed(on) }
    fun toggleAutoFcc() { delegate?.toggleAutoFcc() }
    fun startKeepalive() { delegate?.startKeepalive() }
    fun stopKeepalive() { delegate?.stopKeepalive() }
    fun launchDjiFly() { delegate?.launchDjiFly() }
    fun queryDeviceInfo() { delegate?.queryDeviceInfo() }
    fun runFccDiagnostic() { delegate?.runFccDiagnostic() }
    fun setManualSerial(serial: String) { delegate?.setManualSerial(serial) }
    fun checkForUpdates(force: Boolean) { delegate?.checkForUpdates(force) }
    fun installUpdate() { delegate?.installUpdate() }
    fun reDownloadUpdate() { delegate?.reDownloadUpdate() }
    fun downloadUpdate() { delegate?.downloadUpdate() }
}

/**
 * RC 2 is normally landscape; RC Pro 2 can rotate. Both available dimensions
 * matter: a wide, short viewport needs a rail to conserve vertical space.
 * The screen never assumes a controller's Android density from its pixel count.
 */
@Composable
private fun AppRoot(viewModel: FccViewModel, controlRequest: Int, closeRequested: Boolean, dismissClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shortcut by FloatingShortcutController.state.collectAsStateWithLifecycle()
    val actions = remember(viewModel) { ControllerActions(viewModel) }
    val context = LocalContext.current
    // Language and activation are DronePeak UI-layer state: the upstream core
    // AppState has neither field, and no hardware path may depend on them.
    val prefs = remember { context.getSharedPreferences("dronepeak", android.content.Context.MODE_PRIVATE) }
    var language by remember { mutableStateOf(AppLanguage.fromPref(prefs.getString("language", null))) }
    var isActivated by remember { mutableStateOf(ActivationManager.isActivated(context)) }
    var activationFailed by remember { mutableStateOf(false) }
    val setLanguage: (AppLanguage) -> Unit = { next ->
        language = next
        prefs.edit().putString("language", next.prefValue).apply()
    }
    val ui = TextCatalog.ui(language)
    var offerPermission by rememberSaveable { mutableStateOf(FloatingShortcutController.needsPermissionIntro(context)) }
    if (!isActivated) {
        // The activation screen is the only surface before the gate opens;
        // every controller-facing control lives behind it.
        ActivationScreen(
            language = language,
            activationFailed = activationFailed,
            activate = { code ->
                if (ActivationManager.activate(context, code)) {
                    isActivated = true
                    activationFailed = false
                    viewModel.init()
                } else {
                    activationFailed = true
                }
            },
            clearError = { activationFailed = false },
            setLanguage = setLanguage,
            exit = { (context as? android.app.Activity)?.finish() })
    } else {
        ControllerDashboard(state, language, setLanguage, actions, controlRequest = controlRequest)
    }
    if (closeRequested) ShortcutCloseDialog(ui, dismissClose)
    if (!closeRequested && offerPermission && shortcut.issue == ShortcutIssue.PERMISSION) {
        val dismiss = {
            offerPermission = false
            FloatingShortcutController.markPermissionIntroSeen(context)
        }
        AlertDialog(onDismissRequest = dismiss, shape = PanelShape, containerColor = Raised,
            title = { Text(ui.shortcutTitle) },
            text = { Text(ui.shortcutPermission + "\n\n" + ui.shortcutDetail) },
            confirmButton = { TextButton(onClick = {
                dismiss()
                FloatingShortcutController.requestPermission(context)
            }) { Text(ui.shortcutGrant) } },
            dismissButton = { TextButton(onClick = dismiss) { Text(ui.shortcutLater) } })
    }
}

@Composable
internal fun ControllerDashboard(state: AppState, language: AppLanguage, setLanguage: (AppLanguage) -> Unit,
    viewModel: ControllerActions, initialPage: Int = 0, controlRequest: Int = 0) {
    val ui = TextCatalog.ui(language)
    val pager = rememberPagerState(initialPage = initialPage) { 4 }
    // Presentation-only choice shared by the Control hero and the Info picker; see DroneModels.kt.
    val appContext = LocalContext.current
    var droneModel by remember { mutableStateOf(DroneModelStore.get(appContext)) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(controlRequest) { if (controlRequest > 0) pager.scrollToPage(0) }
    Column(Modifier.fillMaxSize().background(Graphite).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header(state, language, setLanguage, viewModel, pager.currentPage == 0)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val rail = maxWidth >= 600.dp || (maxWidth >= 560.dp && maxWidth > maxHeight)
            val select: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it) } }
            val pages: @Composable (Modifier) -> Unit = { modifier ->
                HorizontalPager(state = pager, modifier = modifier) { page ->
                    when (page) {
                        0 -> ControlPage(state, language, viewModel, droneModel)
                        1 -> InfoPage(state, language, viewModel, droneModel) {
                            droneModel = it
                            DroneModelStore.set(appContext, it)
                        }
                        2 -> LogPage(state, language)
                        else -> UpdatePage(state, language, viewModel)
                    }
                }
            }
            if (rail) {
                Row(Modifier.fillMaxSize()) {
                    Navigation(ui, pager.currentPage, state.updateAvailable, true, select)
                    pages(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    pages(Modifier.weight(1f).fillMaxWidth())
                    Navigation(ui, pager.currentPage, state.updateAvailable, false, select)
                }
            }
        }
    }
}

@Composable
private fun Header(state: AppState, language: AppLanguage, setLanguage: (AppLanguage) -> Unit,
                   viewModel: ControllerActions, showShortcut: Boolean) {
    val ui = TextCatalog.ui(language)
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(R.drawable.dronepeak_icon), null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(10.dp))
        Text(ui.brand, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, letterSpacing = (-0.6).sp)
        Spacer(Modifier.weight(1f))
        // Chip, not bare text: the controller model is a fixed fact about this device, so it
        // reads as a tag. Ellipsised so a long vendor string never pushes the actions off.
        Text(state.controllerModel.ifEmpty { ui.rcPanel }, color = Muted,
            fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp).clip(RoundedCornerShape(8.dp))
                .background(Raised).padding(horizontal = 10.dp, vertical = 5.dp))
        Spacer(Modifier.width(8.dp))
        if (showShortcut) { ShortcutSettings(ui); Spacer(Modifier.width(4.dp)) }
        // Same tonal pill language as every other secondary control; 40dp visual height, and
        // Material inflates the touch target to 48dp.
        FilledTonalButton(onClick = {
            setLanguage(if (language == AppLanguage.TR) AppLanguage.EN else AppLanguage.TR)
        }, modifier = Modifier.height(40.dp).semantics { contentDescription = ui.language },
            shape = CircleShape, contentPadding = PaddingValues(horizontal = 14.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Raised, contentColor = Ink)) {
            Icon(Icons.Rounded.Language, null, Modifier.size(18.dp), tint = Link)
            Spacer(Modifier.width(6.dp))
            Text(language.shortName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    HorizontalDivider(color = Line, thickness = 1.dp)
}

/** Available on activation and Control; reopening cannot undo an installation-scoped close. */
@Composable
internal fun ShortcutSettings(ui: UiText) {
    val context = LocalContext.current
    val shortcut by FloatingShortcutController.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, ui.shortcutTitle, Modifier.size(22.dp),
            tint = if (shortcut.enabled) Link else Muted)
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, shape = PanelShape, containerColor = Raised,
        title = { Text(ui.shortcutTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(ui.shortcutDetail)
                Text(when (shortcut.issue) {
                    ShortcutIssue.CLOSED -> ui.shortcutClosed
                    ShortcutIssue.PERMISSION -> ui.shortcutPermission
                    ShortcutIssue.UNAVAILABLE -> ui.shortcutUnavailable
                    ShortcutIssue.NONE -> if (shortcut.enabled) ui.shortcutActive else ui.working
                }, color = Muted)
                if (shortcut.issue == ShortcutIssue.PERMISSION) TextButton(onClick = {
                    FloatingShortcutController.requestPermission(context)
                }) { Text(ui.shortcutGrant) }
                if (shortcut.issue == ShortcutIssue.UNAVAILABLE) TextButton(onClick = {
                    FloatingShortcutController.ensureStarted(context)
                }) { Text(ui.retry) }
                if (shortcut.issue != ShortcutIssue.CLOSED) TextButton(onClick = { open = false; closing = true }) {
                    Text(ui.shortcutStop)
                }
            }
        }, confirmButton = { TextButton(onClick = { open = false }) { Text(ui.shortcutClose) } })
    if (closing) ShortcutCloseDialog(ui) { closing = false }
}

@Composable
private fun ShortcutCloseDialog(ui: UiText, dismiss: () -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, shape = PanelShape, containerColor = Raised,
        title = { Text(ui.shortcutCloseTitle) },
        text = { Column { Text(ui.shortcutCloseWarning); if (failed) Text(ui.shortcutUnavailable, color = Danger) } },
        confirmButton = { TextButton(onClick = {
            if (FloatingShortcutController.closeForInstallation(context)) dismiss() else failed = true
        }) { Text(ui.shortcutStop) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(ui.shortcutCancel) } })
}

@Composable
private fun Navigation(ui: UiText, current: Int, update: Boolean, rail: Boolean, select: (Int) -> Unit) {
    val labels = listOf(ui.control, ui.info, ui.log, ui.update)
    val icons = listOf(Icons.Rounded.SettingsRemote, Icons.Rounded.Info, Icons.Rounded.ReceiptLong, Icons.Rounded.CloudDownload)
    val item: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        val selected = current == index
        // The selected tab carries a short accent bar on its leading edge (rail) or top
        // edge (bottom bar), so the current page is legible without relying on fill alone.
        Box(modifier.clip(Radius).background(if (selected) Raised else Color.Transparent)
            .clickable(role = Role.Tab, onClick = { select(index) })
            .semantics { this.selected = selected }) {
            if (selected) Box(
                Modifier.align(if (rail) Alignment.CenterStart else Alignment.TopCenter)
                    .then(if (rail) Modifier.width(3.dp).height(22.dp) else Modifier.width(22.dp).height(3.dp))
                    .background(Link, RoundedCornerShape(2.dp))
            )
            Column(Modifier.fillMaxSize().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Box {
                    Icon(icons[index], labels[index], Modifier.size(22.dp), tint = if (selected) Link else Muted)
                    if (index == 3 && update) Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(Warning, CircleShape))
                }
                Spacer(Modifier.height(4.dp))
                Text(labels[index], color = if (selected) Ink else Muted, fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 14.sp, maxLines = 1)
            }
        }
    }
    if (rail) {
        Row(Modifier.fillMaxHeight()) {
            BoxWithConstraints(Modifier.width(76.dp).fillMaxHeight()) {
                val itemHeight = ((maxHeight - 30.dp) / 4).coerceIn(48.dp, 64.dp)
                Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { item(it, Modifier.fillMaxWidth().height(itemHeight)) }
                }
            }
            VerticalDivider(color = Line)
        }
    } else {
        Column {
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { item(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

/**
 * The primary control page reserves space for actions before the illustration.
 * Short landscape panels use two columns, while portrait stacks the same
 * components. Only secondary feedback may scroll; no action is hidden in a fold.
 */
@Composable
private fun ControlPage(state: AppState, language: AppLanguage, viewModel: ControllerActions, droneModel: DroneModel) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val landscape = maxWidth >= 540.dp || (maxWidth >= 460.dp && maxWidth > maxHeight)
        if (landscape) {
            Row(Modifier.widthIn(max = 1040.dp).heightIn(max = 520.dp).fillMaxSize()
                .align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AircraftPanel(state, language, viewModel, droneModel, Modifier.weight(0.43f).fillMaxHeight())
                Controls(state, language, viewModel, Modifier.weight(0.57f).heightIn(max = 380.dp).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AircraftPanel(state, language, viewModel, droneModel, Modifier.weight(1f).fillMaxWidth())
                Controls(state, language, viewModel, Modifier.fillMaxWidth().height(372.dp))
            }
        }
    }
}

@Composable
private fun AircraftPanel(state: AppState, language: AppLanguage, viewModel: ControllerActions,
                          droneModel: DroneModel, modifier: Modifier) {
    val ui = TextCatalog.ui(language)
    val connected = state.isConnected
    CardShell(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < 290.dp
            val horizontalHero = maxWidth > maxHeight * 1.3f
            Column(Modifier.fillMaxSize().padding(if (short) 12.dp else 16.dp)) {
                if (horizontalHero) {
                    Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            RegionStatus(state, ui, true)
                            ConnectIcon(state, viewModel, ui)
                        }
                        DroneHero(droneModel, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { RegionStatus(state, ui, short) }
                        ConnectIcon(state, viewModel, ui)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DroneHero(droneModel, Modifier.fillMaxSize())
                    }
                }
                if (!short) {
                    // The caption always says "illustrative": the picture is the user's choice,
                    // not something the app verified about the linked aircraft.
                    Text(if (droneModel == DroneModel.GENERIC) ui.droneIllustration
                        else droneModel.label + " · " + ui.droneIllustration,
                        color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth().height(52.dp).clip(Radius).background(Raised).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MicroLabel(ui.aircraftSerial)
                        Text(state.manualSerial.ifEmpty { state.aircraftSerial }.ifEmpty { ui.notDetected },
                            color = Ink, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { viewModel.probeSerial() },
                        enabled = !state.isHardwareBusy && !state.isProbingSerial && !state.isBusy,
                        modifier = Modifier.size(48.dp)) {
                        if (state.isProbingSerial) CircularProgressIndicator(Modifier.size(20.dp), color = Link, strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, ui.refreshSerial, Modifier.size(20.dp), tint = Muted)
                    }
                }
                Text(if (state.isHardwareBusy) ui.blockedBusy else if (!connected) ui.connectHint else ui.fccWriteNote,
                    color = Muted, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 30.dp))
            }
        }
    }
}

@Composable
private fun RegionStatus(state: AppState, ui: UiText, short: Boolean) {
    Column {
        MicroLabel(ui.region)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.isFccEnabled) ui.fcc else ui.regionUnknown,
                color = if (state.isFccEnabled) Fcc else Ink, fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold, fontSize = if (short) 30.sp else 42.sp,
                lineHeight = if (short) 36.sp else 48.sp, letterSpacing = (-1).sp)
            Spacer(Modifier.width(12.dp))
            // Link state is explicit state (isConnected), never inferred from message text.
            Row(Modifier.clip(CircleShape).background(Raised).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(if (state.isConnected) Link else Muted, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isConnected) ui.online else ui.offline,
                    color = if (state.isConnected) Ink else Muted, fontSize = 11.sp, lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        // Region verification (upstream v1.6.3): the radio's own readback,
        // shown only when it answered. Colour comes from the explicit
        // fccOutcome state, never from message text.
        if (state.regionReadback.isNotEmpty()) {
            Text("${ui.regionReadback}: ${state.regionReadback}",
                color = when (state.fccOutcome) {
                    "verified" -> Ink
                    "mismatch" -> Warning
                    else -> Muted
                },
                fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ConnectIcon(state: AppState, viewModel: ControllerActions, ui: UiText) {
    FilledTonalIconButton(onClick = { viewModel.connect() },
        enabled = !state.isHardwareBusy && !state.isBusy,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Raised, contentColor = Muted,
            disabledContainerColor = Raised, disabledContentColor = Muted)) {
        Icon(Icons.Rounded.Sensors, ui.connect, Modifier.size(22.dp), tint = if (state.isConnected) Link else Muted)
    }
}

@Composable
private fun Controls(state: AppState, language: AppLanguage, viewModel: ControllerActions, modifier: Modifier) {
    val ui = TextCatalog.ui(language)
    val blocked = state.isHardwareBusy || state.isBusy
    val keepaliveEnabled = state.isFccEnabled || state.isKeepaliveRunning
    val ledEnabled = state.isConnected && !state.isLedBusy
    var confirmCe by rememberSaveable { mutableStateOf(false) }
    if (confirmCe) {
        // Radio region changes can drop the link; the pilot may be airborne and the app cannot tell.
        AlertDialog(
            onDismissRequest = { confirmCe = false }, shape = PanelShape, containerColor = Raised,
            title = { Text(ui.ceConfirmTitle) },
            text = { Text(ui.ceConfirmBody) },
            confirmButton = { TextButton(onClick = { confirmCe = false; viewModel.disableFcc() }) { Text(ui.ceConfirmYes) } },
            dismissButton = { TextButton(onClick = { confirmCe = false }) { Text(ui.ceConfirmNo) } }
        )
    }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier) {
        val short = maxHeight < 270.dp
        // Enough height for the tile layout; otherwise the dense layouts below stay in force so
        // no control ever moves behind a scroll.
        // Budget (dp): action 56 + status 20 + tiles 64 + settings 97 + 3 gaps of 4 = ~250, so 262
        // leaves one feedback line (a 411dp-tall emulator window leaves ~275 here). Large text
        // grows the rows, so it falls back to the dense layout.
        val roomy = maxHeight >= 262.dp && fontScale <= 1.15f
        val statusSlim = short || (roomy && maxHeight < 330.dp)
        val toolHeight = if (maxHeight < 330.dp) 48.dp else 56.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(
            if (short) 1.dp else if (fontScale > 1.15f) 2.dp else 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    !state.isConnected -> Action(ui.connect, Icons.Rounded.Link, Link, !blocked,
                        Modifier.weight(1f), onClick = { viewModel.connect() })
                    state.isFccEnabled -> {
                        Action(ui.stopShort, Icons.Rounded.StopCircle, Danger, !blocked,
                            Modifier.weight(1f), outlined = true, onClick = { confirmCe = true })
                        Action(ui.reapply, Icons.Rounded.Autorenew, Fcc, !blocked,
                            Modifier.weight(1f), onClick = { viewModel.enableFcc() })
                    }
                    else -> Action(ui.enableFcc, Icons.Rounded.Bolt, Fcc, !blocked,
                        Modifier.weight(1f), onClick = { viewModel.enableFcc() })
                }
            }
            Box(Modifier.fillMaxWidth().height(((if (statusSlim) 20 else 32) * fontScale).dp)) {
                if (state.status == "connecting") {
                    // connect() reports no progress fraction (upstream behaviour), so show an
                    // indeterminate bar: without it the button just greys out and the tap looks ignored.
                    Column {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = Link, trackColor = Raised)
                        Spacer(Modifier.height(2.dp))
                        Text(ui.working, color = Link, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                    }
                } else if (state.isBusy) {
                    Column {
                        LinearProgressIndicator(progress = { state.busyProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(3.dp), color = Link, trackColor = Raised)
                        Spacer(Modifier.height(2.dp))
                        Text(ui.working, color = Link,
                            fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                    }
                } else {
                    // Upstream messages have no severity field. Keep prose neutral;
                    // never infer outcomes or colors from translated text fragments.
                    Text(TextCatalog.operationMessage(state.message, language).ifEmpty {
                        if (state.isConnected) ui.readyApplyFcc else ui.connectHint
                    }, color = Muted, fontSize = 12.sp, lineHeight = 16.sp,
                        maxLines = if (short) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.verticalScroll(rememberScrollState()))
                }
            }
            if (roomy) {
                // Three equal tiles, icon above label: scannable at a glance and easy to hit gloved.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Accents are per tool, not per state: flight, light on, light off.
                    ToolTile(ui.djiFly, ui.djiFly, Icons.Rounded.FlightTakeoff, Link, true,
                        false, Modifier.weight(1f)) { viewModel.launchDjiFly() }
                    ToolTile(ui.ledOn, ui.ledOn, Icons.Rounded.Lightbulb, Warning, ledEnabled,
                        state.isLedBusy, Modifier.weight(1f)) { viewModel.setLed(true) }
                    ToolTile(ui.ledOff, ui.ledOff, Icons.Rounded.Nightlight, Muted, ledEnabled,
                        false, Modifier.weight(1f)) { viewModel.setLed(false) }
                }
            } else if (short) {
                // Dense controller settings can leave only ~200dp of height.
                // Keep 48dp touch targets by putting the three tools on one row;
                // labels carry the meaning when there is no room for icons.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tool(ui.djiFly, ui.djiFly, Icons.Rounded.FlightTakeoff, true,
                        false, Modifier.weight(1f), toolHeight, true) { viewModel.launchDjiFly() }
                    Tool(ui.ledOn, ui.ledOn, Icons.Rounded.Lightbulb, ledEnabled,
                        state.isLedBusy, Modifier.weight(1f), toolHeight, true) { viewModel.setLed(true) }
                    Tool(ui.ledOff, ui.ledOff, Icons.Rounded.PowerSettingsNew, ledEnabled,
                        false, Modifier.weight(1f), toolHeight, true) { viewModel.setLed(false) }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tool(ui.djiFly, ui.djiFly, Icons.Rounded.FlightTakeoff, true,
                        false, Modifier.weight(1f), toolHeight) { viewModel.launchDjiFly() }
                    Tool(ui.ledOn, ui.ledOn, Icons.Rounded.Lightbulb, ledEnabled,
                        state.isLedBusy, Modifier.weight(1f), toolHeight) { viewModel.setLed(true) }
                    Tool(ui.ledOff, ui.ledOff, Icons.Rounded.PowerSettingsNew, ledEnabled,
                        false, Modifier.weight(1f), toolHeight) { viewModel.setLed(false) }
                }
            }
            if (roomy) {
                // One grouped card: each setting says what it does, so nobody has to guess.
                CardShell(Modifier.fillMaxWidth()) {
                    Column {
                        SettingRow(ui.autoFcc, ui.autoFccDetail, state.autoFcc) { viewModel.toggleAutoFcc() }
                        HorizontalDivider(color = Line)
                        SettingRow(ui.keepalive,
                            if (state.isKeepaliveRunning) ui.keepaliveActive else ui.keepaliveInactive,
                            state.isKeepaliveRunning, enabled = keepaliveEnabled) {
                            if (state.isKeepaliveRunning) viewModel.stopKeepalive() else viewModel.startKeepalive()
                        }
                    }
                }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle(ui.autoFcc, state.autoFcc, ui.autoFccDetail, Modifier.weight(1f)) { viewModel.toggleAutoFcc() }
                Toggle(ui.keepalive, state.isKeepaliveRunning, ui.keepaliveInactive, Modifier.weight(1f), enabled = keepaliveEnabled) {
                    if (state.isKeepaliveRunning) viewModel.stopKeepalive() else viewModel.startKeepalive()
                }
            }
            val feedback = when {
                state.isHardwareBusy -> ui.blockedBusy
                !state.isConnected -> ui.blockedNeedLink
                state.isLedBusy -> ui.ledBusy
                state.ledStatus.isNotEmpty() -> TextCatalog.operationMessage(state.ledStatus, language)
                else -> ""
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Reserve whole text lines so large text never paints half a
                // clipped line. Feedback can scroll without moving any control.
                val lineHeight = 15 * fontScale
                val lines = (maxHeight.value / lineHeight).toInt().coerceAtLeast(1)
                Column(Modifier.fillMaxWidth().heightIn(max = (lines * lineHeight).dp)
                    .verticalScroll(rememberScrollState())) {
                    // Per-frame ACK summary of the last apply (upstream v1.6.3 shows it
                    // whenever the region could not be verified): technical, monospace,
                    // never classified into a colour.
                    if (state.lastAckSummary.isNotEmpty() && state.fccOutcome != "verified") {
                        Text(TextCatalog.operationMessage(state.lastAckSummary, language), color = Muted,
                            fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    Text(feedback, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun Action(label: String, icon: ImageVector, accent: Color, enabled: Boolean,
                   modifier: Modifier = Modifier, outlined: Boolean = false, onClick: () -> Unit) {
    // Three tiers, one geometry (56dp, 16dp corners, icon + 10dp + label, centred):
    //   primary     filled with the meaning colour
    //   secondary   tonal, no border, icon carries the meaning colour
    //   destructive outlined in Danger only, so "stop" never looks like a routine option
    val destructive = outlined && accent == Danger
    val tonal = outlined && !destructive
    val primary = !tonal && !destructive
    Button(onClick = onClick, enabled = enabled, modifier = modifier.height(56.dp), shape = RoundedCornerShape(28.dp),
        // The primary pill hugs its icon badge on the left, so it gets a smaller start inset.
        contentPadding = PaddingValues(start = if (primary) 12.dp else 20.dp, end = 20.dp),
        // A disabled secondary would otherwise be Panel on Panel (invisible inside a card), so it
        // keeps a hairline: the button is still there, just inactive.
        border = when {
            destructive -> BorderStroke(1.dp, if (enabled) accent else Line)
            tonal && !enabled -> BorderStroke(1.dp, Line)
            else -> null
        },
        colors = ButtonDefaults.buttonColors(
            containerColor = when { tonal -> Raised; destructive -> Panel; else -> accent },
            contentColor = when { tonal -> Ink; destructive -> accent; else -> Graphite },
            disabledContainerColor = if (tonal || destructive) Panel else Raised, disabledContentColor = Muted
        )) {
        if (primary) {
            // Dark circular badge carrying the icon in the button's own colour: same palette,
            // but the button reads as an object with a focal point instead of a flat slab.
            Box(Modifier.size(34.dp).background(if (enabled) Graphite else Panel, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (enabled) accent else Muted)
            }
        } else {
            Icon(icon, null, Modifier.size(20.dp), tint = if (tonal && enabled) accent else LocalContentColor.current)
        }
        Spacer(Modifier.width(10.dp))
        Text(label, fontWeight = FontWeight.Bold, fontSize = if (primary) 15.sp else 14.sp, lineHeight = 18.sp,
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun Tool(label: String, description: String, icon: ImageVector, enabled: Boolean,
                 running: Boolean, modifier: Modifier, height: Dp, compact: Boolean = false, onClick: () -> Unit) {
    // Tonal fill instead of an outline: secondary tools sit one step above the card, so the
    // primary Action stays the only element with a saturated fill.
    Surface(onClick = onClick, enabled = enabled, modifier = modifier.height(height)
        .semantics { contentDescription = description }, shape = Radius, color = if (enabled) Raised else Panel,
        contentColor = if (enabled) Ink else Muted,
        border = if (enabled) null else BorderStroke(1.dp, Line)) {
        if (compact) {
            Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                Text(label, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
                    maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (running) CircularProgressIndicator(Modifier.size(20.dp), color = Link, strokeWidth = 2.dp)
                else Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(label, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2)
            }
        }
    }
}

/** Icon-over-label tile. Fixed 76dp so the row height is predictable for the layout budget. */
@Composable
private fun ToolTile(label: String, description: String, icon: ImageVector, accent: Color, enabled: Boolean,
                     running: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled,
        modifier = modifier.height(64.dp).semantics { contentDescription = description },
        shape = RoundedCornerShape(16.dp), color = if (enabled) Raised else Panel,
        contentColor = if (enabled) Ink else Muted,
        border = if (enabled) null else BorderStroke(1.dp, Line)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (running) CircularProgressIndicator(Modifier.size(26.dp), color = accent, strokeWidth = 2.5.dp)
            else Icon(icon, null, Modifier.size(26.dp), tint = if (enabled) accent else Muted)
            Spacer(Modifier.height(4.dp))
            Text(label, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SettingRow(label: String, detail: String, checked: Boolean, enabled: Boolean = true, change: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = { change() })
        .padding(horizontal = 14.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = if (enabled) Ink else Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detail, color = Muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedThumbColor = Graphite, checkedTrackColor = Fcc,
                uncheckedThumbColor = Muted, uncheckedTrackColor = Raised, uncheckedBorderColor = Line))
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, description: String, modifier: Modifier,
                   enabled: Boolean = true, change: () -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(Radius).background(Panel).border(1.dp, Line, Radius)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = { change() })
        .semantics { contentDescription = description }
        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (enabled) Ink else Muted, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedThumbColor = Graphite, checkedTrackColor = Fcc,
                uncheckedThumbColor = Muted, uncheckedTrackColor = Raised))
    }
}

@Composable
private fun InfoPage(state: AppState, language: AppLanguage, viewModel: ControllerActions, droneModel: DroneModel,
                     selectDroneModel: (DroneModel) -> Unit) {
    val ui = TextCatalog.ui(language)
    ScrollPage(ui.deviceInfo, ui.infoSubtitle) {
        CardShell(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Readout(ui.controller, state.controllerModel.ifEmpty { ui.unknown })
                Readout(ui.connection, if (state.isConnected) ui.connected else ui.disconnected)
                Readout(ui.version, BuildConfig.VERSION_NAME)
                Readout(ui.aircraftSerial, state.manualSerial.ifEmpty { state.aircraftSerial }.ifEmpty { ui.notDetected })
                Note(ui.fccWriteNote)
                Action(if (state.isQueryingInfo) ui.working else ui.query, Icons.Rounded.Memory, Link,
                    state.isConnected && !state.isHardwareBusy && !state.isQueryingInfo,
                    Modifier.fillMaxWidth(), outlined = true) { viewModel.queryDeviceInfo() }
                if (!state.isConnected || state.isHardwareBusy) {
                    Note(if (state.isHardwareBusy) ui.blockedBusy else ui.blockedNeedLink)
                }
                if (state.deviceInfo.isNotEmpty()) {
                    HorizontalDivider(color = Line)
                    Text(TextCatalog.operationMessage(state.deviceInfo, language), color = Ink,
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 19.sp)
                }
            }
        }
        DiagnosticCard(state, language, viewModel)
        DronePicker(ui, droneModel, selectDroneModel)
        ManualSerial(state, language, viewModel)
        CardShell(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MicroLabel(ui.sourceAndLicense)
                LinkButton(ui.sourceGithub, "https://github.com/emrkavak/DronePeak-FCC", Icons.Rounded.Code)
                Readout(ui.license, "AGPL-3.0")
            }
        }
    }
}

/**
 * Aircraft picture on the Control page. The product photos have white backgrounds, so they sit
 * on a white stage instead of showing as unexplained white boxes on the dark card; the bundled
 * render is transparent and keeps the dark card.
 */
@Composable
private fun DroneHero(model: DroneModel, modifier: Modifier) {
    if (model == DroneModel.GENERIC) {
        Image(painterResource(model.image), null, modifier, contentScale = ContentScale.Fit)
    } else {
        Box(modifier.clip(Radius).background(Color.White), contentAlignment = Alignment.Center) {
            Image(painterResource(model.image), model.label, Modifier.fillMaxSize().padding(6.dp),
                contentScale = ContentScale.Fit)
        }
    }
}

@Composable
private fun DronePicker(ui: UiText, selected: DroneModel, select: (DroneModel) -> Unit) {
    CardShell(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MicroLabel(ui.droneModel)
            Note(ui.droneModelHint)
            // Two equal columns; an odd last row gets an empty weighted slot so tiles stay aligned.
            DroneModel.entries.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { model ->
                        val on = model == selected
                        Surface(onClick = { select(model) }, modifier = Modifier.weight(1f).height(72.dp)
                            .semantics { this.selected = on },
                            shape = RoundedCornerShape(16.dp), color = Raised,
                            border = if (on) BorderStroke(2.dp, Link) else null) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(56.dp).clip(Radius)
                                    .background(if (model == DroneModel.GENERIC) Graphite else Color.White),
                                    contentAlignment = Alignment.Center) {
                                    Image(painterResource(model.image), null, Modifier.fillMaxSize().padding(2.dp),
                                        contentScale = ContentScale.Fit)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(if (model == DroneModel.GENERIC) ui.droneModelGeneric else model.label,
                                    color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 2, modifier = Modifier.weight(1f))
                                if (on) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = Link)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ManualSerial(state: AppState, language: AppLanguage, viewModel: ControllerActions) {
    val ui = TextCatalog.ui(language)
    var serial by rememberSaveable(state.manualSerial, state.aircraftSerial) {
        mutableStateOf(state.manualSerial.ifEmpty { state.aircraftSerial })
    }
    CardShell(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MicroLabel(ui.manualSerial)
            Note(ui.manualSerialHint)
            OutlinedTextField(value = serial, onValueChange = { serial = it },
                label = { Text(ui.aircraftSerial) }, singleLine = true,
                enabled = !state.isHardwareBusy, shape = Radius, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(ui.useManualSerial, Icons.Rounded.Check, Link, !state.isHardwareBusy && serial.isNotBlank(),
                    Modifier.weight(1f)) { viewModel.setManualSerial(serial) }
                // Same height and corner as the Action beside it, so the pair sits on one baseline.
                FilledTonalIconButton(onClick = { serial = ""; viewModel.setManualSerial("") },
                    enabled = !state.isHardwareBusy && state.manualSerial.isNotEmpty(),
                    modifier = Modifier.size(56.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Raised, contentColor = Danger,
                        disabledContainerColor = Panel, disabledContentColor = Muted)) {
                    Icon(Icons.Rounded.Close, ui.clearManualSerial, Modifier.size(22.dp))
                }
            }
            Action(if (state.isProbingSerial) ui.working else ui.refreshSerial, Icons.Rounded.Refresh, Link,
                !state.isHardwareBusy && !state.isProbingSerial, Modifier.fillMaxWidth(), outlined = true) {
                viewModel.probeSerial()
            }
            if (state.isHardwareBusy) Note(ui.blockedBusy)
        }
    }
}

/**
 * FCC diagnostic (upstream v1.6.3): sends one round of the FCC profile, waits
 * for each ACK, and shows a per-frame report users can copy or share into a
 * GitHub issue.
 */
@Composable
private fun DiagnosticCard(state: AppState, language: AppLanguage, viewModel: ControllerActions) {
    val ui = TextCatalog.ui(language)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    CardShell(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MicroLabel(ui.fccDiagnostic)
            Note(ui.fccDiagnosticHint)
            Action(if (state.isRunningDiagnostic) ui.working else ui.runDiagnostic,
                Icons.Rounded.Troubleshoot, Link,
                state.isConnected && !state.isHardwareBusy && !state.isRunningDiagnostic,
                Modifier.fillMaxWidth(), outlined = true) { viewModel.runFccDiagnostic() }
            // A disabled control says why, directly under it.
            if (!state.isRunningDiagnostic && (!state.isConnected || state.isHardwareBusy)) {
                Note(if (!state.isConnected) ui.blockedNeedLink else ui.blockedBusy)
            }
            if (state.isKeepaliveRunning && !state.isRunningDiagnostic) Note(ui.diagnosticKeepaliveTip)
            if (state.diagnosticReport.isNotEmpty()) {
                // The core emits "FreeFCC FCC diagnostic"; the DronePeak layer
                // rebrands it here (render, clipboard, share), never in the core.
                val report = TextCatalog.diagnosticReport(state.diagnosticReport)
                HorizontalDivider(color = Line)
                // Monospace and scrollable on both axes: the per-frame table is
                // wider than the card on the RC 2 panel.
                Box(Modifier.fillMaxWidth().heightIn(max = 360.dp)
                    .horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
                    Text(report, color = Ink, fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp, lineHeight = 14.sp, softWrap = false)
                }
                Action(ui.copyReport, Icons.Rounded.ContentCopy, Link, true,
                    Modifier.fillMaxWidth(), outlined = true) {
                    clipboard.setText(AnnotatedString(report))
                    Toast.makeText(context, ui.reportCopied, Toast.LENGTH_SHORT).show()
                }
                Action(ui.shareReport, Icons.Rounded.Share, Link, true,
                    Modifier.fillMaxWidth(), outlined = true) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, ui.diagnosticShareSubject)
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, ui.shareReport)) }
                        .onFailure {
                            Toast.makeText(context, ui.shareUnavailable, Toast.LENGTH_SHORT).show()
                        }
                }
            }
        }
    }
}

@Composable
private fun LogPage(state: AppState, language: AppLanguage) {
    val ui = TextCatalog.ui(language)
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageTitle(ui.activityLog, ui.logSubtitle)
        Spacer(Modifier.height(16.dp))
        if (state.logMessages.isEmpty()) {
            CardShell(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp)) {
                    Icon(Icons.Rounded.Terminal, null, Modifier.size(28.dp), tint = Muted)
                    Spacer(Modifier.height(12.dp))
                    Note(ui.noActivity)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                items(state.logMessages) { entry ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text(TextCatalog.operationMessage(entry, language), color = Ink,
                            fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 19.sp)
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = Line)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatePage(state: AppState, language: AppLanguage, viewModel: ControllerActions) {
    val ui = TextCatalog.ui(language)
    ScrollPage(ui.updates, ui.updateSubtitle) {
        CardShell(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MicroLabel(ui.currentVersion(BuildConfig.VERSION_NAME))
                when {
                    state.isCheckingUpdate -> {
                        CircularProgressIndicator(Modifier.size(24.dp), color = Link, strokeWidth = 2.dp)
                        Note(ui.checkingLatest)
                    }
                    state.updateInfo == null -> {
                        Text(if (state.updateChecked) ui.updateCheckFailed else ui.checkingLatest,
                            color = Ink, fontSize = 16.sp)
                        Action(ui.retry, Icons.Rounded.Refresh, Link, true, Modifier.fillMaxWidth()) {
                            viewModel.checkForUpdates(force = true)
                        }
                    }
                    else -> {
                        val info = state.updateInfo
                        Text(if (state.updateAvailable) ui.updateAvailableTitle(info.version) else ui.upToDate,
                            color = if (state.updateAvailable) Warning else Fcc,
                            fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Readout(ui.latest, info.version)
                        Readout(ui.released, info.publishedAt.take(10))
                        if (info.apkSize > 0) Readout(ui.size, "%.1f MB".format(info.apkSize / 1048576.0))
                        // Upstream v1.6.3 update flow: download, install, download again.
                        // Cancellation and staging stages belong to the old DronePeak
                        // DownloadManager flow, which the core flow replaced.
                        when {
                            state.isDownloadingUpdate -> {
                                LinearProgressIndicator(progress = { state.updateDownloadProgress.coerceIn(0f, 1f) },
                                    color = Link, trackColor = Raised, modifier = Modifier.fillMaxWidth())
                                // Reason line for the disabled Check Again below.
                                Note(ui.downloadingDronePeakUpdate)
                            }
                            state.isUpdateDownloaded -> {
                                Note(ui.updateReadyToInstall)
                                Action(ui.installDronePeakUpdate, Icons.Rounded.InstallMobile, Link, true,
                                    Modifier.fillMaxWidth()) { viewModel.installUpdate() }
                                Action(ui.redownload, Icons.Rounded.Refresh, Link, true,
                                    Modifier.fillMaxWidth(), outlined = true) { viewModel.reDownloadUpdate() }
                            }
                            state.updateAvailable && info.downloadUrl.isNotBlank() -> {
                                Action(ui.downloadDronePeakUpdate, Icons.Rounded.Download, Link, true,
                                    Modifier.fillMaxWidth()) { viewModel.downloadUpdate() }
                            }
                        }
                        Action(ui.checkAgain, Icons.Rounded.Refresh, Link, !state.isDownloadingUpdate,
                            Modifier.fillMaxWidth(), outlined = true) { viewModel.checkForUpdates(force = true) }
                    }
                }
            }
        }
        state.updateInfo?.let { info ->
            CardShell(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MicroLabel(ui.changelog)
                    Note(info.changelog.ifEmpty { ui.noChangelog })
                }
            }
        }
    }
}

@Composable
private fun ScrollPage(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 900.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PageTitle(title, subtitle)
            content()
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
        Note(subtitle)
    }
}

@Composable
private fun CardShell(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(modifier = modifier, color = Panel, shape = PanelShape, border = BorderStroke(1.dp, Line), content = content)
}

/** Sentence case: wide-tracked capitals read as shouting at 10sp and lose legibility in glare. */
@Composable
private fun MicroLabel(text: String) {
    Text(text, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Note(text: String) {
    Text(text, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
private fun Readout(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(0.4f))
        Text(value, color = Ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(0.6f))
    }
}

@Composable
private fun LinkButton(label: String, url: String, icon: ImageVector) {
    val context = LocalContext.current
    val ui = TextCatalog.ui(AppLanguage.fromPref(
        context.getSharedPreferences("dronepeak", android.content.Context.MODE_PRIVATE).getString("language", null)))
    var unavailable by remember { mutableStateOf(false) }
    Action(label, icon, Link, true, Modifier.fillMaxWidth(), outlined = true) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { unavailable = true }
    }
    if (unavailable) Note(ui.browserUnavailable)
}
