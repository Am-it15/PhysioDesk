@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

// New Visit: 3 steps — Patient, Medical, Visit. The Visit step takes a start date, an end date and the
// days of the week (all selected by default), and creates one visit on each matching day.

/** Most visits one save can create. */
const val MAX_VISITS = 120

/** End date shortcuts: same day, or 1, 2, 4 or 8 weeks from the start date. */
private val END_WEEKS = listOf(0, 1, 2, 4, 8)

private fun endFor(start: LocalDate, weeks: Int): LocalDate = if (weeks == 0) start else start.plusDays(7L * weeks - 1)

@Composable
fun NewVisitScreen(presetPatientId: String?, onClose: () -> Unit, onSaved: (visitId: String) -> Unit, onViewVisit: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val profile by Repo.profile.collectAsState()
    val patients by Repo.patients.collectAsState()
    val visits by Repo.visits.collectAsState()

    // New visit from the + button: straight to the new patient form (no patient list).
    // New visit from a patient's record: that patient is already known, so start at Medical.
    val firstStep = if (presetPatientId != null && Repo.patient(presetPatientId) != null) 1 else 0
    var step by remember { mutableStateOf(firstStep) }
    var existingId by remember { mutableStateOf(presetPatientId) }
    val initialDraft = remember { Repo.patient(presetPatientId)?.toDraft() ?: PatientDraft() }
    var draft by remember { mutableStateOf(initialDraft) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var duplicateOf by remember { mutableStateOf<Patient?>(null) }
    var duplicateChecked by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var showPhotoDialog by remember { mutableStateOf(false) }

    // Visit step
    val today = remember { LocalDate.now(Fmt.zone) }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }
    var endWeeks by remember { mutableStateOf<Int?>(0) } // shortcut in use; null when a date was picked
    var time by remember { mutableStateOf(timeSlots(today, today).first()) }
    var duration by remember { mutableStateOf(profile?.defaultDurationMin ?: 45) }
    var customDuration by remember { mutableStateOf(false) }
    var durationText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf(profile?.defaultFee?.toString().orEmpty()) }
    var visitNotes by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(DayOfWeek.values().toSet()) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(profile?.defaultFee) {
        if (feeText.isBlank()) profile?.defaultFee?.let { feeText = it.toString() }
    }

    val existing = patients[existingId ?: ""]
    val photoBitmap = remember(photo) { photo?.asImageBitmap() }
    val plannedDates = remember(startDate, endDate, days) { visitDates(startDate, endDate, days) }

    /** New start date: its weekday gets selected, and the end date keeps its shortcut or stays after the start. */
    fun setStart(picked: LocalDate) {
        startDate = picked
        days = days + picked.dayOfWeek
        val weeks = endWeeks
        endDate = if (weeks != null) endFor(picked, weeks) else if (endDate.isBefore(picked)) picked else endDate
    }
    val scroll = rememberScrollState()
    LaunchedEffect(step) { scroll.scrollTo(0) }

    // Location for the address
    var locateRequest by remember { mutableStateOf(0) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) locateRequest += 1
    }
    LaunchedEffect(locateRequest) {
        if (locateRequest == 0) return@LaunchedEffect
        locating = true
        errors = errors - "location"
        val loc = Loc.current(context)
        if (loc == null) {
            val msg = if (!Loc.isEnabled(context)) R.string.error_location_off else R.string.error_location_fix
            errors = errors + ("location" to context.getString(msg))
        } else {
            val found = Loc.addressAt(context, loc.latitude, loc.longitude)
            draft = draft.copy(
                latitude = loc.latitude,
                longitude = loc.longitude,
                addressArea = found?.area?.takeIf { it.isNotBlank() } ?: draft.addressArea,
                city = found?.city ?: draft.city,
                pinCode = found?.pinCode ?: draft.pinCode,
            )
            Snack.show(context.getString(R.string.loc_filled))
        }
        locating = false
    }
    val onUseLocation: () -> Unit = {
        if (Loc.hasPermission(context)) locateRequest += 1 else locationPermission.launch(Loc.permissions)
    }

    // Photo
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) photo = bmp
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { photo = withContext(Dispatchers.IO) { Img.decode(context, uri) } ?: photo }
    }

    val dirty = draft != initialDraft || photo != null
    fun goBack() {
        when {
            step > firstStep -> step -= 1
            dirty -> showDiscard = true
            else -> onClose()
        }
    }
    BackHandler(enabled = !saving && (step > firstStep || dirty)) { goBack() }

    fun next() {
        formError = null
        when (step) {
            0 -> {
                errors = validatePatient(context, draft)
                if (errors.isNotEmpty()) return
                if (existingId == null) {
                    val dup = Repo.patientByMobile(draft.mobile)
                    if (dup != null && !duplicateChecked) {
                        duplicateOf = dup
                        return
                    }
                }
                step = 1
            }
            1 -> {
                errors = validateMedical(context, draft)
                if (errors.isEmpty()) step = 2
            }
        }
    }

    fun save() {
        if (saving) return
        formError = null
        val e = mutableMapOf<String, String>()
        val minutes = if (customDuration) durationText.toIntOrNull() else duration
        if (minutes == null || minutes !in 5..480) e["duration"] = context.getString(R.string.error_duration)
        val fee = feeText.toIntOrNull()
        if (fee == null || fee !in 0..100000) e["fee"] = context.getString(R.string.error_visit_fee)
        val dates = plannedDates
        when {
            days.isEmpty() -> e["days"] = context.getString(R.string.error_visit_days)
            dates.isEmpty() -> formError = context.getString(R.string.error_visit_none)
            dates.size > MAX_VISITS -> formError = context.getString(R.string.error_visit_count_max, MAX_VISITS)
        }
        errors = e
        if (e.isNotEmpty() || formError != null || minutes == null || fee == null || dates.isEmpty()) return
        saving = true
        scope.launch {
            try {
                var d = draft
                if (d.latitude == null || d.longitude == null) {
                    val query = listOf(d.addressArea, d.city, d.pinCode).filter { it.isNotBlank() }.joinToString(", ")
                    Loc.geocode(context, query)?.let { (lat, lng) -> d = d.copy(latitude = lat, longitude = lng) }
                }
                val currentId = existingId
                var patient = if (currentId == null) {
                    Repo.createPatient(d, photo).also {
                        existingId = it.id
                        photo = null
                    }
                } else {
                    val current = Repo.patient(currentId) ?: error("Patient not found")
                    if (current.toDraft() != d) Repo.updatePatient(current.id, d) else current
                }
                val pendingPhoto = photo
                if (pendingPhoto != null) {
                    patient = Repo.setPhoto(patient, pendingPhoto)
                    photo = null
                }
                val times = dates.map { it.atTime(time).atZone(Fmt.zone).toInstant() }
                val created = Repo.createVisits(patient.id, times, minutes, fee, patient.latitude, patient.longitude, visitNotes)
                val first = created.minByOrNull { it.scheduledAt } ?: error("No visit created")
                val message = if (created.size == 1) {
                    context.getString(R.string.visit_saved, Fmt.date(first.scheduledAt), Fmt.time(first.scheduledAt))
                } else {
                    context.resources.getQuantityString(R.plurals.visits_saved, created.size, created.size, Fmt.date(first.scheduledAt))
                }
                Snack.show(message = message, action = context.getString(R.string.action_view), onAction = { onViewVisit(first.id) })
                onSaved(first.id)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(
                    if (t.failure() == Failure.Offline) R.string.sys_offline else R.string.error_visit_save,
                )
            } finally {
                saving = false
            }
        }
    }

    val title = if (existing != null) stringResource(R.string.visit_new_title_for, existing.fullName) else stringResource(R.string.visit_new_title)
    val stepNames = listOf(R.string.step_patient, R.string.step_medical, R.string.step_visit)
    val saveText = if (plannedDates.size > 1) {
        context.resources.getQuantityString(R.plurals.visit_save_many, plannedDates.size, plannedDates.size)
    } else {
        stringResource(R.string.visit_save)
    }

    Scaffold(
        topBar = { AppTopBar(title, onBack = { goBack() }) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            StickyActions {
                SecondaryButton(
                    text = stringResource(R.string.action_back),
                    onClick = { goBack() },
                    enabled = !saving,
                    modifier = Modifier.weight(0.8f),
                )
                PrimaryButton(
                    text = if (step == 2) saveText else stringResource(R.string.action_next),
                    onClick = { if (step == 2) save() else next() },
                    loading = saving,
                    loadingText = stringResource(R.string.visit_saving),
                    modifier = Modifier.weight(1.3f),
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StepIndicator(step, stepNames)

                when (step) {
                    0 -> {
                        Text(stringResource(R.string.visit_patient_details), style = MaterialTheme.typography.titleLarge)
                        PatientIdentityFields(
                            draft = draft,
                            onChange = { draft = it; errors = emptyMap() },
                            errors = errors,
                            photo = photoBitmap,
                            onPhotoClick = { showPhotoDialog = true },
                            locating = locating,
                            onUseLocation = onUseLocation,
                            existingPatient = existing,
                        )
                    }
                    1 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.visit_medical_heading), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.visit_medical_required), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                        if (existing != null) {
                            val last = visitsOfPatient(existing.id, visits.values).firstOrNull()
                            if (last != null) {
                                InfoBanner(stringResource(R.string.visit_prefill_note, Fmt.date(last.scheduledAt)), tone = StatusTone.Neutral, icon = AppIcons.Clock)
                            }
                        }
                        PatientMedicalFields(draft = draft, onChange = { draft = it; errors = emptyMap() }, errors = errors)
                    }
                    else -> {
                        Text(stringResource(R.string.visit_schedule_heading), style = MaterialTheme.typography.titleLarge)
                        LabeledGroup(stringResource(R.string.label_start_date)) {
                            DateStrip(
                                selected = startDate,
                                today = today,
                                onSelect = { picked -> setStart(picked) },
                                onOther = { showStartPicker = true },
                            )
                        }

                        LabeledGroup(stringResource(R.string.label_end_date)) {
                            DateField(
                                text = Fmt.date(endDate),
                                a11y = stringResource(R.string.a11y_end_date, Fmt.date(endDate)),
                                onClick = { showEndPicker = true },
                            )
                            ChoiceChips(
                                options = END_WEEKS.map { weeks ->
                                    weeks to if (weeks == 0) {
                                        stringResource(R.string.chip_same_day)
                                    } else {
                                        context.resources.getQuantityString(R.plurals.chip_weeks, weeks, weeks)
                                    }
                                },
                                selected = endWeeks,
                                onSelect = { weeks ->
                                    endWeeks = weeks
                                    endDate = endFor(startDate, weeks)
                                    formError = null
                                },
                            )
                        }

                        LabeledGroup(stringResource(R.string.label_visit_days), helper = stringResource(R.string.helper_visit_days)) {
                            DaySelector(selected = days, onToggle = { day ->
                                days = if (day in days) days - day else days + day
                                errors = errors - "days"
                                formError = null
                            })
                            errors["days"]?.let { ErrorText(it) }
                        }
                        if (days.isNotEmpty()) SeriesSummary(plannedDates, fee = feeText.toIntOrNull() ?: 0)

                        LabeledGroup(stringResource(R.string.label_start_time)) {
                            val slots = remember(startDate) { timeSlots(startDate, today) }
                            val customSelected = time !in slots
                            ChipGrid(
                                options = slots.mapIndexed { i, t -> i to timeLabel(t) } +
                                        (-1 to if (customSelected) timeLabel(time) else stringResource(R.string.chip_custom_time)),
                                selected = if (customSelected) -1 else slots.indexOf(time),
                                onSelect = { i -> if (i == -1) showTimePicker = true else time = slots[i] },
                            )
                        }

                        LabeledGroup(stringResource(R.string.label_duration)) {
                            val durationOptions = (listOf(30, 45, 60, 90) + listOfNotNull(profile?.defaultDurationMin)).distinct().sorted()
                            ChoiceChips(
                                options = durationOptions.map { it to stringResource(R.string.chip_duration, it) } + (-1 to stringResource(R.string.chip_duration_other)),
                                selected = if (customDuration) -1 else duration,
                                onSelect = {
                                    if (it == -1) {
                                        customDuration = true
                                    } else {
                                        customDuration = false
                                        duration = it
                                    }
                                    errors = errors - "duration"
                                },
                            )
                            if (customDuration) {
                                FormField(
                                    value = durationText,
                                    onValueChange = { durationText = Valid.digits(it, 3) },
                                    label = stringResource(R.string.label_duration_custom),
                                    suffix = stringResource(R.string.suffix_min),
                                    keyboardType = KeyboardType.Number,
                                    error = errors["duration"],
                                )
                            } else {
                                errors["duration"]?.let { ErrorText(it) }
                            }
                        }

                        FormField(
                            value = feeText,
                            onValueChange = { feeText = Valid.digits(it, 6); errors = errors - "fee" },
                            label = stringResource(R.string.label_visit_fee),
                            prefix = stringResource(R.string.prefix_rupee) + " ",
                            helper = profile?.defaultFee?.let { stringResource(R.string.helper_visit_fee, Fmt.rupees(it)) },
                            error = errors["fee"],
                            keyboardType = KeyboardType.Number,
                        )

                        LocationCard(
                            address = draft.addressLine(),
                            hasPin = draft.latitude != null && draft.longitude != null,
                            locating = locating,
                            error = errors["location"],
                            onUseLocation = onUseLocation,
                        )

                        MedicalField(
                            value = visitNotes,
                            onValueChange = { visitNotes = it },
                            label = stringResource(R.string.label_notes),
                        )
                    }
                }
                formError?.let { ErrorText(it) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showStartPicker) {
        PickDateDialog(
            initial = startDate,
            onPick = { picked -> setStart(if (picked.isBefore(today)) today else picked) },
            onDismiss = { showStartPicker = false },
        )
    }
    if (showEndPicker) {
        PickDateDialog(
            initial = endDate,
            onPick = { picked ->
                val end = if (picked.isBefore(startDate)) startDate else picked
                endDate = end
                endWeeks = END_WEEKS.firstOrNull { endFor(startDate, it) == end }
                formError = null
            },
            onDismiss = { showEndPicker = false },
        )
    }
    if (showTimePicker) {
        PickTimeDialog(initial = time, onPick = { picked -> time = picked }, onDismiss = { showTimePicker = false })
    }
    if (showPhotoDialog) {
        PhotoDialog(
            hasPhoto = photo != null,
            onTake = {
                showPhotoDialog = false
                try {
                    takePhoto.launch(null)
                } catch (e: ActivityNotFoundException) {
                    Snack.show(context.getString(R.string.perm_camera_denied))
                }
            },
            onChoose = {
                showPhotoDialog = false
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRemove = {
                showPhotoDialog = false
                photo = null
            },
            onDismiss = { showPhotoDialog = false },
        )
    }
    duplicateOf?.let { dup ->
        AlertDialog(
            onDismissRequest = { duplicateOf = null },
            title = { Text(stringResource(R.string.dup_title)) },
            text = { Text(stringResource(R.string.dup_body, dup.fullName)) },
            confirmButton = {
                TextButton(onClick = {
                    duplicateOf = null
                    existingId = dup.id
                    draft = dup.toDraft()
                    photo = null
                    step = 1
                }) { Text(stringResource(R.string.dup_use_existing)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    duplicateOf = null
                    duplicateChecked = true
                    step = 1
                }) { Text(stringResource(R.string.dup_add_new)) }
            },
        )
    }
    if (showDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.discard_title),
            body = stringResource(R.string.discard_body),
            confirmText = stringResource(R.string.action_discard_visit),
            dismissText = stringResource(R.string.action_keep_editing),
            onConfirm = {
                showDiscard = false
                onClose()
            },
            onDismiss = { showDiscard = false },
            destructive = true,
        )
    }
}

