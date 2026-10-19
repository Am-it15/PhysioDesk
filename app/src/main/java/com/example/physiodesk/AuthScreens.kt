@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

// Launch, onboarding, sign in with mobile number + OTP, and profile setup.

/** App logo and the app name. */
@Composable
fun BrandRow(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AppLogo(30.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

private val LogoTop = Color(0xFF5A7FF6)
private val LogoBottom = Color(0xFF2B50DE)

/** The launcher icon drawn in Compose: brand gradient tile with the white stethoscope + check mark. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size / 3)
    Box(
        modifier
            .size(size)
            .shadow(6.dp, shape, ambientColor = LogoBottom, spotColor = LogoBottom)
            .clip(shape)
            .background(Brush.linearGradient(listOf(LogoTop, LogoBottom))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.LogoMark, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.66f))
    }
}

/** Light-blue rounded tile with an icon, above auth screen titles. */
@Composable
private fun AuthIcon(icon: ImageVector) {
    Box(
        Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(27.dp))
    }
}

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
            BrandRow()
            Spacer(Modifier.height(28.dp))
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        }
    }
}

private class OnboardingPage(val icon: ImageVector, val eyebrow: Int, val title: Int, val body: Int)

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val d = designColors()
    val pages = listOf(
        OnboardingPage(AppIcons.Calendar, R.string.onb_1_eyebrow, R.string.onb_1_title, R.string.onb_1_body),
        OnboardingPage(AppIcons.Pin, R.string.onb_2_eyebrow, R.string.onb_2_title, R.string.onb_2_body),
        OnboardingPage(AppIcons.Wallet, R.string.onb_3_eyebrow, R.string.onb_3_title, R.string.onb_3_body),
    )
    var page by rememberSaveable { mutableStateOf(0) }
    val finish = {
        Prefs.onboarded = true
        onDone()
    }
    val current = pages[page]
    val pageLabel = stringResource(R.string.a11y_onb_page, page + 1, pages.size)

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(d.upNextStart, d.upNextEnd, scheme.background)))
            .systemBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.readable().fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandRow(Modifier.weight(1f))
                if (page < pages.lastIndex) {
                    TextButton(onClick = finish) { Text(stringResource(R.string.onb_skip), style = MaterialTheme.typography.labelLarge) }
                }
            }
            Spacer(Modifier.height(20.dp))
            OnboardingArt(current.icon)
            Spacer(Modifier.height(28.dp))
            Eyebrow(stringResource(current.eyebrow))
            Spacer(Modifier.height(8.dp))
            Text(stringResource(current.title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(current.body), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.semantics { contentDescription = pageLabel },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pages.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(width = if (i == page) 20.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(if (i == page) scheme.primary else Color(0xFFC4C9D8)),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(24.dp))
            PrimaryButton(
                text = stringResource(if (page == pages.lastIndex) R.string.onb_get_started else R.string.action_next),
                onClick = { if (page == pages.lastIndex) finish() else page += 1 },
                trailingIcon = AppIcons.ChevronRight,
            )
        }
    }
}

/** Onboarding illustration: blue gradient card with soft circles and the page icon. No photos needed. */
@Composable
private fun OnboardingArt(icon: ImageVector) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 60.dp, bottomStart = 28.dp)
    val blue = Color(0xFF3A64F2)
    Box(
        Modifier
            .fillMaxWidth()
            .height(250.dp)
            .shadow(16.dp, shape, ambientColor = blue, spotColor = blue)
            .clip(shape)
            .background(Brush.linearGradient(listOf(blue, Color(0xFF7D9BFF)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.TopEnd).offset(x = 50.dp, y = (-40).dp).size(180.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)))
        Box(Modifier.align(Alignment.BottomStart).offset(x = (-36).dp, y = 36.dp).size(130.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)))
        Box(Modifier.size(150.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(104.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = blue, modifier = Modifier.size(48.dp))
            }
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
    val scheme = MaterialTheme.colorScheme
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

    Box(
        Modifier.fillMaxSize().background(scheme.surfaceContainerLowest).systemBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.readable().verticalScroll(rememberScrollState()).padding(20.dp)) {
            BrandRow()
            Spacer(Modifier.height(72.dp))
            AuthIcon(AppIcons.Phone)
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.auth_mobile_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.auth_mobile_body), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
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
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = stringResource(R.string.auth_send_otp),
                onClick = { submit() },
                loading = loading,
                loadingText = stringResource(R.string.auth_sending_otp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.auth_legal),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
        }
    }
}

