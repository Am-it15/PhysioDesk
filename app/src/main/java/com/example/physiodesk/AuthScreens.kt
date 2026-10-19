@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

// Launch, onboarding, sign in with mobile number + OTP, and profile setup.

@Composable
fun LaunchScreen(onDestination: (String) -> Unit) {
    LaunchedEffect(Unit) {
        val destination = if (Supa.session.value == null) {
            if (Prefs.onboarded) Routes.AUTH else Routes.ONBOARDING
        } else {
            Repo.loadCache()
            val profile = Repo.profile.value ?: runCatching { Repo.fetchProfile() }.getOrNull()
            Repo.syncInBackground()
            when {
                Supa.session.value == null -> Routes.AUTH
                profile != null && profile.fullName.isBlank() -> Routes.SETUP
                else -> Routes.MAIN
            }
        }
        onDestination(destination)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator()
        }
    }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pages = listOf(
        Triple(Icons.Filled.DateRange, R.string.onb_1_title, R.string.onb_1_body),
        Triple(Icons.Filled.LocationOn, R.string.onb_2_title, R.string.onb_2_body),
        Triple(Icons.Filled.CheckCircle, R.string.onb_3_title, R.string.onb_3_body),
    )
    var page by rememberSaveable { mutableStateOf(0) }
    val finish = {
        Prefs.onboarded = true
        onDone()
    }
    val (icon, title, body) = pages[page]
    val pageLabel = stringResource(R.string.a11y_onb_page, page + 1, pages.size)

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.readable().fillMaxHeight().padding(24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (page < pages.lastIndex) TextButton(onClick = finish) { Text(stringResource(R.string.onb_skip)) }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(32.dp))
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.semantics { contentDescription = pageLabel },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pages.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(width = if (i == page) 24.dp else 8.dp, height = 8.dp)
                            .clip(CircleShape)
                            .background(if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            PrimaryButton(
                text = stringResource(if (page == pages.lastIndex) R.string.onb_get_started else R.string.action_next),
                onClick = { if (page == pages.lastIndex) finish() else page += 1 },
            )
        }
    }
}

/** Turns a sign-in failure into the message to show. */
fun authErrorMessage(context: Context, t: Throwable, verifying: Boolean): String = when {
    t is IOException -> context.getString(R.string.error_sign_in_offline)
    t is ApiException && t.code == 429 -> context.resources.getQuantityString(R.plurals.error_otp_limit, 1, 1)
    verifying && t is ApiException && t.code in 400..403 -> context.getString(R.string.error_otp_mismatch)
    else -> context.getString(R.string.error_server)
}

@Composable
fun MobileNumberScreen(onOtpSent: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mobile by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
        if (loading) return
        val e = Valid.mobileError(mobile)
        if (e != null) {
            error = context.getString(e)
            return
        }
        loading = true
        error = null
        scope.launch {
            try {
                Supa.sendOtp("+91$mobile")
                onOtpSent(mobile)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = authErrorMessage(context, t, verifying = false)
            } finally {
                loading = false
            }
        }
    }

    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            ScreenTitle(
                eyebrow = stringResource(R.string.app_name),
                title = stringResource(R.string.auth_mobile_title),
                subtitle = stringResource(R.string.auth_mobile_body),
            )
            Spacer(Modifier.height(8.dp))
            FormField(
                value = mobile,
                onValueChange = {
                    mobile = Valid.digits(it, 10)
                    error = null
                },
                label = stringResource(R.string.label_mobile),
                placeholder = stringResource(R.string.placeholder_mobile),
                prefix = stringResource(R.string.prefix_india) + " ",
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
                error = error,
                onDone = { submit() },
            )
            PrimaryButton(
                text = stringResource(R.string.auth_send_otp),
                onClick = { submit() },
                loading = loading,
                loadingText = stringResource(R.string.auth_sending_otp),
            )
            Text(
                stringResource(R.string.auth_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.auth_legal),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun OtpScreen(mobile: String, onVerified: (needsSetup: Boolean) -> Unit, onEditNumber: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableStateOf(30) }
    val shownPhone = Fmt.phone("91$mobile")

    LaunchedEffect(secondsLeft) {
        if (secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
        }
    }

    fun verify() {
        if (code.length != 6 || loading) return
        loading = true
        error = null
        scope.launch {
            try {
                Supa.verifyOtp("+91$mobile", code)
                Repo.loadCache()
                val profile = runCatching { Repo.fetchProfile() }.getOrNull()
                Repo.syncInBackground()
                onVerified(profile == null || profile.fullName.isBlank())
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = authErrorMessage(context, t, verifying = true)
                code = ""
            } finally {
                loading = false
            }
        }
    }

    fun resend() {
        scope.launch {
            try {
                Supa.sendOtp("+91$mobile")
                secondsLeft = 30
                error = null
                Snack.show(context.getString(R.string.auth_otp_resent, shownPhone))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = authErrorMessage(context, t, verifying = false)
            }
        }
    }

    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            ScreenTitle(
                title = stringResource(R.string.auth_otp_title),
                subtitle = stringResource(R.string.auth_otp_sent_to, shownPhone),
            )
            TextButton(onClick = onEditNumber, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.auth_edit_number))
            }
            FormField(
                value = code,
                onValueChange = {
                    code = Valid.digits(it, 6)
                    error = null
                    if (code.length == 6) verify()
                },
                label = stringResource(R.string.a11y_otp_field),
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                error = error,
                enabled = !loading,
                onDone = { verify() },
            )
            PrimaryButton(
                text = stringResource(R.string.auth_verify),
                onClick = { verify() },
                enabled = code.length == 6,
                loading = loading,
                loadingText = stringResource(R.string.auth_verifying),
            )
            if (secondsLeft > 0) {
                Text(
                    stringResource(R.string.auth_resend_in, Fmt.countdown(secondsLeft)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TextButton(onClick = { resend() }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.auth_resend))
                }
            }
        }
    }
}