// ---------------------------------------------------------------------------
// Visit series and time helpers
// ---------------------------------------------------------------------------

/** Every date from [start] to [end] (both included) that falls on one of [days]. Looks at most a year ahead. */
fun visitDates(start: LocalDate, end: LocalDate, days: Set<DayOfWeek>): List<LocalDate> {
    if (days.isEmpty() || end.isBefore(start)) return emptyList()
    val yearAhead = start.plusDays(366)
    val last = if (end.isAfter(yearAhead)) yearAhead else end
    val out = ArrayList<LocalDate>()
    var d = start
    while (!d.isAfter(last)) {
        if (d.dayOfWeek in days) out.add(d)
        d = d.plusDays(1)
    }
    return out
}

/** Today: the next five half-hour slots. Other days: common visit times. */
private fun timeSlots(date: LocalDate, today: LocalDate): List<LocalTime> =
    if (date == today) {
        val first = nextHalfHour(LocalTime.now(Fmt.zone))
        (0 until 5).map { first.plusMinutes(30L * it) }.filter { !it.isBefore(first) }
    } else {
        listOf(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(10, 0), LocalTime.of(11, 0), LocalTime.of(17, 0))
    }

fun timeLabel(t: LocalTime): String = Fmt.time(LocalDate.now(Fmt.zone).atTime(t).atZone(Fmt.zone).toInstant())

