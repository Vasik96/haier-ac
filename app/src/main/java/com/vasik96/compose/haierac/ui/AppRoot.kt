package com.vasik96.compose.haierac.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.ui.components.LoadingState
import com.vasik96.compose.haierac.ui.icons.SymbolIcons
import com.vasik96.compose.haierac.ui.components.text
import com.vasik96.compose.haierac.ui.theme.AppSurfaces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class Destination(
    @StringRes val label: Int,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
) {
    Control(R.string.nav_control, Icons.Rounded.AcUnit, Icons.Outlined.AcUnit),
    Devices(R.string.nav_devices, SymbolIcons.DevicesFilled, SymbolIcons.Devices),
    Settings(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
}

/** Fade-through with a slight zoom: incoming grows in from 92 %, outgoing zooms past 104 %. */
private fun destinationTransform(back: Boolean): ContentTransform {
    val enter = fadeIn(tween(250)) + scaleIn(tween(300), initialScale = if (back) 1.04f else 0.92f)
    val exit = fadeOut(tween(150)) + scaleOut(
        tween(300),
        targetScale = if (back) 0.9f else 1.04f,
        transformOrigin = TransformOrigin.Center,
    )
    return enter togetherWith exit
}

@Composable
fun AppRoot(viewModel: HonViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        // None of the messages has an action: a short toast, not a snackbar over the controls.
        viewModel.messages.collect { Toast.makeText(context, it.text(context), Toast.LENGTH_SHORT).show() }
    }

    AnimatedContent(
        targetState = state.phase,
        transitionSpec = { destinationTransform(back = false) },
        modifier = Modifier
            .fillMaxSize()
            .background(AppSurfaces.background),
        label = "phase",
    ) { phase ->
        when (phase) {
            Phase.Starting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingState() }
            Phase.LoggedOut -> LoginScreen(
                initialEmail = state.email,
                busy = state.loginBusy,
                error = state.loginError,
                onLogin = viewModel::login,
            )
            Phase.LoggedIn -> MainTabs(viewModel, state, snackbarHostState)
        }
    }
}

