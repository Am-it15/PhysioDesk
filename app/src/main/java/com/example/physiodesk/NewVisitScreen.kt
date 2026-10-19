@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

// New Visit: 3 steps — Patient, Medical, Visit.

@Composable
fun NewVisitScreen(presetPatientId: String?, onClose: () -> Unit, onSaved: (visitId: String) -> Unit, onViewVisit: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by Repo.profile.collectAsState()
    val patients by Repo.patients.collectAsState()
    val visits by Repo.visits.collectAsState()

    var step by remember { mutableStateOf(0) }
    var existingId by remember { mutableStateOf(presetPatientId) }
    var addingNew by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(Repo.patient(presetPatientId)?.toDraft() ?: PatientDraft()) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var search by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var duplicateOf by remember { mutableStateOf<Patient?>(null) }
    var duplicateChecked by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var showPhotoDialog by remember { mutableStateOf(false) }

    // Visit step
    val now = remember { LocalTime.now(Fmt.zone) }
    var date by remember { mutableStateOf(LocalDate.now(Fmt.zone)) }
    var time by remember { mutableStateOf<LocalTime?>(nextHalfHour(now)) }
    var duration by remember { mutableStateOf(profile?.defaultDurationMin ?: 45) }
    var customDuration by remember { mutableStateOf(false) }
    var durationText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf(profile?.defaultFee?.toString().orEmpty()) }
    var visitNotes by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val existing = patients[existingId ?: ""]
    val dirty = step > 0 || addingNew || draft != PatientDraft() || photo != null
    val photoBitmap = remember(photo) { photo?.asImageBitmap() }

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

    fun goBack() {
        when {
            step > 0 -> step -= 1
            addingNew && presetPatientId == null && existingId == null -> {
                if (dirty && draft != PatientDraft()) showDiscard = true else addingNew = false
            }
            dirty -> showDiscard = true
            else -> onClose()
        }
    }
    BackHandler(enabled = !saving && (step > 0 || dirty)) { goBack() }

    fun next() {
        formError = null
        when (step) {
            0 -> {
                if (existingId != null) {
                    step = 1
                } else if (!addingNew) {
                    formError = context.getString(R.string.visit_patient_required)
                } else {
                    errors = validatePatient(context, draft)
                    if (errors.isNotEmpty()) return
                    val dup = Repo.patientByMobile(draft.mobile)
                    if (dup != null && !duplicateChecked) {
                        duplicateOf = dup
                        return
                    }
                    step = 1
                }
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
        val visitTime = time
        if (visitTime == null) e["time"] = context.getString(R.string.error_time)
        val minutes = if (customDuration) durationText.toIntOrNull() else duration
        if (minutes == null || minutes !in 5..480) e["duration"] = context.getString(R.string.error_duration)
        val fee = feeText.toIntOrNull()
        if (fee == null || fee !in 0..100000) e["fee"] = context.getString(R.string.error_visit_fee)
        errors = e
        if (e.isNotEmpty() || visitTime == null || minutes == null || fee == null) return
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
                val at = date.atTime(visitTime).atZone(Fmt.zone).toInstant()
                val visit = Repo.createVisit(patient.id, at, minutes, fee, patient.latitude, patient.longitude, visitNotes)
                Snack.show(
                    message = context.getString(R.string.visit_saved, Fmt.date(at), Fmt.time(at)),
                    action = context.getString(R.string.action_view),
                    onAction = { onViewVisit(visit.id) },
                )
                onSaved(visit.id)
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

    Scaffold(
        topBar = { AppTopBar(title, onBack = { goBack() }) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (step > 0) {
                        OutlinedButton(onClick = { goBack() }, shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                    PrimaryButton(
                        text = stringResource(if (step == 2) R.string.visit_save else R.string.action_next),
                        onClick = { if (step == 2) save() else next() },
                        loading = saving,
                        loadingText = stringResource(R.string.visit_saving),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.visit_step_progress, step + 1, 3) + " · " + stringResource(stepNames[step]),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())

                when (step) {
                    0 -> {
                        if (existing != null) {
                            SelectedPatientCard(existing) {
                                existingId = null
                                draft = PatientDraft()
                                addingNew = false
                                duplicateChecked = false
                            }
                        } else if (!addingNew) {
                            Text(stringResource(R.string.visit_patient_heading), style = MaterialTheme.typography.titleMedium)
                            FormField(
                                value = search,
                                onValueChange = { search = it },
                                label = stringResource(R.string.visit_patient_search),
                                leading = { Icon(Icons.Filled.Search, contentDescription = null) },
                                imeAction = ImeAction.Search,
                                capitalization = KeyboardCapitalization.Words,
                            )
                            val results = remember(search, patients, visits) {
                                val q = search.trim()
                                val list = patients.values.toList()
                                if (q.isEmpty()) list.sortedByDescending { p -> lastVisitAt(p.id, visits.values) }.take(6)
                                else list.filter { it.matches(q) }.take(8)
                            }
                            results.forEach { p ->
                                PatientRow(p, onClick = {
                                    existingId = p.id
                                    draft = p.toDraft()
                                    step = 1
                                })
                            }
                            OutlinedButton(
                                onClick = {
                                    addingNew = true
                                    draft = PatientDraft(fullName = search.takeIf { s -> s.any { it.isLetter() } }.orEmpty())
                                },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.visit_patient_new))
                            }
                        } else {
                            PatientIdentityFields(
                                draft = draft,
                                onChange = { draft = it; errors = emptyMap() },
                                errors = errors,
                                photo = photoBitmap,
                                onPhotoClick = { showPhotoDialog = true },
                                locating = locating,
                                onUseLocation = onUseLocation,
                            )
                        }
                    }
                    1 -> {
                        if (existing != null) {
                            val last = visitsOfPatient(existing.id, visits.values).firstOrNull()
                            if (last != null) {
                                InfoBanner(stringResource(R.string.visit_prefill_note, Fmt.date(last.scheduledAt)), tone = StatusTone.Neutral)
                            }
                        }
                        Text(stringResource(R.string.visit_medical_required), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PatientMedicalFields(draft = draft, onChange = { draft = it; errors = emptyMap() }, errors = errors)
                    }
                    else -> {
                        Text(stringResource(R.string.visit_visit_required), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SectionHeading(stringResource(R.string.label_date))
                        val todayDate = LocalDate.now(Fmt.zone)
                        val dateChoice = when (date) {
                            todayDate -> 0
                            todayDate.plusDays(1) -> 1
                            else -> 2
                        }
                        ChoiceChips(
                            options = listOf(
                                0 to stringResource(R.string.day_today),
                                1 to stringResource(R.string.day_tomorrow),
                                2 to (if (dateChoice == 2) Fmt.date(date) else stringResource(R.string.chip_duration_other)),
                            ),
                            selected = dateChoice,
                            onSelect = {
                                when (it) {
                                    0 -> date = todayDate
                                    1 -> date = todayDate.plusDays(1)
                                    else -> showDatePicker = true
                                }
                            },
                        )
                        SectionHeading(stringResource(R.string.label_time))
                        OutlinedButton(onClick = { showTimePicker = true }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(time?.let { Fmt.time(date.atTime(it).atZone(Fmt.zone).toInstant()) } ?: stringResource(R.string.label_time))
                        }
                        errors["time"]?.let { ErrorText(it) }

                        SectionHeading(stringResource(R.string.label_duration))
                        val durationOptions = (listOf(30, 45, 60, 90) + listOfNotNull(profile?.defaultDurationMin)).distinct().sorted()
                        ChoiceChips(
                            options = durationOptions.map { it to stringResource(R.string.chip_duration, it) } + (-1 to stringResource(R.string.chip_duration_other)),
                            selected = if (customDuration) -1 else duration,
                            onSelect = {
                                if (it == -1) customDuration = true else {
                                    customDuration = false
                                    duration = it
                                }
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

                        FormField(
                            value = feeText,
                            onValueChange = { feeText = Valid.digits(it, 6) },
                            label = stringResource(R.string.label_visit_fee),
                            prefix = stringResource(R.string.prefix_rupee) + " ",
                            helper = profile?.defaultFee?.let { stringResource(R.string.helper_visit_fee, Fmt.rupees(it)) },
                            error = errors["fee"],
                            keyboardType = KeyboardType.Number,
                        )

                        SectionHeading(stringResource(R.string.label_location))
                        Text(stringResource(R.string.location_patient_address), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(draft.addressLine(), style = MaterialTheme.typography.bodyLarge)
                        if (draft.latitude != null) {
                            StatusChip(stringResource(R.string.pin_status_set), StatusTone.Success)
                        } else {
                            Text(stringResource(R.string.pin_status_missing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = onUseLocation, enabled = !locating, shape = MaterialTheme.shapes.medium) {
                                Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (locating) R.string.loc_finding else R.string.loc_use_current))
                            }
                            errors["location"]?.let { ErrorText(it) }
                        }

                        MedicalField(
                            value = visitNotes,
                            onValueChange = { visitNotes = it },
                            label = stringResource(R.string.label_notes),
                        )
                    }
                }
                formError?.let { ErrorText(it) }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showDatePicker) {
        PickDateDialog(initial = date, onPick = { picked -> date = picked }, onDismiss = { showDatePicker = false })
    }
    if (showTimePicker) {
        PickTimeDialog(initial = time ?: nextHalfHour(LocalTime.now(Fmt.zone)), onPick = { picked -> time = picked }, onDismiss = { showTimePicker = false })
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
                    addingNew = false
                    draft = dup.toDraft()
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

@Composable
private fun SelectedPatientCard(patient: Patient, onChange: () -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PatientAvatar(patient, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(patient.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Fmt.mobile(patient.mobile) + " · " + patient.addressArea, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            TextButton(onClick = onChange) { Text(stringResource(R.string.visit_patient_change)) }
        }
    }
}

/** Photo, name, age, gender, mobile and address. Shared by New Visit and Edit Details. */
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable(onClick = onPhotoClick)) {
                if (photo != null || existingPatient == null) {
                    Avatar(name = draft.fullName, bitmap = photo, size = 72.dp)
                } else {
                    PatientAvatar(existingPatient, 72.dp)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                TextButton(onClick = onPhotoClick, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.photo_add)) }
                Text(stringResource(R.string.photo_helper), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FormField(
            value = draft.fullName,
            onValueChange = { onChange(draft.copy(fullName = it.take(120))) },
            label = stringResource(R.string.label_full_name),
            error = errors["name"],
            capitalization = KeyboardCapitalization.Words,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            FormField(
                value = draft.age,
                onValueChange = { onChange(draft.copy(age = Valid.digits(it, 3))) },
                label = stringResource(R.string.label_age),
                suffix = stringResource(R.string.suffix_years),
                error = errors["age"],
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.weight(0.2f))
        }
        Text(stringResource(R.string.label_gender), style = MaterialTheme.typography.labelLarge)
        ChoiceChips(
            options = Gender.entries.map { it to stringResource(it.label) },
            selected = draft.gender,
            onSelect = { onChange(draft.copy(gender = if (draft.gender == it) null else it)) },
        )
        FormField(
            value = draft.mobile,
            onValueChange = { onChange(draft.copy(mobile = Valid.digits(it, 10))) },
            label = stringResource(R.string.label_mobile),
            prefix = stringResource(R.string.prefix_india) + " ",
            helper = stringResource(R.string.helper_patient_mobile),
            error = errors["mobile"],
            keyboardType = KeyboardType.Phone,
        )

        SectionHeading(stringResource(R.string.visit_address_heading))
        OutlinedButton(onClick = onUseLocation, enabled = !locating, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            if (locating) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (locating) R.string.loc_finding else R.string.loc_use_current))
        }
        Text(
            errors["location"] ?: stringResource(R.string.loc_use_current_helper),
            style = MaterialTheme.typography.bodySmall,
            color = if (errors["location"] != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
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
            Text(stringResource(R.string.pin_status_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Chief complaint and medical details with short-form suggestions. */
@Composable
fun PatientMedicalFields(draft: PatientDraft, onChange: (PatientDraft) -> Unit, errors: Map<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.med_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MedicalField(draft.chiefComplaint, { onChange(draft.copy(chiefComplaint = it)) }, stringResource(R.string.label_chief_complaint), error = errors["chief"])
        MedicalField(draft.diagnosis, { onChange(draft.copy(diagnosis = it)) }, stringResource(R.string.label_diagnosis))
        MedicalField(draft.medicalHistory, { onChange(draft.copy(medicalHistory = it)) }, stringResource(R.string.label_medical_history), helper = stringResource(R.string.helper_medical_history))
        MedicalField(draft.medications, { onChange(draft.copy(medications = it)) }, stringResource(R.string.label_medications))
        MedicalField(draft.allergies, { onChange(draft.copy(allergies = it)) }, stringResource(R.string.label_allergies))
        MedicalField(draft.precautions, { onChange(draft.copy(precautions = it)) }, stringResource(R.string.label_precautions), helper = stringResource(R.string.helper_precautions))
    }
}

@Composable
fun PhotoDialog(hasPhoto: Boolean, onTake: () -> Unit, onChoose: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.photo_sheet_title)) },
        text = {
            Column {
                Text(stringResource(R.string.photo_helper), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onTake) { Text(stringResource(R.string.photo_take)) }
                TextButton(onClick = onChoose) { Text(stringResource(R.string.photo_choose)) }
                if (hasPhoto) {
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.photo_remove), color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
