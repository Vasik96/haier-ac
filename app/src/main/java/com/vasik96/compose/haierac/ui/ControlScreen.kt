package com.vasik96.compose.haierac.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vasik96.compose.haierac.R
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import kotlin.math.roundToInt
import com.vasik96.compose.haierac.ui.components.AnimatedText
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import com.vasik96.compose.haierac.ui.components.StatusTone
import com.vasik96.compose.haierac.ui.components.StatusPill
import com.vasik96.compose.haierac.ui.components.AppDialog
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import com.vasik96.compose.haierac.ui.theme.AppSurfaces
import com.vasik96.compose.haierac.ui.icons.AirflowIcons
import com.vasik96.compose.haierac.data.AcFeature
import com.vasik96.compose.haierac.data.Airflow
import com.vasik96.compose.haierac.data.AirflowAxis
import com.vasik96.compose.haierac.data.EcoPilot
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SensorsOff
import com.vasik96.compose.haierac.data.AcMode
import com.vasik96.compose.haierac.data.AcStatus
import com.vasik96.compose.haierac.data.AirConditioner
import com.vasik96.compose.haierac.data.Appliance
import com.vasik96.compose.haierac.data.FanSpeed
import com.vasik96.compose.haierac.data.RangeParameter
import com.vasik96.compose.haierac.ui.components.CheckSwitch
import com.vasik96.compose.haierac.ui.components.EmptyState
import com.vasik96.compose.haierac.ui.components.IconBadge
import com.vasik96.compose.haierac.ui.components.LoadingState
import com.vasik96.compose.haierac.ui.components.NoticeCard
import com.vasik96.compose.haierac.ui.components.ScreenScaffold
import com.vasik96.compose.haierac.ui.components.SectionHeader
import com.vasik96.compose.haierac.ui.components.SegmentedGroup
import com.vasik96.compose.haierac.ui.components.itemColors
import com.vasik96.compose.haierac.ui.components.text
import java.text.DecimalFormat

class AcActions(
    val onRetry: () -> Unit,
    val onPower: (Boolean) -> Unit,
    val onMode: (AcMode) -> Unit,
    val onFan: (FanSpeed) -> Unit,
    val onTemperature: (Double) -> Unit,
    /** Fixed position 1..n, or null to swing. */
    val onAirflow: (AirflowAxis, Int?) -> Unit,
    val onEcoPilot: (EcoPilot) -> Unit,
    val onFeature: (AcFeature, Boolean) -> Unit,
)