fun nextHalfHour(t: LocalTime): LocalTime {
    val minutes = t.hour * 60 + t.minute
    val next = ((minutes / 30) + 1) * 30
    return if (next >= 24 * 60) LocalTime.of(23, 30) else LocalTime.of(next / 60, next % 60)
}

fun visitsOfPatient(patientId: String, all: Collection<Visit>): List<Visit> =
    all.filter { it.patientId == patientId }.sortedByDescending { it.scheduledAt }

fun lastVisitAt(patientId: String, all: Collection<Visit>): Long =
    all.filter { it.patientId == patientId }.maxOfOrNull { it.scheduledAt.toEpochMilli() } ?: 0L

fun validatePatient(context: Context, d: PatientDraft): Map<String, String> {
    val e = mutableMapOf<String, String>()
    if (d.fullName.isBlank()) e["name"] = context.getString(R.string.error_patient_name)
    if (d.age.isNotBlank() && (d.age.toIntOrNull() ?: -1) !in 0..120) e["age"] = context.getString(R.string.error_age)
    Valid.mobileError(d.mobile)?.let { e["mobile"] = context.getString(it) }
    if (d.addressArea.isBlank()) e["area"] = context.getString(R.string.error_address_area)
    if (d.pinCode.isNotBlank() && !Valid.isPin(d.pinCode)) e["pin"] = context.getString(R.string.error_pin_code)
    return e
}