@Composable
fun OtpScreen(mobile: String, onVerified: (needsSetup: Boolean) -> Unit, onEditNumber: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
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

    Box(
        Modifier.fillMaxSize().background(scheme.surfaceContainerLowest).systemBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            IconButton(onClick = onEditNumber) {
                Icon(AppIcons.ArrowBack, contentDescription = stringResource(R.string.a11y_back))
            }
            Column(Modifier.padding(horizontal = 12.dp)) {
                Spacer(Modifier.height(40.dp))
                AuthIcon(AppIcons.Shield)
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.auth_otp_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.auth_otp_sent_to, shownPhone) + " · ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        stringResource(R.string.auth_edit_number),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        modifier = Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onEditNumber).padding(vertical = 10.dp, horizontal = 2.dp),
                    )
                }
                Spacer(Modifier.height(20.dp))
                OtpBoxes(
                    code = code,
                    onChange = {
                        code = it
                        error = null
                        if (it.length == 6) verify()
                    },
                    enabled = !loading,
                    isError = error != null,
                    onDone = { verify() },
                )
                error?.let { ErrorText(it) }
                Spacer(Modifier.height(24.dp))
                PrimaryButton(
                    text = stringResource(R.string.auth_verify),
                    onClick = { verify() },
                    enabled = code.length == 6,
                    loading = loading,
                    loadingText = stringResource(R.string.auth_verifying),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (secondsLeft > 0) {
                        Text(
                            stringResource(R.string.auth_resend_in, Fmt.countdown(secondsLeft)),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.outline,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    } else {
                        TextButton(onClick = { resend() }) { Text(stringResource(R.string.auth_resend)) }
                    }
                }
            }
        }
    }
}

/** Six boxes for the OTP. One hidden text field takes the input, so paste and SMS autofill work. */
@Composable
private fun OtpBoxes(code: String, onChange: (String) -> Unit, enabled: Boolean, isError: Boolean, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val a11y = stringResource(R.string.a11y_otp_field)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(
        value = code,
        onValueChange = { onChange(Valid.digits(it, 6)) },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = a11y },
        decorationBox = { innerTextField ->
            Box {
                Box(Modifier.size(1.dp).alpha(0f)) { innerTextField() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(6) { i ->
                        val active = focused && i == code.length.coerceAtMost(5)
                        val borderColor = when {
                            isError -> scheme.error
                            active -> scheme.primary
                            code.length > i -> scheme.onSurfaceVariant
                            else -> scheme.outline
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(54.dp)
                                .border(if (active) 2.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(scheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(code.getOrNull(i)?.toString().orEmpty(), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        },
    )
}

/** First-time profile setup ([isSetup] = true) and Edit Profile. */
@Composable
fun ProfileFormScreen(isSetup: Boolean, onDone: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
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
        topBar = {
            AppTopBar(
                title = stringResource(if (isSetup) R.string.setup_title else R.string.edit_profile_title),
                onBack = if (isSetup) null else onBack,
            )
        },
        bottomBar = {
            StickyActions {
                PrimaryButton(
                    text = stringResource(if (isSetup) R.string.setup_save else R.string.action_save),
                    onClick = { save() },
                    loading = saving,
                )
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isSetup) {
                    Text(stringResource(R.string.setup_body), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                SectionLabel(stringResource(R.string.section_about_you))
                FormField(
                    value = name,
                    onValueChange = { name = it.take(120); nameError = null },
                    label = stringResource(R.string.label_full_name),
                    helper = stringResource(R.string.helper_profile_name),
                    error = nameError,
                    capitalization = KeyboardCapitalization.Words,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    FormField(
                        value = qualification,
                        onValueChange = { qualification = it.take(80) },
                        label = stringResource(R.string.label_qualification),
                        placeholder = stringResource(R.string.placeholder_qualification),
                        capitalization = KeyboardCapitalization.Characters,
                        modifier = Modifier.weight(1f),
                    )
                    FormField(
                        value = registration,
                        onValueChange = { registration = it.take(40) },
                        label = stringResource(R.string.label_registration),
                        placeholder = stringResource(R.string.placeholder_registration),
                        capitalization = KeyboardCapitalization.Characters,
                        modifier = Modifier.weight(1f),
                    )
                }
                FormField(
                    value = practice,
                    onValueChange = { practice = it.take(80) },
                    label = stringResource(R.string.label_practice_name),
                    placeholder = stringResource(R.string.placeholder_optional),
                    capitalization = KeyboardCapitalization.Words,
                )
                SectionLabel(stringResource(R.string.section_visit_defaults))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    FormField(
                        value = fee,
                        onValueChange = { fee = Valid.digits(it, 6) },
                        label = stringResource(R.string.label_default_fee),
                        prefix = stringResource(R.string.prefix_rupee) + " ",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    FormField(
                        value = duration,
                        onValueChange = { duration = Valid.digits(it, 3) },
                        label = stringResource(R.string.label_default_duration),
                        suffix = stringResource(R.string.suffix_min),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(stringResource(R.string.helper_default_fee), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                SectionLabel(stringResource(R.string.section_payments))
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
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}