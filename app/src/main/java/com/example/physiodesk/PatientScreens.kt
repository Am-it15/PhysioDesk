@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

// Patients: search, patient record (details, medical, visits, payments), edit details.

/** Search by name, mobile, area, PIN, landmark or condition. "LBP" also finds "Low back pain". */
fun Patient.matches(query: String): Boolean {
    val words = MedicalTerms.expandQuery(query).map { it.lowercase() }
    val digits = query.filter { it.isDigit() }
    return words.any { searchText.contains(it) } || (digits.length >= 3 && mobile.contains(digits))
}

@Composable
fun PatientRow(patient: Patient, onClick: () -> Unit, meta: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PatientAvatar(patient, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(patient.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                meta ?: (Fmt.mobile(patient.mobile) + " · " + patient.addressArea),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun PatientsScreen(onOpenPatient: (String) -> Unit, onNewVisit: () -> Unit) {
    val context = LocalContext.current
    val patients by Repo.patients.collectAsState()
    val visits by Repo.visits.collectAsState()
    val payments by Repo.payments.collectAsState()
    var query by remember { mutableStateOf("") }
    var thisMonth by remember { mutableStateOf(false) }
    var sortByName by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Repo.sync() }

    val today = LocalDate.now(Fmt.zone)
    val rows = remember(patients, visits, payments, query, thisMonth, sortByName) {
        val byPatient = visits.values.groupBy { it.patientId }
        val now = Instant.now()
        patients.values
            .filter { query.isBlank() || it.matches(query.trim()) }
            .map { p ->
                val list = byPatient[p.id].orEmpty()
                val last = list.filter { !it.scheduledAt.isAfter(now) && it.status != VisitStatus.Cancelled }.maxByOrNull { it.scheduledAt }
                val next = list.filter { it.scheduledAt.isAfter(now) && it.isOpen }.minByOrNull { it.scheduledAt }
                val due = list.filter { v -> v.status == VisitStatus.Completed && v.fee > 0 && (payments[v.id]?.status ?: PayStatus.Due) == PayStatus.Due }
                    .sumOf { v -> payments[v.id]?.amount ?: v.fee }
                PatientListItem(p, last, next, due)
            }
            .filter { item ->
                !thisMonth || item.last?.let { v ->
                    val d = Fmt.localDate(v.scheduledAt)
                    d.year == today.year && d.month == today.month
                } == true
            }
            .let { list ->
                if (sortByName) list.sortedBy { it.patient.fullName.lowercase() }
                else list.sortedByDescending { it.last?.scheduledAt ?: it.patient.createdAt }
            }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewVisit,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_new_visit)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.readable(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.patients_title), style = MaterialTheme.typography.headlineSmall)
                            Text(
                                context.resources.getQuantityString(R.plurals.patients_count, patients.size, patients.size),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box {
                            TextButton(onClick = { sortMenu = true }) { Text(stringResource(R.string.action_sort)) }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sort_last_visit)) },
                                    onClick = { sortByName = false; sortMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sort_name)) },
                                    onClick = { sortByName = true; sortMenu = false },
                                )
                            }
                        }
                    }
                    FormField(
                        value = query,
                        onValueChange = { query = it },
                        label = stringResource(R.string.patients_search_placeholder),
                        helper = stringResource(R.string.patients_search_hint),
                        leading = { Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.a11y_search)) },
                        trailing = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear_search))
                                }
                            }
                        } else {
                            null
                        },
                        imeAction = ImeAction.Search,
                        capitalization = KeyboardCapitalization.None,
                    )
                    ChoiceChips(
                        options = listOf(false to stringResource(R.string.filter_all), true to stringResource(R.string.filter_this_month)),
                        selected = thisMonth,
                        onSelect = { thisMonth = it },
                    )
                }
            }
            if (rows.isEmpty()) {
                item {
                    when {
                        patients.isEmpty() -> EmptyState(
                            title = stringResource(R.string.patients_empty_title),
                            body = stringResource(R.string.patients_empty_body),
                            actionText = stringResource(R.string.action_new_visit),
                            onAction = onNewVisit,
                            modifier = Modifier.readable(),
                        )
                        else -> EmptyState(
                            title = stringResource(R.string.patients_none_title),
                            body = stringResource(R.string.patients_none_body, query),
                            actionText = stringResource(R.string.action_clear_search),
                            onAction = {
                                query = ""
                                thisMonth = false
                            },
                            modifier = Modifier.readable(),
                        )
                    }
                }
            } else {
                items(rows, key = { it.patient.id }) { item ->
                    val meta = when {
                        item.next != null -> stringResource(R.string.patient_row_meta_next, Fmt.date(item.next.scheduledAt), item.patient.addressArea)
                        item.last != null -> stringResource(R.string.patient_row_meta, Fmt.date(item.last.scheduledAt), item.patient.addressArea)
                        else -> null
                    }
                    Box(Modifier.readable()) {
                        PatientRow(
                            patient = item.patient,
                            meta = meta,
                            onClick = { onOpenPatient(item.patient.id) },
                            trailing = if (item.due > 0) {
                                { StatusChip(stringResource(R.string.chip_amount_due, Fmt.rupees(item.due)), StatusTone.Warning) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

private class PatientListItem(val patient: Patient, val last: Visit?, val next: Visit?, val due: Int)

@Composable
fun PatientRecordScreen(
    patientId: String,
    onBack: () -> Unit,
    onOpenVisit: (String) -> Unit,
    onNewVisit: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCollect: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val patients by Repo.patients.collectAsState()
    val allVisits by Repo.visits.collectAsState()
    val payments by Repo.payments.collectAsState()
    val patient = patients[patientId]
    if (patient == null) {
        Scaffold(topBar = { AppTopBar("", onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val visits = remember(allVisits, patientId) { visitsOfPatient(patientId, allVisits.values) }
    val patientPayments = remember(payments, patientId) { payments.values.filter { it.patientId == patientId }.sortedByDescending { it.createdAt } }
    var tab by remember { mutableStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    val now = Instant.now()
    val last = visits.firstOrNull { !it.scheduledAt.isAfter(now) && it.status != VisitStatus.Cancelled }
    val next = visits.lastOrNull { it.scheduledAt.isAfter(now) && it.isOpen }
    val summary = when {
        next != null -> context.resources.getQuantityString(R.plurals.record_visits_summary_next, visits.size, visits.size, Fmt.date(next.scheduledAt))
        last != null -> context.resources.getQuantityString(R.plurals.record_visits_summary, visits.size, visits.size, Fmt.date(last.scheduledAt))
        else -> stringResource(R.string.record_visits_empty)
    }
    val identity = listOfNotNull(
        patient.age?.let { age ->
            val gender = patient.gender?.let { stringResource(it.label) }.orEmpty()
            context.resources.getQuantityString(R.plurals.record_meta, age, age, gender).trimEnd(' ', '·')
        } ?: patient.gender?.let { stringResource(it.label) },
        Fmt.mobile(patient.mobile),
    ).joinToString(" · ")

    Scaffold(
        topBar = {
            AppTopBar(patient.fullName, onBack = onBack) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.a11y_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_edit_details)) },
                            onClick = { menuOpen = false; onEdit(patient.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete_patient), color = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; askDelete = true },
                        )
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNewVisit(patient.id) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_new_visit)) },
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.readable(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PatientAvatar(patient, 72.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(identity, style = MaterialTheme.typography.bodyLarge)
                            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconTextButton(stringResource(R.string.action_call), Icons.Filled.Call, onClick = { Intents.call(context, patient.mobile) }, modifier = Modifier.weight(1f))
                        IconTextButton(stringResource(R.string.action_directions), Icons.Filled.Place, onClick = {
                            Intents.directions(context, patient.latitude, patient.longitude, patient.addressLine())
                        }, modifier = Modifier.weight(1f))
                    }
                    val tabLabels = listOf(R.string.tab_details, R.string.tab_medical, R.string.tab_visits, R.string.tab_payments)
                    ChoiceChips(
                        options = tabLabels.indices.map { i -> i to stringResource(tabLabels[i]) },
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
            }
            when (tab) {
                0 -> item {
                    Column(Modifier.readable()) {
                        DetailRow(stringResource(R.string.label_mobile), "+91 " + Fmt.mobile(patient.mobile))
                        DetailRow(stringResource(R.string.label_address), patient.addressLine())
                        DetailRow(stringResource(R.string.label_landmark), patient.landmark)
                        DetailRow(stringResource(R.string.label_location), stringResource(if (patient.hasPin) R.string.pin_status_set else R.string.pin_status_missing))
                        DetailRow(stringResource(R.string.label_first_visit), visits.lastOrNull()?.let { Fmt.date(it.scheduledAt) })
                        DetailRow(stringResource(R.string.label_notes), patient.notes)
                    }
                }
                1 -> item {
                    Column(Modifier.readable()) {
                        DetailRow(stringResource(R.string.label_chief_complaint), patient.chiefComplaint)
                        DetailRow(stringResource(R.string.label_diagnosis), patient.diagnosis)
                        DetailRow(stringResource(R.string.label_medical_history), patient.medicalHistory)
                        DetailRow(stringResource(R.string.label_medications), patient.medications)
                        DetailRow(stringResource(R.string.label_allergies), patient.allergies)
                        DetailRow(stringResource(R.string.label_precautions), patient.precautions)
                    }
                }
                2 -> {
                    if (visits.isEmpty()) {
                        item { EmptyState(stringResource(R.string.record_visits_empty), stringResource(R.string.home_empty_first_body), Modifier.readable()) }
                    } else {
                        items(visits, key = { it.id }) { v ->
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.readable(),
                            ) {
                                Column(Modifier.fillMaxWidth().clickable { onOpenVisit(v.id) }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        stringResource(
                                            R.string.record_visit_meta,
                                            Fmt.date(v.scheduledAt) + ", " + Fmt.time(v.scheduledAt),
                                            v.durationMin,
                                            stringResource(v.status.label),
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    if (!v.procedures.isNullOrBlank()) {
                                        Text(stringResource(R.string.record_visit_procedures, v.procedures), style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (!v.notes.isNullOrBlank()) {
                                        Text(v.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (patientPayments.isEmpty()) {
                        item { EmptyState(stringResource(R.string.record_pay_empty_title), stringResource(R.string.record_pay_empty_body), Modifier.readable()) }
                    } else {
                        items(patientPayments, key = { it.id }) { p ->
                            val visitDate = Repo.visit(p.visitId)?.scheduledAt ?: p.createdAt
                            Box(Modifier.readable()) {
                                when (p.status) {
                                    PayStatus.Paid -> SettingRow(
                                        title = stringResource(
                                            R.string.record_pay_row,
                                            Fmt.rupees(p.amount),
                                            stringResource(p.method?.label ?: R.string.method_cash),
                                            Fmt.date(p.receivedAt ?: visitDate),
                                        ),
                                        trailing = { StatusChip(stringResource(R.string.pay_status_paid), StatusTone.Success) },
                                    )
                                    PayStatus.NoFee -> SettingRow(
                                        title = stringResource(R.string.pay_status_no_fee) + " · " + Fmt.date(visitDate),
                                    )
                                    PayStatus.Due -> SettingRow(
                                        title = stringResource(R.string.record_pay_row_due, Fmt.rupees(p.amount), Fmt.date(visitDate)),
                                        onClick = { onCollect(p.visitId) },
                                        trailing = { TextButton(onClick = { onCollect(p.visitId) }) { Text(stringResource(R.string.action_collect_payment)) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (askDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_patient_title, patient.fullName),
            body = context.resources.getQuantityString(R.plurals.delete_patient_body, visits.size, visits.size),
            confirmText = stringResource(R.string.action_delete_patient),
            dismissText = stringResource(R.string.action_keep_patient),
            onConfirm = {
                askDelete = false
                scope.launch {
                    try {
                        Repo.deletePatient(patient)
                        Snack.show(context.getString(R.string.patient_deleted))
                        onBack()
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        Snack.show(context.getString(t.failure().messageRes()))
                    }
                }
            },
            onDismiss = { askDelete = false },
            destructive = true,
        )
    }
}

@Composable
fun EditPatientScreen(patientId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val patient = Repo.patients.collectAsState().value[patientId]
    if (patient == null) {
        Scaffold(topBar = { AppTopBar("", onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    var draft by remember(patientId) { mutableStateOf(patient.toDraft()) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var removePhoto by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var showPhotoDialog by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    val photoBitmap = remember(photo) { photo?.asImageBitmap() }

    var locateRequest by remember { mutableStateOf(0) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) locateRequest += 1
    }
    LaunchedEffect(locateRequest) {
        if (locateRequest == 0) return@LaunchedEffect
        locating = true
        val loc = Loc.current(context)
        if (loc == null) {
            errors = errors + ("location" to context.getString(if (!Loc.isEnabled(context)) R.string.error_location_off else R.string.error_location_fix))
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
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            photo = bmp
            removePhoto = false
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                photo = withContext(Dispatchers.IO) { Img.decode(context, uri) } ?: photo
                removePhoto = false
            }
        }
    }

    fun save() {
        if (saving) return
        errors = validatePatient(context, draft) + validateMedical(context, draft)
        if (errors.isNotEmpty()) return
        saving = true
        formError = null
        scope.launch {
            try {
                var d = draft
                if (d.latitude == null || d.longitude == null) {
                    val query = listOf(d.addressArea, d.city, d.pinCode).filter { it.isNotBlank() }.joinToString(", ")
                    Loc.geocode(context, query)?.let { (lat, lng) -> d = d.copy(latitude = lat, longitude = lng) }
                }
                var updated = Repo.updatePatient(patient.id, d)
                val newPhoto = photo
                if (newPhoto != null) updated = Repo.setPhoto(updated, newPhoto)
                else if (removePhoto) Repo.removePhoto(updated)
                Snack.show(context.getString(R.string.patient_updated))
                onBack()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(t.failure().messageRes())
            } finally {
                saving = false
            }
        }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.menu_edit_details), onBack = onBack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PatientIdentityFields(
                    draft = draft,
                    onChange = { draft = it; errors = emptyMap() },
                    errors = errors,
                    photo = photoBitmap,
                    onPhotoClick = { showPhotoDialog = true },
                    locating = locating,
                    onUseLocation = {
                        if (Loc.hasPermission(context)) locateRequest += 1 else locationPermission.launch(Loc.permissions)
                    },
                    existingPatient = if (removePhoto) null else patient,
                )
                SectionHeading(stringResource(R.string.tab_medical))
                PatientMedicalFields(draft = draft, onChange = { draft = it; errors = emptyMap() }, errors = errors)
                MedicalField(draft.notes, { draft = draft.copy(notes = it) }, stringResource(R.string.label_notes))
                formError?.let { ErrorText(it) }
                PrimaryButton(text = stringResource(R.string.action_save), onClick = { save() }, loading = saving)
                Spacer(Modifier.height(16.dp).navigationBarsPadding())
            }
        }
    }

    if (showPhotoDialog) {
        PhotoDialog(
            hasPhoto = photo != null || (patient.photoPath != null && !removePhoto),
            onTake = {
                showPhotoDialog = false
                runCatching { takePhoto.launch(null) }
            },
            onChoose = {
                showPhotoDialog = false
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRemove = {
                showPhotoDialog = false
                photo = null
                removePhoto = true
            },
            onDismiss = { showPhotoDialog = false },
        )
    }
}
