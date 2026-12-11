package com.vasik96.compose.haierac.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.data.OtaCampaign
import com.vasik96.compose.haierac.data.OtaStatus
import com.vasik96.compose.haierac.data.SelfClean
import com.vasik96.compose.haierac.ui.components.AppDialog
import com.vasik96.compose.haierac.ui.components.DialogText
import com.vasik96.compose.haierac.ui.components.IconBadge
import com.vasik96.compose.haierac.ui.components.ScreenScaffold
import com.vasik96.compose.haierac.ui.components.SectionHeader
import com.vasik96.compose.haierac.ui.components.SegmentedGroup
import com.vasik96.compose.haierac.ui.components.itemColors
import com.vasik96.compose.haierac.ui.components.text

class ApplianceSettingsActions(
    val onBack: () -> Unit,
    /** quiet: refresh in the background, keeping the current list on screen. */
    val onLoadFirmware: (quiet: Boolean) -> Unit,
    val onUpdateFirmware: (OtaCampaign) -> Unit,
    val onSelfClean: (SelfClean) -> Unit,
)

/** Settings of one appliance: information, maintenance, firmware and Wi-Fi. */
@Composable
fun ApplianceSettingsScreen(
    device: DeviceState,
    actions: ApplianceSettingsActions,
    snackbarHost: @Composable () -> Unit,
) {
    val appliance = device.appliance
    val ac = device.ac
    val status = remember(ac, device.state) { ac?.status(device.state) }
    var confirmClean by rememberSaveable { mutableStateOf<SelfClean?>(null) }
    var confirmUpdate by rememberSaveable { mutableStateOf<String?>(null) }
    var wifiHelp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(appliance.macAddress) {
        // Every time the screen opens: an update may have been released or installed since.
        actions.onLoadFirmware(device.firmware.value != null)
    }

    confirmClean?.let { kind ->
        AppDialog(
            onDismissRequest = { confirmClean = null },
            icon = Icons.Rounded.Warning,
            title = stringResource(R.string.self_clean_warning_title, stringResource(kind.label)),
            confirmLabel = stringResource(R.string.self_clean_start),
            onConfirm = {
                confirmClean = null
                actions.onSelfClean(kind)
            },
            destructive = true,
        ) {
            DialogText(stringResource(kind.confirmBody))
            DialogText(stringResource(R.string.self_clean_no_stop))
        }
    }
    device.firmware.value?.firstOrNull { it.jobId == confirmUpdate }?.let { campaign ->
        AppDialog(
            onDismissRequest = { confirmUpdate = null },
            icon = Icons.Rounded.SystemUpdate,
            title = stringResource(R.string.firmware_update_title),
            confirmLabel = stringResource(R.string.firmware_update),
            onConfirm = {
                confirmUpdate = null
                actions.onUpdateFirmware(campaign)
            },
        ) { DialogText(stringResource(R.string.firmware_update_body)) }
    }
    if (wifiHelp) {
        WifiDialog(onDismiss = { wifiHelp = false })
    }

    ScreenScaffold(
        title = stringResource(R.string.appliance_settings),
        subtitle = appliance.displayName,
        navigationIcon = {
            IconButton(onClick = actions.onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
        snackbarHost = snackbarHost,
    ) {
        // --- Maintenance
        val cleans = ac?.selfCleanPrograms.orEmpty()
        if (cleans.isNotEmpty()) {
            item(key = "maintenance") {
                SectionHeader(stringResource(R.string.section_maintenance))
                SegmentedGroup {
                    cleans.forEachIndexed { index, kind ->
                        val running = status?.selfCleaning == kind
                        InfoRow(
                            icon = Icons.Rounded.CleaningServices,
                            title = stringResource(kind.label),
                            body = stringResource(if (running) R.string.self_clean_running else kind.description),
                            index = index,
                            count = cleans.size,
                            active = running,
                            enabled = device.connected && status?.selfCleaning == null,
                            onClick = { confirmClean = kind },
                        )
                    }
                }
            }
        }

        // --- Firmware
        item(key = "firmware") {
            SectionHeader(stringResource(R.string.section_firmware))
            FirmwareGroup(
                installed = appliance.fwVersion,
                firmware = device.firmware,
                onRefresh = { actions.onLoadFirmware(false) },
                onUpdate = { confirmUpdate = it.jobId },
            )
        }

        // --- Wi-Fi
        item(key = "wifi") {
            SectionHeader(stringResource(R.string.section_wifi))
            SegmentedGroup {
                InfoRow(
                    icon = if (device.connected) Icons.Rounded.Cloud else Icons.Rounded.CloudOff,
                    title = stringResource(if (device.connected) R.string.wifi_connected else R.string.status_offline),
                    body = stringResource(if (device.connected) R.string.wifi_connected_body else R.string.device_offline),
                    index = 0,
                    count = 2,
                    active = device.connected,
                )
                InfoRow(
                    icon = Icons.Rounded.Wifi,
                    title = stringResource(R.string.wifi_change),
                    body = stringResource(R.string.wifi_change_body),
                    index = 1,
                    count = 2,
                    onClick = { wifiHelp = true },
                )
            }
        }

        // --- Information
        item(key = "info") {
            SectionHeader(stringResource(R.string.section_info))
            val rows = listOfNotNull(
                appliance.modelName?.let { Triple(Icons.Rounded.Thermostat, R.string.info_model, it) },
                appliance.code?.let { Triple(Icons.Rounded.Info, R.string.info_code, it) },
                appliance.serialNumber?.let { Triple(Icons.Rounded.Fingerprint, R.string.info_serial, it) },
                Triple(Icons.Rounded.Router, R.string.info_mac, appliance.macAddress),
                appliance.fwVersion?.let { Triple(Icons.Rounded.Memory, R.string.info_firmware, it) },
            )
            SegmentedGroup {
                rows.forEachIndexed { index, (icon, label, value) ->
                    InfoRow(icon = icon, title = value, body = stringResource(label), index = index, count = rows.size, overline = true)
                }
            }
        }
    }
}

@Composable
private fun FirmwareGroup(
    installed: String?,
    firmware: Loadable<List<OtaCampaign>>,
    onRefresh: () -> Unit,
    onUpdate: (OtaCampaign) -> Unit,
) {
    val campaigns = firmware.value
    val pending = campaigns?.firstOrNull { it.status == OtaStatus.AVAILABLE || it.status == OtaStatus.IN_PROGRESS }
    val failed = campaigns?.firstOrNull { it.status == OtaStatus.FAILED }
    val refresh: @Composable () -> Unit = {
        AnimatedContent(targetState = firmware.loading, label = "firmwareLoading") { loading ->
            if (loading) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
            } else {
                IconButton(onClick = onRefresh, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.firmware_check))
                }
            }
        }
    }
    SegmentedGroup {
        when {
            campaigns == null && firmware.error != null -> InfoRow(
                icon = Icons.Rounded.ErrorOutline,
                title = stringResource(R.string.firmware_check_failed),
                body = firmware.error.text(),
                index = 0,
                count = 1,
                trailing = refresh,
            )
            campaigns == null -> InfoRow(
                icon = Icons.Rounded.SystemUpdate,
                title = stringResource(R.string.firmware_checking),
                body = installed?.let { stringResource(R.string.firmware_installed, it) } ?: "",
                index = 0,
                count = 1,
                trailing = refresh,
            )
            pending?.status == OtaStatus.IN_PROGRESS -> InfoRow(
                icon = Icons.Rounded.SystemUpdate,
                title = stringResource(R.string.firmware_in_progress),
                body = stringResource(R.string.firmware_in_progress_body),
                index = 0,
                count = 1,
                active = true,
                trailing = refresh,
            )
            pending != null -> InfoRow(
                icon = Icons.Rounded.SystemUpdate,
                title = stringResource(R.string.firmware_available),
                body = pending.version?.let { stringResource(R.string.firmware_available_version, it) }
                    ?: stringResource(R.string.firmware_available_body),
                index = 0,
                count = 1,
                active = true,
                onClick = { onUpdate(pending) },
            )
            failed != null -> InfoRow(
                icon = Icons.Rounded.ErrorOutline,
                title = stringResource(R.string.firmware_failed),
                body = failed.state.orEmpty(),
                index = 0,
                count = 1,
                trailing = refresh,
            )
            else -> InfoRow(
                icon = Icons.Rounded.CheckCircle,
                title = stringResource(R.string.firmware_up_to_date),
                body = installed?.let { stringResource(R.string.firmware_installed, it) }
                    ?: stringResource(R.string.firmware_up_to_date_body),
                index = 0,
                count = 1,
                trailing = refresh,
            )
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    title: String,
    body: String,
    index: Int,
    count: Int,
    active: Boolean = false,
    enabled: Boolean = true,
    overline: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val leading: @Composable () -> Unit = {
        IconBadge(
            icon,
            containerColor = if (active) colors.primaryContainer else colors.surfaceContainerHighest,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        )
    }
    val supporting: (@Composable () -> Unit)? = body.takeIf { it.isNotEmpty() && !overline }?.let { { Text(it) } }
    val overlineContent: (@Composable () -> Unit)? = if (overline) ({ Text(body) }) else null
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            enabled = enabled,
            shapes = shapes,
            colors = itemColors(),
            leadingContent = leading,
            trailingContent = trailing,
            overlineContent = overlineContent,
            supportingContent = supporting,
        ) { Text(title) }
    } else {
        SegmentedListItem(
            shapes = shapes,
            colors = itemColors(),
            leadingContent = leading,
            trailingContent = trailing,
            overlineContent = overlineContent,
            supportingContent = supporting,
        ) { Text(title) }
    }
}