@Composable
private fun MainTabs(viewModel: HonViewModel, state: AppState, snackbarHostState: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable { mutableStateOf(Destination.Control) }
    // Seekable so the predictive back gesture can scrub the transition with the finger.
    val navState = remember { SeekableTransitionState(saved) }
    val transition = rememberTransition(navState, label = "destination")
    val current = navState.targetState
    val snackbarHost: @Composable () -> Unit = { SnackbarHost(snackbarHostState) }

    fun navigate(to: Destination) {
        saved = to
        scope.launch { navState.animateTo(to) }
    }

    PredictiveBackHandler(enabled = navState.currentState != Destination.Control) { progress ->
        val from = navState.currentState
        try {
            progress.collect { navState.seekTo(it.progress, targetState = Destination.Control) }
            saved = Destination.Control
            navState.animateTo(Destination.Control)
        } catch (e: CancellationException) {
            scope.launch { navState.animateTo(from) }
            throw e
        }
    }

    // Live updates (MQTT) while the app is visible, on every tab.
    val realtimeOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, realtimeOwner) {
        realtimeOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.listenRealtime() }
    }

    // Names, schedules and firmware aren't in the live updates: reload them on return and every few minutes.
    val freshOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, freshOwner) {
        freshOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepFresh() }
    }

    // Poll the selected air conditioner while its controls are shown and the app is visible.
    val pollMac = state.selectedMac.takeIf { current == Destination.Control }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(pollMac, lifecycleOwner) {
        val mac = pollMac ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.refreshDevice(mac)
            viewModel.pollDevice(mac)
        }
    }

    val actions = remember(viewModel, state.selectedMac) { state.selectedMac?.let { acActions(viewModel, it) } }
    val schedules = remember(viewModel, state.selectedMac) { state.selectedMac?.let { scheduleActions(viewModel, it) } }
    // Settings of the selected appliance, shown over the Control tab.
    var settingsMac by rememberSaveable { mutableStateOf<String?>(null) }
    val settingsDevice = settingsMac?.let { state.devices[it] }
    BackHandler(enabled = settingsDevice != null && current == Destination.Control) { settingsMac = null }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = AppSurfaces.background,
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    val selected = destination == current
                    NavigationBarItem(
                        selected = selected,
                        onClick = { if (!selected) navigate(destination) },
                        icon = {
                            Icon(if (selected) destination.selectedIcon else destination.icon, contentDescription = null)
                        },
                        label = { Text(stringResource(destination.label)) },
                    )
                }
            }
        },
    ) { padding ->
        transition.AnimatedContent(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(WindowInsets.navigationBars),
            transitionSpec = { destinationTransform(back = targetState == Destination.Control) },
        ) { destination ->
            when (destination) {
                Destination.Control -> AnimatedContent(
                    targetState = settingsDevice?.appliance?.macAddress,
                    transitionSpec = { destinationTransform(back = targetState == null) },
                    label = "applianceSettings",
                ) { mac ->
                    val device = mac?.let { state.devices[it] }
                    if (device != null) {
                        ApplianceSettingsScreen(
                            device = device,
                            actions = ApplianceSettingsActions(
                                onBack = { settingsMac = null },
                                onLoadFirmware = { quiet -> viewModel.loadFirmware(mac, quiet) },
                                onUpdateFirmware = { viewModel.updateFirmware(mac, it) },
                                onSelfClean = { viewModel.startSelfClean(mac, it) },
                            ),
                            snackbarHost = snackbarHost,
                        )
                    } else {
                        ControlScreen(
                            state = state,
                            actions = actions ?: NoActions,
                            onSelect = viewModel::select,
                            onReloadAppliances = viewModel::loadAppliances,
                            onOpenDevices = { navigate(Destination.Devices) },
                            onRename = viewModel::rename,
                            onOpenSettings = { settingsMac = state.selectedMac },
                            scheduleActions = schedules ?: NoScheduleActions,
                            snackbarHost = snackbarHost,
                        )
                    }
                }
                Destination.Devices -> DevicesScreen(
                    state = state,
                    onRefresh = viewModel::loadAppliances,
                    onOpen = {
                        viewModel.select(it.macAddress)
                        navigate(Destination.Control)
                    },
                    snackbarHost = snackbarHost,
                )
                Destination.Settings -> SettingsScreen(
                    email = state.email,
                    onSignOut = viewModel::logout,
                    snackbarHost = snackbarHost,
                )
            }
        }
    }
}

private val NoActions = AcActions({}, {}, {}, {}, {}, { _, _ -> }, {}, { _, _ -> })

private val NoScheduleActions = ScheduleActions({}, { _, _ -> }, { _, _ -> }, {})

private fun scheduleActions(viewModel: HonViewModel, mac: String) = ScheduleActions(
    onLoad = { viewModel.loadSchedules(mac) },
    onCreate = { draft, onResult -> viewModel.createSchedule(mac, draft, onResult) },
    onActive = { schedule, active -> viewModel.setScheduleActive(mac, schedule, active) },
    onDelete = { viewModel.deleteSchedule(mac, it) },
)

private fun acActions(viewModel: HonViewModel, mac: String) = AcActions(
    onRetry = { viewModel.refreshAll(mac) },
    onPower = { on ->
        if (!on) viewModel.cancelPendingTemperature(mac)
        viewModel.command(mac) { ac, state -> if (on) ac.powerOnPlan(state) else ac.powerOffPlan() }
    },
    onMode = { mode -> viewModel.command(mac) { ac, _ -> ac.modePlan(mode) } },
    onFan = { speed -> viewModel.command(mac) { ac, _ -> ac.fanPlan(speed) } },
    onTemperature = { value -> viewModel.setTemperature(mac, value) },
    onAirflow = { axis, position -> viewModel.command(mac) { ac, _ -> ac.airflowPlan(axis, position) } },
    onEcoPilot = { option -> viewModel.command(mac) { ac, _ -> ac.ecoPilotPlan(option) } },
    onFeature = { feature, on -> viewModel.command(mac) { ac, _ -> ac.featurePlan(feature, on) } },
)
