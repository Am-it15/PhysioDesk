@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Profile and settings: practice details, visit defaults, UPI ID, security, sign out, delete account.

@Composable
fun ProfileScreen(onEditProfile: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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

    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.readable().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(name = p?.fullName.orEmpty(), bitmap = null, size = 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(p?.fullName?.ifBlank { null } ?: stringResource(R.string.profile_title), style = MaterialTheme.typography.titleLarge)
                    Text(Fmt.phone(session?.phone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val creds = listOfNotNull(p?.qualification, p?.registrationNumber).joinToString(" · ")
                    if (creds.isNotEmpty()) {
                        Text(creds, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onEditProfile, shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(stringResource(R.string.action_edit_profile))
            }

            SectionHeading(stringResource(R.string.section_practice), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            SettingRow(
                title = stringResource(R.string.row_practice_details),
                subtitle = listOfNotNull(p?.practiceName, p?.registrationNumber).joinToString(" · ").ifEmpty { notAdded },
                onClick = onEditProfile,
            )

            SectionHeading(stringResource(R.string.section_visits), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            val defaultFee = p?.defaultFee
            val defaultDuration = p?.defaultDurationMin
            SettingRow(
                title = stringResource(R.string.row_visit_defaults),
                subtitle = if (defaultFee != null || defaultDuration != null) {
                    stringResource(R.string.row_visit_defaults_sub, Fmt.rupees(defaultFee ?: 0), defaultDuration ?: 45)
                } else {
                    notAdded
                },
                onClick = onEditProfile,
            )
            SettingRow(
                title = stringResource(R.string.row_auto_check_in),
                subtitle = stringResource(R.string.row_auto_check_in_sub),
                onClick = {
                    autoCheckIn = !autoCheckIn
                    Prefs.autoCheckIn = autoCheckIn
                },
                trailing = {
                    Switch(checked = autoCheckIn, onCheckedChange = {
                        autoCheckIn = it
                        Prefs.autoCheckIn = it
                    })
                },
            )

            SectionHeading(stringResource(R.string.section_payments), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            SettingRow(
                title = stringResource(R.string.label_upi_id),
                subtitle = p?.upiId ?: notAdded,
                onClick = onEditProfile,
            )

            SectionHeading(stringResource(R.string.section_security), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            val setLock: (Boolean) -> Unit = { on ->
                val can = BiometricManager.from(context).canAuthenticate(MainActivity.AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
                if (on && !can) {
                    Snack.show(context.getString(R.string.lock_unavailable))
                } else {
                    appLock = on
                    Prefs.appLock = on
                }
            }
            SettingRow(
                title = stringResource(R.string.row_app_lock),
                subtitle = stringResource(R.string.row_app_lock_sub),
                onClick = { setLock(!appLock) },
                trailing = { Switch(checked = appLock, onCheckedChange = setLock) },
            )
            val setHide: (Boolean) -> Unit = { on ->
                hideContent = on
                Prefs.hideContent = on
                context.findActivity()?.applySecureFlag(on)
            }
            SettingRow(
                title = stringResource(R.string.row_hide_content),
                subtitle = stringResource(R.string.row_hide_content_sub),
                onClick = { setHide(!hideContent) },
                trailing = { Switch(checked = hideContent, onCheckedChange = setHide) },
            )

            Spacer(Modifier.height(16.dp))
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(text = stringResource(R.string.action_sign_out), onClick = { askSignOut = true })
                TextButton(onClick = { askDelete = true }, enabled = !deleting, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_delete_account), color = MaterialTheme.colorScheme.error)
                }
                Text(
                    stringResource(R.string.app_version, appVersion(context)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            Spacer(Modifier.height(24.dp))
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

private fun appVersion(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
