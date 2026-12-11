package com.vasik96.compose.haierac.ui

import android.app.LocaleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.app
import com.vasik96.compose.haierac.data.ThemeMode
import com.vasik96.compose.haierac.ui.components.AnimatedText
import com.vasik96.compose.haierac.ui.components.AppDialog
import com.vasik96.compose.haierac.ui.components.CheckSwitch
import com.vasik96.compose.haierac.ui.components.DialogText
import com.vasik96.compose.haierac.ui.components.IconBadge
import com.vasik96.compose.haierac.ui.components.ScreenScaffold
import com.vasik96.compose.haierac.ui.components.SectionHeader
import com.vasik96.compose.haierac.ui.components.SegmentedGroup
import com.vasik96.compose.haierac.ui.components.itemColors
import com.vasik96.compose.haierac.ui.theme.AppSurfaces
import kotlinx.coroutines.launch

private val ThemeMode.label
    get() = when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
    }

private val ThemeMode.icon
    get() = when (this) {
        ThemeMode.System -> Icons.Rounded.BrightnessAuto
        ThemeMode.Light -> Icons.Rounded.LightMode
        ThemeMode.Dark -> Icons.Rounded.DarkMode
    }

@Composable
fun SettingsScreen(
    email: String,
    onSignOut: () -> Unit,
    snackbarHost: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val repo = context.app.settings
    val settings by repo.state.collectAsStateWithLifecycle()
    val s = settings ?: return
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    val versionName = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    // The activity is recreated when the app language changes, so reading it here is enough.
    val configuration = LocalConfiguration.current
    val language = remember(configuration) {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        locales?.takeUnless { it.isEmpty }?.get(0)?.let { l ->
            l.getDisplayLanguage(l).replaceFirstChar { it.titlecase(l) }
        }
    }

    ScreenScaffold(title = stringResource(R.string.nav_settings), snackbarHost = snackbarHost) {
        item(key = "appearance") {
            SectionHeader(stringResource(R.string.settings_appearance))
            SegmentedGroup {
                SegmentedListItem(
                    onClick = { showThemeDialog = true },
                    shapes = ListItemDefaults.segmentedShapes(0, 2),
                    colors = itemColors(),
                    leadingContent = { Crossfade(s.themeMode.icon, label = "themeIcon") { IconBadge(it) } },
                    supportingContent = { AnimatedText(stringResource(s.themeMode.label)) },
                ) { Text(stringResource(R.string.settings_theme)) }

                SegmentedListItem(
                    onClick = { scope.launch { repo.setDynamicColor(!s.dynamicColor) } },
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(s.dynamicColor)
                    },
                    shapes = ListItemDefaults.segmentedShapes(1, 2),
                    colors = itemColors(),
                    leadingContent = {
                        IconBadge(
                            Icons.Rounded.ColorLens,
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.settings_dynamic_body)) },
                    trailingContent = { CheckSwitch(checked = s.dynamicColor, onCheckedChange = null) },
                ) { Text(stringResource(R.string.settings_dynamic)) }
            }
        }

        item(key = "general") {
            SectionHeader(stringResource(R.string.settings_general))
            SegmentedGroup {
                SegmentedListItem(
                    onClick = {
                        val pkg = Uri.fromParts("package", context.packageName, null)
                        // Android's per-app language screen; the app is recreated in the new language.
                        try {
                            context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, pkg))
                        } catch (_: ActivityNotFoundException) {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
                        }
                    },
                    shapes = ListItemDefaults.segmentedShapes(0, 2),
                    colors = itemColors(),
                    leadingContent = {
                        IconBadge(
                            Icons.Rounded.Translate,
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        )
                    },
                    supportingContent = { Text(language ?: stringResource(R.string.settings_language_system)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                ) { Text(stringResource(R.string.settings_language)) }

                SegmentedListItem(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(1, 2),
                    colors = itemColors(),
                    leadingContent = {
                        IconBadge(
                            Icons.Rounded.Info,
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.settings_version, versionName)) },
                ) { Text(stringResource(R.string.settings_about)) }
            }
        }

        item(key = "account") {
            SectionHeader(stringResource(R.string.settings_account))
            SegmentedGroup {
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(0, 2),
                    colors = itemColors(),
                    leadingContent = { IconBadge(Icons.Rounded.AccountCircle) },
                    supportingContent = { Text(email) },
                ) { Text(stringResource(R.string.settings_signed_in)) }

                SegmentedListItem(
                    onClick = { showSignOutDialog = true },
                    shapes = ListItemDefaults.segmentedShapes(1, 2),
                    colors = itemColors(),
                    leadingContent = {
                        IconBadge(
                            Icons.AutoMirrored.Rounded.Logout,
                            containerColor = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.settings_sign_out_body)) },
                ) { Text(stringResource(R.string.sign_out)) }
            }
        }
    }

    if (showThemeDialog) {
        AppDialog(
            onDismissRequest = { showThemeDialog = false },
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.settings_theme),
            confirmLabel = null,
            onConfirm = {},
        ) {
            SegmentedGroup {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    val selected = mode == s.themeMode
                    SegmentedListItem(
                        selected = selected,
                        onClick = {
                            scope.launch { repo.setThemeMode(mode) }
                            showThemeDialog = false
                        },
                        shapes = ListItemDefaults.segmentedShapes(index, ThemeMode.entries.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = AppSurfaces.itemOnDialog,
                            selectedContainerColor = colors.secondaryContainer,
                            selectedContentColor = colors.onSecondaryContainer,
                            selectedLeadingContentColor = colors.onSecondaryContainer,
                        ),
                        leadingContent = { RadioButton(selected = selected, onClick = null) },
                        trailingContent = { Icon(mode.icon, contentDescription = null) },
                    ) { Text(stringResource(mode.label)) }
                }
            }
        }
    }

    if (showSignOutDialog) {
        AppDialog(
            onDismissRequest = { showSignOutDialog = false },
            icon = Icons.AutoMirrored.Rounded.Logout,
            title = stringResource(R.string.sign_out_title),
            confirmLabel = stringResource(R.string.sign_out),
            onConfirm = {
                showSignOutDialog = false
                onSignOut()
            },
            destructive = true,
        ) {
            DialogText(stringResource(R.string.sign_out_body))
        }
    }
}
