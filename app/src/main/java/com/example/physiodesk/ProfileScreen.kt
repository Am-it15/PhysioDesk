@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Profile and settings: practice details, visit defaults, UPI ID, security, sign out, delete account.

@Composable
fun ProfileScreen(onEditProfile: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val profile by Repo.profile.collectAsState()
    val session by Supa.session.collectAsState()
    var appLock by remember { mutableStateOf(Prefs.appLock) }
    var hideContent by remember { mutableStateOf(Prefs.hideContent) }
    var autoCheckIn by remember { mutableStateOf(Prefs.autoCheckIn) }
    var askSignOut by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val p = profile
    val notAdded = stringResource(R.string.value_not_added)

    val setAuto: (Boolean) -> Unit = { on ->
        autoCheckIn = on
        Prefs.autoCheckIn = on
    }
    val setLock: (Boolean) -> Unit = { on ->
        val can = BiometricManager.from(context).canAuthenticate(MainActivity.AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
        if (on && !can) {
            Snack.show(context.getString(R.string.lock_unavailable))
        } else {
            appLock = on
            Prefs.appLock = on
        }
    }
    val setHide: (Boolean) -> Unit = { on ->
        hideContent = on
        Prefs.hideContent = on
        context.findActivity()?.applySecureFlag(on)
    }

    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.readable().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 132.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(name = p?.fullName.orEmpty(), bitmap = null, size = 64.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                p?.fullName?.ifBlank { null } ?: stringResource(R.string.profile_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(Fmt.phone(session?.phone), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            val creds = listOfNotNull(p?.qualification, p?.registrationNumber).filter { it.isNotBlank() }.joinToString(" · ")
            if (creds.isNotEmpty()) {
                Text(creds, style = MaterialTheme.typography.bodySmall, color = scheme.outline)
            }
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = stringResource(R.string.action_edit_profile),
                onClick = onEditProfile,
                icon = AppIcons.Edit,
                compact = true,
                fillWidth = false,
            )

            SettingsGroup(stringResource(R.string.section_practice)) {
                SettingRow(
                    title = stringResource(R.string.row_practice_details),
                    subtitle = listOfNotNull(p?.practiceName, p?.registrationNumber).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { notAdded },
                    icon = AppIcons.Settings,
                    onClick = onEditProfile,
                )
                HorizontalDivider(color = scheme.outlineVariant)
                val defaultFee = p?.defaultFee
                val defaultDuration = p?.defaultDurationMin
                SettingRow(
                    title = stringResource(R.string.row_visit_defaults),
                    subtitle = if (defaultFee != null || defaultDuration != null) {
                        stringResource(R.string.row_visit_defaults_sub, Fmt.rupees(defaultFee ?: 0), defaultDuration ?: 45)
                    } else {
                        notAdded
                    },
                    icon = AppIcons.Clock,
                    onClick = onEditProfile,
                )
                HorizontalDivider(color = scheme.outlineVariant)
                SettingRow(
                    title = stringResource(R.string.row_auto_check_in),
                    subtitle = stringResource(R.string.row_auto_check_in_sub),
                    icon = AppIcons.Pin,
                    onClick = { setAuto(!autoCheckIn) },
                    trailing = { DesignSwitch(checked = autoCheckIn, onCheckedChange = setAuto) },
                )
            }

            SettingsGroup(stringResource(R.string.section_payments_security)) {
                SettingRow(
                    title = stringResource(R.string.label_upi_id),
                    subtitle = p?.upiId ?: notAdded,
                    icon = AppIcons.Wallet,
                    onClick = onEditProfile,
                )
                HorizontalDivider(color = scheme.outlineVariant)
                SettingRow(
                    title = stringResource(R.string.row_app_lock),
                    subtitle = stringResource(R.string.row_app_lock_sub),
                    icon = AppIcons.Shield,
                    onClick = { setLock(!appLock) },
                    trailing = { DesignSwitch(checked = appLock, onCheckedChange = setLock) },
                )
                HorizontalDivider(color = scheme.outlineVariant)
                SettingRow(
                    title = stringResource(R.string.row_hide_content),
                    subtitle = stringResource(R.string.row_hide_content_sub),
                    icon = AppIcons.Lock,
                    onClick = { setHide(!hideContent) },
                    trailing = { DesignSwitch(checked = hideContent, onCheckedChange = setHide) },
                )
            }

            SettingsGroup(stringResource(R.string.section_appearance)) {
                val mode = ThemeSettings.mode
                SettingRow(
                    title = stringResource(R.string.row_theme),
                    subtitle = stringResource(
                        when (mode) {
                            ThemeMode.System -> R.string.row_theme_sub_system
                            ThemeMode.Light -> R.string.row_theme_sub_light
                            ThemeMode.Dark -> R.string.row_theme_sub_dark
                        },
                    ),
                    icon = AppIcons.Moon,
                )
                ChipGrid(
                    options = ThemeMode.entries.map { it to stringResource(it.label) },
                    selected = mode,
                    onSelect = { picked ->
                        ThemeSettings.mode = picked
                        Prefs.themeMode = picked
                    },
                    columns = 3,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            SecondaryButton(text = stringResource(R.string.action_sign_out), onClick = { askSignOut = true })
            TextButton(
                onClick = { askDelete = true },
                enabled = !deleting,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) {
                Text(stringResource(R.string.action_delete_account), color = scheme.error, style = MaterialTheme.typography.labelLarge)
            }
            Text(
                stringResource(R.string.app_name) + " · " + stringResource(R.string.app_version, appVersion(context)),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.outline,
            )
        }
    }

    if (askSignOut) {
        ConfirmDialog(
            title = stringResource(R.string.signout_title),
            body = stringResource(R.string.signout_body),
            confirmText = stringResource(R.string.action_sign_out),
            dismissText = stringResource(R.string.action_stay_signed_in),
            onConfirm = {
                askSignOut = false
                Repo.scope.launch { Repo.signOut() }
            },
            onDismiss = { askSignOut = false },
        )
    }
    if (askDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delacc_title),
            body = stringResource(R.string.delacc_body),
            confirmText = stringResource(R.string.action_delete_account),
            dismissText = stringResource(R.string.action_keep_account),
            onConfirm = {
                askDelete = false
                deleting = true
                scope.launch {
                    try {
                        Repo.deleteAccount()
                        Snack.show(context.getString(R.string.delacc_done))
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        Snack.show(context.getString(t.failure().messageRes()))
                    } finally {
                        deleting = false
                    }
                }
            },
            onDismiss = { askDelete = false },
            destructive = true,
        )
    }
}

/** Grey uppercase label with a white card of settings rows under it. */
@Composable
private fun SettingsGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        SectionLabel(label, Modifier.padding(start = 2.dp))
        Spacer(Modifier.height(6.dp))
        AppCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp), content = content)
    }
}

/** Switch styled like the design: blue track when on, light grey when off, white thumb. */
@Composable
private fun DesignSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = scheme.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = if (dark) Color(0xFF3A3A40) else Color(0xFFD6D7DF),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

private fun appVersion(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"