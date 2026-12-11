package com.vasik96.compose.haierac.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.data.Appliance
import com.vasik96.compose.haierac.ui.components.AppDialog
import com.vasik96.compose.haierac.ui.components.DialogText
import com.vasik96.compose.haierac.ui.components.EmptyState
import com.vasik96.compose.haierac.ui.components.IconBadge
import com.vasik96.compose.haierac.ui.components.LoadingState
import com.vasik96.compose.haierac.ui.components.ScreenScaffold
import com.vasik96.compose.haierac.ui.components.SectionHeader
import com.vasik96.compose.haierac.ui.components.SegmentedGroup
import com.vasik96.compose.haierac.ui.components.itemColors
import com.vasik96.compose.haierac.ui.components.text

@Composable
fun DevicesScreen(
    state: AppState,
    onRefresh: () -> Unit,
    onOpen: (Appliance) -> Unit,
    snackbarHost: @Composable () -> Unit,
) {
    val acs = state.appliances.filter { it.isAirConditioner }
    val others = state.appliances.filterNot { it.isAirConditioner }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var adding by rememberSaveable { mutableStateOf(false) }
    // After the appliance has been added in the hOn app, show it as soon as the user comes back.
    var awaitingHon by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(awaitingHon) {
        if (awaitingHon) {
            awaitingHon = false
            onRefresh()
        }
        onPauseOrDispose {}
    }

    if (adding) {
        AppDialog(
            onDismissRequest = { adding = false },
            icon = Icons.Rounded.Add,
            title = stringResource(R.string.add_device),
            confirmLabel = stringResource(R.string.wifi_open_hon),
            onConfirm = {
                adding = false
                awaitingHon = true
                openHonApp(context)
            },
        ) {
            DialogText(stringResource(R.string.add_device_explain))
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.nav_devices),
        subtitle = state.email.takeIf { it.isNotBlank() },
        snackbarHost = snackbarHost,
        listState = listState,
        floatingActionButton = {
            val expanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                expanded = expanded,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_device)) },
            )
        },
        refreshing = state.appliancesLoading && state.appliances.isNotEmpty(),
        onRefresh = onRefresh,
        actions = {
            IconButton(onClick = onRefresh, enabled = !state.appliancesLoading, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        },
    ) {
        when {
            state.appliances.isEmpty() && state.appliancesLoading -> item(key = "loading") { LoadingState() }
            state.appliances.isEmpty() && state.appliancesError != null -> item(key = "error") {
                EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = stringResource(R.string.error_title),
                    body = state.appliancesError.text(),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    action = {
                        Button(onClick = onRefresh, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.retry)) }
                    },
                )
            }
            state.appliances.isEmpty() -> item(key = "empty") {
                EmptyState(
                    icon = Icons.Rounded.DevicesOther,
                    title = stringResource(R.string.devices_empty_title),
                    body = stringResource(R.string.devices_empty_body),
                )
            }
            else -> {
                if (acs.isNotEmpty()) {
                    item(key = "acs") {
                        SectionHeader(
                            stringResource(R.string.devices_section_ac),
                            trailing = pluralStringResource(R.plurals.devices_count, acs.size, acs.size),
                        )
                        SegmentedGroup {
                            acs.forEachIndexed { index, appliance ->
                                val selected = appliance.macAddress == state.selectedMac
                                SegmentedListItem(
                                    selected = selected,
                                    onClick = { onOpen(appliance) },
                                    shapes = ListItemDefaults.segmentedShapes(index = index, count = acs.size),
                                    colors = ListItemDefaults.segmentedColors(
                                        containerColor = com.vasik96.compose.haierac.ui.theme.AppSurfaces.item,
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    ),
                                    leadingContent = { IconBadge(Icons.Rounded.AcUnit) },
                                    trailingContent = {
                                        Icon(
                                            if (selected) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = if (selected) stringResource(R.string.devices_selected) else null,
                                        )
                                    },
                                    supportingContent = { Text(appliance.subtitle()) },
                                ) { Text(appliance.displayName) }
                            }
                        }
                    }
                }
                if (others.isNotEmpty()) {
                    item(key = "others") {
                        SectionHeader(stringResource(R.string.devices_section_other))
                        SegmentedGroup {
                            others.forEachIndexed { index, appliance ->
                                SegmentedListItem(
                                    onClick = {},
                                    enabled = false,
                                    shapes = ListItemDefaults.segmentedShapes(index = index, count = others.size),
                                    colors = itemColors(),
                                    leadingContent = {
                                        IconBadge(
                                            Icons.Rounded.DevicesOther,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    supportingContent = { Text(stringResource(R.string.devices_not_supported)) },
                                ) { Text(appliance.displayName) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Appliance.subtitle(): String =
    listOfNotNull(brand?.replaceFirstChar { it.uppercase() }, modelName).joinToString(" · ")