fun validateMedical(context: Context, d: PatientDraft): Map<String, String> =
    if (d.chiefComplaint.isBlank()) mapOf("chief" to context.getString(R.string.error_chief_complaint)) else emptyMap()

// ---------------------------------------------------------------------------
// Pieces of the New Visit screen
// ---------------------------------------------------------------------------

/** "Step 1 of 3 · Patient" with a 3-part progress bar. */
@Composable
private fun StepIndicator(step: Int, names: List<Int>) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.visit_step_progress, step + 1, names.size), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            Text(" · " + stringResource(names[step]), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            names.indices.forEach { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (i <= step) scheme.primary else scheme.surfaceVariant),
                )
            }
        }
    }
}

/** A small label (and optional helper) above a group of controls. */
@Composable
fun LabeledGroup(title: String, helper: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f))
        if (helper != null) {
            Text(helper, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

/** Next 7 days as tiles, plus "Other" for any later date. */
@Composable
private fun DateStrip(selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit, onOther: () -> Unit) {
    val dates = remember(today) { (0L..6L).map { today.plusDays(it) } }
    val otherSelected = selected !in dates
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dates.forEach { d ->
            DateTile(
                top = d.dayOfMonth.toString(),
                bottom = if (d == today) stringResource(R.string.day_today) else d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH),
                selected = d == selected,
                a11y = Fmt.date(d),
                onClick = { onSelect(d) },
            )
        }
        DateTile(
            top = if (otherSelected) selected.dayOfMonth.toString() else null,
            bottom = if (otherSelected) selected.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH) else stringResource(R.string.chip_duration_other),
            selected = otherSelected,
            a11y = if (otherSelected) Fmt.date(selected) else stringResource(R.string.a11y_pick_date),
            onClick = onOther,
        )
    }
}