@Composable
fun ControlScreen(
    state: AppState,
    actions: AcActions,
    onSelect: (String) -> Unit,
    onReloadAppliances: () -> Unit,
    onOpenDevices: () -> Unit,
    onRename: (mac: String, name: String, onResult: (UiMessage?) -> Unit) -> Unit,
    onOpenSettings: () -> Unit,
    scheduleActions: ScheduleActions,
    snackbarHost: @Composable () -> Unit,
) {
    val acs = state.appliances.filter { it.isAirConditioner }
    val appliance = acs.firstOrNull { it.macAddress == state.selectedMac }
    val device = appliance?.let { state.devices[it.macAddress] }
    var renaming by rememberSaveable { mutableStateOf(false) }
    if (renaming && appliance != null) {
        RenameDialog(
            current = appliance.nickName ?: appliance.displayName,
            onRename = { name, onResult -> onRename(appliance.macAddress, name, onResult) },
            onDismiss = { renaming = false },
        )
    }
    val ac = device?.ac
    // Parsing the state map is cheap, but not free: only redo it when the state changes.
    val deviceState = device?.state
    val status = remember(ac, deviceState) { if (ac != null && deviceState != null) ac.status(deviceState) else null }
    val schedulesLoaded = device?.schedules?.value != null
    LaunchedEffect(appliance?.macAddress, ac != null) {
        if (ac != null && !schedulesLoaded) scheduleActions.onLoad()
    }

    ScreenScaffold(
        title = appliance?.displayName ?: stringResource(R.string.app_name),
        onEditTitle = if (appliance != null) ({ renaming = true }) else null,
        subtitleContent = if (device == null || status == null) null else ({
            when {
                !device.connected -> StatusPill(
                    stringResource(R.string.status_offline), Icons.Rounded.CloudOff, StatusTone.Error,
                )
                !status.power -> StatusPill(
                    stringResource(R.string.status_off), Icons.Rounded.PowerSettingsNew, StatusTone.Neutral,
                )
                status.selfCleaning != null -> StatusPill(
                    stringResource(R.string.status_self_cleaning), Icons.Rounded.CleaningServices, StatusTone.Active,
                )
                else -> StatusPill(
                    text = status.mode?.let { stringResource(R.string.status_running_mode, stringResource(it.label)) }
                        ?: stringResource(R.string.status_running),
                    icon = status.mode?.icon ?: Icons.Rounded.PowerSettingsNew,
                    tone = StatusTone.Active,
                )
            }
        }),
        snackbarHost = snackbarHost,
        actions = {
            // Also while the state shown is the one from the last launch and the cloud hasn't answered yet.
            val busy = device?.sending == true || device?.fresh == false
            AnimatedContent(targetState = busy, label = "sending") { sending ->
                if (sending) {
                    val label = stringResource(if (device?.sending == true) R.string.device_sending else R.string.refresh)
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.size(36.dp).semantics { contentDescription = label })
                    }
                } else if (appliance != null) {
                    IconButton(onClick = actions.onRetry, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                }
            }
            if (appliance != null) {
                IconButton(onClick = onOpenSettings, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.appliance_settings))
                }
            }
        },
    ) {
        if (acs.size > 1) {
            item(key = "selector") {
                AcSelector(acs, state.selectedMac, onSelect, Modifier.padding(bottom = 8.dp))
            }
        }

        if (appliance != null && ac != null && status != null && device != null) {
            acItems(ac, status, device, actions, scheduleActions)
            return@ScreenScaffold
        }
        item(key = "content") {
            when {
                appliance == null && state.appliancesLoading -> LoadingState()
                appliance == null && state.appliancesError != null -> EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = stringResource(R.string.error_title),
                    body = state.appliancesError.text(),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    action = { RetryButton(onReloadAppliances) },
                )
                appliance == null -> EmptyState(
                    icon = Icons.Rounded.AcUnit,
                    title = stringResource(R.string.control_no_ac_title),
                    body = stringResource(R.string.control_no_ac_body),
                    shape = MaterialShapes.Sunny,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    action = {
                        Button(onClick = onOpenDevices, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Devices, null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.nav_devices))
                        }
                    },
                )
                ac == null && device?.error != null && !device.loading -> EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = stringResource(R.string.error_title),
                    body = device.error.text(),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    action = { RetryButton(actions.onRetry) },
                )
                else -> LoadingState(text = stringResource(R.string.control_connecting, appliance.displayName))
            }
        }
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    Button(onClick = onClick, shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Rounded.Refresh, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.retry))
    }
}

/**
 * The controls as separate list items, so the list composes only what is on screen (the first frame
 * after launch is cheaper) and each section skips recomposition on its own.
 */