@Composable
private fun WifiDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AppDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Rounded.Wifi,
        title = stringResource(R.string.wifi_change),
        confirmLabel = stringResource(R.string.wifi_open_hon),
        onConfirm = {
            onDismiss()
            openHonApp(context)
        },
    ) {
        DialogText(stringResource(R.string.wifi_change_explain))
    }
}

private const val HON_PACKAGE = "com.haiereurope.hon"

/** Opens the official hOn app, or its Play Store page when it isn't installed. */
internal fun openHonApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(HON_PACKAGE)
    val intent = launch ?: Intent(Intent.ACTION_VIEW, "market://details?id=$HON_PACKAGE".toUri())
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$HON_PACKAGE".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private val SelfClean.label: Int
    get() = when (this) {
        SelfClean.STANDARD -> R.string.self_clean
        SelfClean.STERI_56 -> R.string.self_clean_56
    }

private val SelfClean.description: Int
    get() = when (this) {
        SelfClean.STANDARD -> R.string.self_clean_desc
        SelfClean.STERI_56 -> R.string.self_clean_56_desc
    }

private val SelfClean.confirmBody: Int
    get() = when (this) {
        SelfClean.STANDARD -> R.string.self_clean_confirm
        SelfClean.STERI_56 -> R.string.self_clean_56_confirm
    }