@Composable
private fun DateTile(top: String?, bottom: String, selected: Boolean, a11y: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(15.dp),
        color = if (selected) scheme.primary else scheme.surfaceContainerLowest,
        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
        border = if (selected) null else BorderStroke(1.dp, scheme.outlineVariant),
        shadowElevation = if (selected) 4.dp else 0.dp,
        modifier = Modifier.size(width = 58.dp, height = 68.dp).semantics { contentDescription = a11y },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (top != null) {
                Text(top, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp))
            } else {
                Icon(AppIcons.Calendar, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(3.dp))
            Text(
                bottom.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.4.sp),
                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Mon–Sun toggles in a 4-column grid. */
@Composable
private fun DaySelector(selected: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DayOfWeek.values().toList().chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { day -> DayTile(day, day in selected, { onToggle(day) }, Modifier.weight(1f)) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayTile(day: DayOfWeek, on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val d = designColors()
    val short = day.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)
    val full = day.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    Surface(
        checked = on,
        onCheckedChange = { onToggle() },
        shape = RoundedCornerShape(12.dp),
        color = if (on) scheme.primaryContainer else scheme.surfaceContainerLowest,
        contentColor = if (on) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        border = BorderStroke(1.dp, if (on) d.chipSelectedBorder else scheme.outlineVariant),
        modifier = modifier.height(60.dp).semantics { contentDescription = full },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(if (on) scheme.primary else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Text(short.take(1), style = MaterialTheme.typography.labelMedium, color = if (on) scheme.onPrimary else scheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(3.dp))
            Text(short, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.sp))
        }
    }
}

/**
 * "Creates 26 visits, Mon, 19 Oct to Sat, 14 Nov" and "₹500 × 26 visits = ₹13,000":
 * the number of visits and the total bill, worked out before saving.
 */
@Composable
private fun SeriesSummary(dates: List<LocalDate>, fee: Int) {
    val context = LocalContext.current
    when {
        dates.isEmpty() ->
            InfoBanner(stringResource(R.string.error_visit_none), tone = StatusTone.Warning, icon = AppIcons.Warning)
        dates.size > MAX_VISITS ->
            InfoBanner(stringResource(R.string.error_visit_count_max, MAX_VISITS), tone = StatusTone.Warning, icon = AppIcons.Warning)
        dates.size == 1 ->
            InfoBanner(stringResource(R.string.visit_series_one, Fmt.date(dates.first())), tone = StatusTone.Active, icon = AppIcons.Calendar)
        else -> {
            val series = context.resources.getQuantityString(
                R.plurals.visit_series_many, dates.size, dates.size, Fmt.date(dates.first()), Fmt.date(dates.last()),
            )
            val bill = if (fee > 0) "\n" + stringResource(R.string.visit_series_total, Fmt.rupees(fee), dates.size, Fmt.rupees(fee * dates.size)) else ""
            InfoBanner(series + bill, tone = StatusTone.Active, icon = AppIcons.Calendar)
        }
    }
}

/** Tappable box that shows a date and opens the date picker. */
@Composable
fun DateField(text: String, a11y: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = scheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, scheme.outline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = a11y },
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Calendar, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(AppIcons.ChevronRight, contentDescription = null, tint = scheme.outline, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LocationCard(address: String, hasPin: Boolean, locating: Boolean, error: String?, onUseLocation: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Pin, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.location_patient_address), style = MaterialTheme.typography.labelMedium)
                    Text(
                        address.ifBlank { stringResource(R.string.value_not_added) },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (hasPin) {
                    StatusChip(stringResource(R.string.pin_status_set), StatusTone.Success)
                } else {
                    StatusChip(stringResource(R.string.pin_status_none), StatusTone.Neutral)
                }
            }
        }
        if (!hasPin) {
            Text(stringResource(R.string.pin_status_missing), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            SecondaryButton(
                text = stringResource(if (locating) R.string.loc_finding else R.string.loc_use_current),
                onClick = onUseLocation,
                enabled = !locating,
                icon = AppIcons.Pin,
                compact = true,
            )
            error?.let { ErrorText(it) }
        }
    }
}