/** First-time profile setup ([isSetup] = true) and Edit Profile. */
@Composable
fun ProfileFormScreen(isSetup: Boolean, onDone: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing by Repo.profile.collectAsState()

    var name by rememberSaveable { mutableStateOf(existing?.fullName.orEmpty()) }
    var qualification by rememberSaveable { mutableStateOf(existing?.qualification.orEmpty()) }
    var registration by rememberSaveable { mutableStateOf(existing?.registrationNumber.orEmpty()) }
    var practice by rememberSaveable { mutableStateOf(existing?.practiceName.orEmpty()) }
    var fee by rememberSaveable { mutableStateOf(existing?.defaultFee?.toString().orEmpty()) }
    var duration by rememberSaveable { mutableStateOf(existing?.defaultDurationMin?.toString().orEmpty()) }
    var upi by rememberSaveable { mutableStateOf(existing?.upiId.orEmpty()) }
    var prefilled by rememberSaveable { mutableStateOf(existing != null) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var upiError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(existing) {
        val p = existing
        if (!prefilled && p != null) {
            name = p.fullName
            qualification = p.qualification.orEmpty()
            registration = p.registrationNumber.orEmpty()
            practice = p.practiceName.orEmpty()
            fee = p.defaultFee?.toString().orEmpty()
            duration = p.defaultDurationMin?.toString().orEmpty()
            upi = p.upiId.orEmpty()
            prefilled = true
        }
    }

    fun save() {
        if (saving) return
        nameError = if (name.isBlank()) context.getString(R.string.error_profile_name) else null
        upiError = if (upi.isNotBlank() && !Valid.isUpi(upi.trim())) context.getString(R.string.error_upi_format) else null
        if (nameError != null || upiError != null) return
        val feeValue = fee.toIntOrNull()?.coerceIn(0, 100000)
        val durationValue = duration.toIntOrNull()?.coerceIn(5, 480)
        saving = true
        formError = null
        scope.launch {
            try {
                val oldUpi = existing?.upiId
                val saved = Repo.saveProfile(name, qualification, registration, practice, feeValue, durationValue, upi.trim())
                if (!isSetup) {
                    val newUpi = saved.upiId
                    Snack.show(
                        if (newUpi != null && newUpi != oldUpi) context.getString(R.string.upi_updated, newUpi)
                        else context.getString(R.string.profile_saved),
                    )
                }
                onDone()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(R.string.error_profile_save)
            } finally {
                saving = false
            }
        }
    }

    Scaffold(
        topBar = { if (!isSetup) AppTopBar(stringResource(R.string.edit_profile_title), onBack = onBack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).then(if (isSetup) Modifier.statusBarsPadding() else Modifier).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (isSetup) {
                    ScreenTitle(title = stringResource(R.string.setup_title), subtitle = stringResource(R.string.setup_body))
                }
                SectionHeading(stringResource(R.string.section_about_you))
                FormField(
                    value = name,
                    onValueChange = { name = it.take(120); nameError = null },
                    label = stringResource(R.string.label_full_name),
                    helper = stringResource(R.string.helper_profile_name),
                    error = nameError,
                    capitalization = KeyboardCapitalization.Words,
                )
                FormField(
                    value = qualification,
                    onValueChange = { qualification = it.take(80) },
                    label = stringResource(R.string.label_qualification),
                    placeholder = stringResource(R.string.placeholder_qualification),
                    capitalization = KeyboardCapitalization.Characters,
                )
                FormField(
                    value = registration,
                    onValueChange = { registration = it.take(40) },
                    label = stringResource(R.string.label_registration),
                    helper = stringResource(R.string.helper_registration),
                    capitalization = KeyboardCapitalization.Characters,
                )
                FormField(
                    value = practice,
                    onValueChange = { practice = it.take(80) },
                    label = stringResource(R.string.label_practice_name),
                    capitalization = KeyboardCapitalization.Words,
                )
                SectionHeading(stringResource(R.string.section_visit_defaults))
                FormField(
                    value = fee,
                    onValueChange = { fee = Valid.digits(it, 6) },
                    label = stringResource(R.string.label_default_fee),
                    prefix = stringResource(R.string.prefix_rupee) + " ",
                    helper = stringResource(R.string.helper_default_fee),
                    keyboardType = KeyboardType.Number,
                )
                FormField(
                    value = duration,
                    onValueChange = { duration = Valid.digits(it, 3) },
                    label = stringResource(R.string.label_default_duration),
                    suffix = stringResource(R.string.suffix_min),
                    keyboardType = KeyboardType.Number,
                )
                SectionHeading(stringResource(R.string.section_payments))
                FormField(
                    value = upi,
                    onValueChange = { upi = it.trim().take(128); upiError = null },
                    label = stringResource(R.string.label_upi_id),
                    placeholder = stringResource(R.string.placeholder_upi),
                    helper = stringResource(R.string.helper_upi),
                    error = upiError,
                    keyboardType = KeyboardType.Email,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Done,
                    onDone = { save() },
                )
                formError?.let { ErrorText(it) }
                Spacer(Modifier.height(4.dp))
                PrimaryButton(
                    text = stringResource(if (isSetup) R.string.setup_save else R.string.action_save),
                    onClick = { save() },
                    loading = saving,
                )
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}