private fun LazyListScope.acItems(
    ac: AirConditioner,
    status: AcStatus,
    device: DeviceState,
    actions: AcActions,
    scheduleActions: ScheduleActions,
) {
    // A running self-clean cycle can't be interrupted from the app: lock the controls until it ends.
    val online = device.connected && status.selfCleaning == null
    // Sending a setting turns the unit on, so settings wait until it is on.
    val settingsEnabled = online && (status.power || !ac.settingsTurnOn)

    item(key = "notices") {
        Column(Modifier.animateItem()) {
            AnimatedVisibility(
                visible = device.connected && status.selfCleaning != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                NoticeCard(
                    icon = Icons.Rounded.CleaningServices,
                    title = stringResource(R.string.status_self_cleaning),
                    body = stringResource(R.string.self_clean_locked),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            AnimatedVisibility(visible = !device.connected) {
                NoticeCard(
                    icon = Icons.Rounded.CloudOff,
                    title = stringResource(R.string.status_offline),
                    body = stringResource(R.string.device_offline),
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }

    item(key = "hero") {
        HeroCard(
            ac = ac,
            status = status,
            target = device.pendingTemperature ?: status.targetTemperature,
            online = online,
            settingsEnabled = settingsEnabled,
            actions = actions,
        )
    }

    if (ac.modes.isNotEmpty()) {
        item(key = "mode") {
            Column(Modifier.animateItem()) {
                SectionHeader(stringResource(R.string.section_mode))
                ChoiceGroup(
                    options = ac.modes,
                    isChecked = { status.power && status.mode == it },
                    onCheck = actions.onMode,
                    enabled = online,
                    icon = { it.icon },
                    label = { stringResource(it.label) },
                )
            }
        }
    }

    if (ac.fanSpeeds.isNotEmpty()) {
        item(key = "fan") {
            Column(Modifier.animateItem()) {
                SectionHeader(stringResource(R.string.section_fan))
                ChoiceGroup(
                    options = ac.fanSpeeds,
                    isChecked = { status.fanSpeed == it },
                    onCheck = actions.onFan,
                    enabled = settingsEnabled,
                    icon = { it.icon },
                    label = { stringResource(it.label) },
                )
            }
        }
    }

    if (ac.airflowAxes.isNotEmpty() || ac.ecoPilotOptions.isNotEmpty()) {
        item(key = "airflowHeader") { SectionHeader(stringResource(R.string.section_airflow), Modifier.animateItem()) }
        val count = ac.airflowAxes.size + if (ac.ecoPilotOptions.isNotEmpty()) 1 else 0
        ac.airflowAxes.forEachIndexed { index, axis ->
            item(key = "airflow-$axis") {
                AirflowCard(
                    ac = ac,
                    axis = axis,
                    airflow = status.airflow[axis],
                    enabled = settingsEnabled,
                    onSelect = { actions.onAirflow(axis, it) },
                    shape = cardShape(index, count),
                    modifier = Modifier.animateItem().padding(bottom = 4.dp),
                )
            }
        }
        if (ac.ecoPilotOptions.isNotEmpty()) {
            item(key = "ecoPilot") {
                OptionCard(
                    icon = Icons.Rounded.Sensors,
                    title = stringResource(R.string.eco_pilot),
                    value = status.ecoPilot?.let { stringResource(it.label) },
                    shape = cardShape(count - 1, count),
                    modifier = Modifier.animateItem(),
                ) {
                    ChoiceGroup(
                        options = ac.ecoPilotOptions,
                        isChecked = { status.ecoPilot == it },
                        onCheck = actions.onEcoPilot,
                        enabled = settingsEnabled,
                        icon = { it.icon },
                        label = { stringResource(it.shortLabel) },
                        uncheckedContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
                        height = 56.dp,
                    )
                }
            }
        }
    }

    if (ac.features.isNotEmpty()) {
        item(key = "features") {
            Column(Modifier.animateItem()) {
                SectionHeader(
                    stringResource(R.string.section_features),
                    trailing = stringResource(
                        R.string.features_on_count,
                        ac.features.count { status.features[it] == true },
                        ac.features.size,
                    ),
                )
                SegmentedGroup {
                    ac.features.forEachIndexed { index, feature ->
                        ToggleRow(
                            checked = status.features[feature] == true,
                            onCheckedChange = { actions.onFeature(feature, it) },
                            enabled = settingsEnabled,
                            index = index,
                            count = ac.features.size,
                            icon = feature.icon,
                            title = stringResource(feature.label),
                            body = stringResource(feature.description),
                            badge = MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }
    }

    if (ac.schedulableModes.isNotEmpty()) {
        item(key = "schedules") {
            Column(Modifier.animateItem()) { ScheduleSection(ac, device.schedules, scheduleActions) }
        }
    }

    item(key = "offHint") {
        AnimatedVisibility(
            visible = !status.power && ac.settingsTurnOn && online,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier.animateItem(),
        ) {
            Text(
                stringResource(R.string.control_off_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            )
        }
    }
}

/** Mode-colored card: rotating cookie with the target temperature, readouts and power. */
@Composable
private fun HeroCard(
    ac: AirConditioner,
    status: AcStatus,
    target: Double?,
    online: Boolean,
    settingsEnabled: Boolean,
    actions: AcActions,
) {
    val colors = MaterialTheme.colorScheme
    // A neutral card; only the dial carries the color of the mode, so it reads well with any palette.
    val (dial, onDial) = when {
        !status.power -> colors.surfaceContainerLow to colors.onSurfaceVariant
        status.mode == AcMode.HEAT -> colors.tertiaryContainer to colors.onTertiaryContainer
        status.mode == AcMode.COOL -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val dialColor by animateColorAsState(dial, spec, label = "dial")
    val onDialColor by animateColorAsState(onDial, spec, label = "onDial")
    // The dial grows a little when the unit turns on, with an expressive bounce.
    val dialScale by animateFloatAsState(
        if (status.power) 1f else 0.94f,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "dialScale",
    )
    // Turns slowly while on; when turned off it settles on the nearest point of its 12 lobes.
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(status.power) {
        if (status.power) {
            while (true) rotation.animateTo(rotation.value + 360f, tween(30_000, easing = LinearEasing))
        } else {
            rotation.animateTo((rotation.value / 30f).roundToInt() * 30f, spring(stiffness = Spring.StiffnessLow))
        }
    }
    val range = ac.temperatureRange

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerHighest,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StepButton(
                    icon = Icons.Rounded.Remove,
                    description = stringResource(R.string.temperature_down),
                    enabled = settingsEnabled && target != null && range != null && target > range.min,
                    onClick = { if (target != null && range != null) actions.onTemperature(target - range.step) },
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(184.dp)
                        .graphicsLayer { scaleX = dialScale; scaleY = dialScale },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotation.value }
                            .clip(MaterialShapes.Cookie12Sided.toShape())
                            .background(dialColor),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AnimatedContent(
                            targetState = status.mode?.takeIf { status.power }?.icon ?: Icons.Rounded.PowerSettingsNew,
                            transitionSpec = {
                                (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut())
                            },
                            label = "dialIcon",
                        ) { icon -> Icon(icon, contentDescription = null, tint = onDialColor) }
                        AnimatedContent(
                            targetState = target,
                            transitionSpec = {
                                val up = (targetState ?: 0.0) > (initialState ?: 0.0)
                                (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                                    (slideOutVertically { if (up) -it else it } + fadeOut())
                            },
                            label = "temperature",
                        ) { value ->
                            Text(
                                if (value == null) stringResource(R.string.temperature_unknown)
                                else stringResource(R.string.temperature_value, formatTemperature(value, range)),
                                style = MaterialTheme.typography.displayLargeEmphasized,
                                color = onDialColor,
                            )
                        }
                        AnimatedText(
                            stringResource(if (status.power) R.string.target_temperature else R.string.power_off),
                            style = MaterialTheme.typography.labelLarge,
                            color = onDialColor,
                        )
                    }
                }
                StepButton(
                    icon = Icons.Rounded.Add,
                    description = stringResource(R.string.temperature_up),
                    enabled = settingsEnabled && target != null && range != null && target < range.max,
                    onClick = { if (target != null && range != null) actions.onTemperature(target + range.step) },
                )
            }

            Readouts(status, Modifier.padding(top = 16.dp))

            Spacer(Modifier.height(16.dp))
            val powerLabel = stringResource(R.string.power)
            ToggleButton(
                checked = status.power,
                onCheckedChange = actions.onPower,
                enabled = online && (if (status.power) ac.canPowerOff else ac.canPowerOn),
                buttonSize = ToggleButtonSize.Medium,
                // Always a pill; only a press squeezes it briefly.
                shapes = ToggleButtonDefaults.shapesFor(ToggleButtonSize.Medium)
                    .copy(shape = CircleShape, checkedShape = CircleShape),
                // The main action of the screen: primary in both states.
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = powerLabel },
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)),
                )
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MediumContainerHeight)))
                AnimatedText(
                    stringResource(if (status.power) R.string.turn_off else R.string.turn_on),
                    style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight),
                )
            }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        ),
        modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(IconButtonDefaults.mediumIconSize))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Readouts(status: AcStatus, modifier: Modifier = Modifier) {
    val items = buildList {
        status.indoorTemperature?.let { add(Icons.Rounded.Home to stringResource(R.string.indoor, formatNumber(it))) }
        status.outdoorTemperature?.let { add(Icons.Rounded.Park to stringResource(R.string.outdoor, formatNumber(it))) }
        status.indoorHumidity?.let { add(Icons.Rounded.WaterDrop to stringResource(R.string.humidity, formatNumber(it))) }
    }
    if (items.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items.forEach { (icon, text) ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    // Live updates change these values: count them up or down instead of swapping.
                    AnimatedText(text, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean,
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    body: String,
    badge: Pair<Color, Color>,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = itemColors(),
        leadingContent = {
            IconBadge(
                icon,
                containerColor = if (checked) badge.first else colors.surfaceContainerHighest,
                contentColor = if (checked) badge.second else colors.onSurfaceVariant,
            )
        },
        trailingContent = { CheckSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
        supportingContent = { Text(body) },
    ) {
        Text(title)
    }
}

/** Connected button group to pick an air conditioner; scrolls when there are more than three. */
@Composable
private fun AcSelector(
    acs: List<Appliance>,
    selectedMac: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fill = acs.size <= 3
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (fill) Modifier else Modifier.horizontalScroll(rememberScrollState())),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        acs.forEachIndexed { index, appliance ->
            val checked = appliance.macAddress == selectedMac
            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(appliance.macAddress) },
                modifier = Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .semantics { role = Role.RadioButton },
                shapes = connectedShapes(index, acs.size),
            ) {
                AnimatedVisibility(visible = checked) {
                    Icon(Icons.Rounded.Check, null, Modifier.padding(end = 6.dp).size(18.dp))
                }
                Text(appliance.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A connected button group (Material 3 Expressive) for single selection. */
@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    isChecked: (T) -> Boolean,
    onCheck: (T) -> Unit,
    enabled: Boolean,
    icon: (T) -> ImageVector?,
    label: @Composable (T) -> String,
    uncheckedContainer: Color = AppSurfaces.item,
    height: Dp = 64.dp,
    iconSize: Dp = ToggleButtonDefaults.IconSize,
    /** Text-only buttons (e.g. numbers) can use a larger label. */
    labelStyle: @Composable (T) -> TextStyle = { MaterialTheme.typography.labelMedium },
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val text = label(option)
            val checked = isChecked(option)
            // ToggleButton only animates its shape; fade the colors too (e.g. a mode changed by the remote).
            val colors = MaterialTheme.colorScheme
            val (container, content) = when {
                !enabled -> colors.onSurface.copy(alpha = 0.1f) to colors.onSurface.copy(alpha = 0.38f)
                checked -> colors.primary to colors.onPrimary
                else -> uncheckedContainer to colors.onSurfaceVariant
            }
            val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
            val containerColor by animateColorAsState(container, spec, label = "choiceContainer")
            val contentColor by animateColorAsState(content, spec, label = "choiceContent")
            ToggleButton(
                checked = checked,
                onCheckedChange = { onCheck(option) },
                enabled = enabled,
                shapes = connectedShapes(index, options.size),
                buttonSize = ToggleButtonSize.Medium,
                colors = ToggleButtonDefaults.colors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    disabledContainerColor = containerColor,
                    disabledContentColor = contentColor,
                    checkedContainerColor = containerColor,
                    checkedContentColor = contentColor,
                ),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .semantics { role = Role.RadioButton },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    icon(option)?.let {
                        Icon(it, contentDescription = null, modifier = Modifier.size(iconSize))
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(text, style = labelStyle(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun connectedShapes(index: Int, count: Int): ToggleButtonShapes {
    val shapes = when {
        count == 1 -> ButtonGroupDefaults.connectedMiddleButtonShapes(shape = ButtonDefaults.shape)
        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }
    // Keep the position's shape when checked (by default the checked button becomes a full pill),
    // so a group always reads as one bar: round ends, small inner corners.
    return shapes.copy(checkedShape = shapes.shape)
}

/** Rounded like a segmented list: large outer corners, small ones between cards. */
@Composable
internal fun cardShape(index: Int, count: Int): Shape {
    val large = 20.dp
    val small = 4.dp
    return RoundedCornerShape(
        topStart = if (index == 0) large else small,
        topEnd = if (index == 0) large else small,
        bottomStart = if (index == count - 1) large else small,
        bottomEnd = if (index == count - 1) large else small,
    )
}

/** A card with an icon, a title, the current value and a control below. */
@Composable
internal fun OptionCard(
    icon: ImageVector,
    title: String,
    value: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(shape = shape, color = AppSurfaces.item, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(
                    icon,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.size(16.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (value != null) {
                    AnimatedText(
                        value,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** Swing or one of the fixed louver positions of one axis, like the hOn app. */
@Composable
private fun AirflowCard(
    ac: AirConditioner,
    axis: AirflowAxis,
    airflow: Airflow?,
    enabled: Boolean,
    onSelect: (Int?) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val positions = ac.airflowPositions[axis].orEmpty().indices.map { it + 1 }
    val options: List<Int?> = buildList {
        if (ac.supportsSwing(axis)) add(null)
        addAll(positions)
    }
    val swingIcon = if (axis == AirflowAxis.VERTICAL) Icons.Rounded.SwapVert else Icons.Rounded.SwapHoriz
    OptionCard(
        icon = swingIcon,
        title = stringResource(if (axis == AirflowAxis.VERTICAL) R.string.airflow_vertical else R.string.airflow_horizontal),
        modifier = modifier,
        value = when {
            airflow == null -> null
            airflow.swing -> stringResource(R.string.airflow_swing)
            airflow.position != null -> stringResource(R.string.airflow_position, airflow.position)
            else -> null
        },
        shape = shape,
    ) {
        ChoiceGroup(
            options = options,
            isChecked = { option ->
                if (option == null) airflow?.swing == true else airflow?.position == option
            },
            onCheck = onSelect,
            enabled = enabled,
            icon = { position ->
                if (position == null) {
                    swingIcon
                } else {
                    val icons = if (axis == AirflowAxis.VERTICAL) AirflowIcons.vertical else AirflowIcons.horizontal
                    icons.getOrNull(position - 1)
                }
            },
            label = { if (it == null) stringResource(R.string.airflow_swing) else it.toString() },
            uncheckedContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
            height = 64.dp,
            iconSize = 24.dp,
        )
    }
}

// --- Labels and icons ----------------------------------------------------------------------------

val AcMode.icon: ImageVector
    get() = when (this) {
        AcMode.AUTO -> Icons.Rounded.AutoMode
        AcMode.COOL -> Icons.Rounded.AcUnit
        AcMode.DRY -> Icons.Rounded.WaterDrop
        AcMode.HEAT -> Icons.Rounded.WbSunny
        AcMode.FAN -> Icons.Rounded.Air
    }

val AcMode.label: Int
    get() = when (this) {
        AcMode.AUTO -> R.string.mode_auto
        AcMode.COOL -> R.string.mode_cool
        AcMode.DRY -> R.string.mode_dry
        AcMode.HEAT -> R.string.mode_heat
        AcMode.FAN -> R.string.mode_fan
    }

private val FanSpeed.icon: ImageVector
    get() = when (this) {
        FanSpeed.AUTO -> Icons.Rounded.AutoMode
        FanSpeed.LOW, FanSpeed.MEDIUM -> Icons.Rounded.Air
        FanSpeed.HIGH -> Icons.Rounded.Speed
    }

private val FanSpeed.label: Int
    get() = when (this) {
        FanSpeed.AUTO -> R.string.fan_auto
        FanSpeed.LOW -> R.string.fan_low
        FanSpeed.MEDIUM -> R.string.fan_medium
        FanSpeed.HIGH -> R.string.fan_high
    }

private val EcoPilot.icon: ImageVector
    get() = when (this) {
        EcoPilot.OFF -> Icons.Rounded.SensorsOff
        EcoPilot.AVOID -> Icons.Rounded.PersonOff
        EcoPilot.FOLLOW -> Icons.Rounded.Person
    }

private val EcoPilot.label: Int
    get() = when (this) {
        EcoPilot.OFF -> R.string.eco_pilot_off
        EcoPilot.AVOID -> R.string.eco_pilot_avoid
        EcoPilot.FOLLOW -> R.string.eco_pilot_follow
    }

private val EcoPilot.shortLabel: Int
    get() = when (this) {
        EcoPilot.OFF -> R.string.eco_pilot_off
        EcoPilot.AVOID -> R.string.eco_pilot_avoid_short
        EcoPilot.FOLLOW -> R.string.eco_pilot_follow_short
    }

private val AcFeature.icon: ImageVector
    get() = when (this) {
        AcFeature.TURBO -> Icons.Rounded.Speed
        AcFeature.QUIET -> Icons.AutoMirrored.Rounded.VolumeOff
        AcFeature.SLEEP -> Icons.Rounded.Bedtime
        AcFeature.ECO -> Icons.Rounded.Eco
        AcFeature.UV -> Icons.Rounded.Flare
        AcFeature.FROST_GUARD -> Icons.Rounded.Thermostat
        AcFeature.DISPLAY -> Icons.Rounded.LightMode
    }

private val AcFeature.label: Int
    get() = when (this) {
        AcFeature.TURBO -> R.string.feature_turbo
        AcFeature.QUIET -> R.string.feature_quiet
        AcFeature.SLEEP -> R.string.feature_sleep
        AcFeature.ECO -> R.string.feature_eco
        AcFeature.UV -> R.string.feature_uv
        AcFeature.FROST_GUARD -> R.string.feature_frost_guard
        AcFeature.DISPLAY -> R.string.feature_display
    }

private val AcFeature.description: Int
    get() = when (this) {
        AcFeature.TURBO -> R.string.feature_turbo_desc
        AcFeature.QUIET -> R.string.feature_quiet_desc
        AcFeature.SLEEP -> R.string.feature_sleep_desc
        AcFeature.ECO -> R.string.feature_eco_desc
        AcFeature.UV -> R.string.feature_uv_desc
        AcFeature.FROST_GUARD -> R.string.feature_frost_guard_desc
        AcFeature.DISPLAY -> R.string.feature_display_desc
    }

private fun formatTemperature(value: Double, range: RangeParameter?): String =
    if (range == null || range.isWholeNumbers) formatNumber(value) else DecimalFormat("0.0").format(value)

private fun formatNumber(value: Double): String = DecimalFormat("0.#").format(value)

@Composable
private fun RenameDialog(
    current: String,
    onRename: (name: String, onResult: (UiMessage?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val field = rememberTextFieldState(current, initialSelection = TextRange(0, current.length))
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UiMessage?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // A new edit clears the previous error.
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { error = null } }

    val name = field.text.toString().trim()
    fun submit() {
        if (busy || name.isEmpty()) return
        busy = true
        onRename(name) { result ->
            busy = false
            if (result == null) onDismiss() else error = result
        }
    }

    AppDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = Icons.Rounded.Edit,
        title = stringResource(R.string.rename_title),
        confirmLabel = stringResource(R.string.rename_save),
        onConfirm = ::submit,
        confirmEnabled = name.isNotEmpty() && name != current,
        busy = busy,
    ) {
        OutlinedTextField(
            state = field,
            label = { Text(stringResource(R.string.rename_label)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            enabled = !busy,
            isError = error != null,
            supportingText = error?.let { { Text(it.text()) } },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = { submit() },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
    }
}