/** Photo, name, mobile, age, gender and address. Shared by New Visit and Edit Details. */
@Composable
fun PatientIdentityFields(
    draft: PatientDraft,
    onChange: (PatientDraft) -> Unit,
    errors: Map<String, String>,
    photo: ImageBitmap?,
    onPhotoClick: () -> Unit,
    locating: Boolean,
    onUseLocation: () -> Unit,
    existingPatient: Patient? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(CircleShape).clickable(onClick = onPhotoClick)) {
                if (photo != null || existingPatient == null) {
                    Avatar(name = draft.fullName, bitmap = photo, size = 72.dp)
                } else {
                    PatientAvatar(existingPatient, 72.dp)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SecondaryButton(text = stringResource(R.string.photo_add), onClick = onPhotoClick, icon = AppIcons.Camera, compact = true, fillWidth = false)
                Text(stringResource(R.string.photo_helper), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        FormField(
            value = draft.fullName,
            onValueChange = { onChange(draft.copy(fullName = it.take(120))) },
            label = stringResource(R.string.label_full_name),
            error = errors["name"],
            capitalization = KeyboardCapitalization.Words,
        )
        FormField(
            value = draft.mobile,
            onValueChange = { onChange(draft.copy(mobile = Valid.digits(it, 10))) },
            label = stringResource(R.string.label_mobile),
            placeholder = stringResource(R.string.placeholder_mobile),
            prefix = stringResource(R.string.prefix_india) + " ",
            helper = stringResource(R.string.helper_patient_mobile),
            error = errors["mobile"],
            keyboardType = KeyboardType.Phone,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            FormField(
                value = draft.age,
                onValueChange = { onChange(draft.copy(age = Valid.digits(it, 3))) },
                label = stringResource(R.string.label_age),
                suffix = stringResource(R.string.suffix_years),
                error = errors["age"],
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.weight(1f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.label_gender), style = MaterialTheme.typography.labelMedium, color = scheme.onSurface.copy(alpha = 0.82f))
            ChoiceChips(
                options = Gender.entries.map { it to stringResource(it.label) },
                selected = draft.gender,
                onSelect = { onChange(draft.copy(gender = if (draft.gender == it) null else it)) },
            )
        }

        SectionLabel(stringResource(R.string.visit_address_heading))
        SecondaryButton(
            text = stringResource(if (locating) R.string.loc_finding else R.string.loc_use_current),
            onClick = onUseLocation,
            enabled = !locating,
            icon = AppIcons.Pin,
        )
        Text(
            errors["location"] ?: stringResource(R.string.loc_use_current_helper),
            style = MaterialTheme.typography.bodySmall,
            color = if (errors["location"] != null) scheme.error else scheme.onSurfaceVariant,
        )
        FormField(
            value = draft.addressFlat,
            onValueChange = { onChange(draft.copy(addressFlat = it.take(120))) },
            label = stringResource(R.string.label_address_flat),
            capitalization = KeyboardCapitalization.Words,
        )
        FormField(
            value = draft.addressArea,
            onValueChange = { onChange(draft.copy(addressArea = it.take(200), latitude = null, longitude = null)) },
            label = stringResource(R.string.label_address_area),
            error = errors["area"],
            capitalization = KeyboardCapitalization.Words,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            FormField(
                value = draft.city,
                onValueChange = { onChange(draft.copy(city = it.take(60))) },
                label = stringResource(R.string.label_city),
                capitalization = KeyboardCapitalization.Words,
                modifier = Modifier.weight(1f),
            )
            FormField(
                value = draft.pinCode,
                onValueChange = { onChange(draft.copy(pinCode = Valid.digits(it, 6))) },
                label = stringResource(R.string.label_pin_code),
                error = errors["pin"],
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
        }
        FormField(
            value = draft.landmark,
            onValueChange = { onChange(draft.copy(landmark = it.take(120))) },
            label = stringResource(R.string.label_landmark),
            helper = stringResource(R.string.helper_landmark),
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        )
        if (draft.latitude != null && draft.longitude != null) {
            StatusChip(stringResource(R.string.pin_status_set), StatusTone.Success)
        } else {
            Text(stringResource(R.string.pin_status_missing), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** Chief complaint and medical details with short-form suggestions. */
@Composable
fun PatientMedicalFields(draft: PatientDraft, onChange: (PatientDraft) -> Unit, errors: Map<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InfoBanner(stringResource(R.string.med_tip), tone = StatusTone.Active, icon = AppIcons.Edit)
        MedicalField(
            draft.chiefComplaint,
            { onChange(draft.copy(chiefComplaint = it)) },
            stringResource(R.string.label_chief_complaint),
            helper = stringResource(R.string.helper_chief_complaint),
            error = errors["chief"],
        )
        MedicalField(
            draft.diagnosis,
            { onChange(draft.copy(diagnosis = it)) },
            stringResource(R.string.label_diagnosis),
            placeholder = stringResource(R.string.placeholder_diagnosis),
        )
        MedicalField(
            draft.medicalHistory,
            { onChange(draft.copy(medicalHistory = it)) },
            stringResource(R.string.label_medical_history),
            helper = stringResource(R.string.helper_medical_history),
            placeholder = stringResource(R.string.placeholder_medical_history),
        )
        MedicalField(draft.medications, { onChange(draft.copy(medications = it)) }, stringResource(R.string.label_medications))
        MedicalField(draft.allergies, { onChange(draft.copy(allergies = it)) }, stringResource(R.string.label_allergies))
        MedicalField(
            draft.precautions,
            { onChange(draft.copy(precautions = it)) },
            stringResource(R.string.label_precautions),
            helper = stringResource(R.string.helper_precautions),
            placeholder = stringResource(R.string.placeholder_precautions),
        )
    }
}

@Composable
fun PhotoDialog(hasPhoto: Boolean, onTake: () -> Unit, onChoose: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.photo_sheet_title)) },
        text = {
            Column {
                Text(stringResource(R.string.photo_helper), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                DialogRow(AppIcons.Camera, stringResource(R.string.photo_take), onTake)
                DialogRow(AppIcons.Gallery, stringResource(R.string.photo_choose), onChoose)
                if (hasPhoto) DialogRow(AppIcons.Trash, stringResource(R.string.photo_remove), onRemove, danger = true)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun DialogRow(icon: ImageVector, text: String, onClick: () -> Unit, danger: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (danger) scheme.error else scheme.primary
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (danger) tint else scheme.onSurface)
    }
}