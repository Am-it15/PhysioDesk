@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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

/** Pill-shaped search box with a search icon and a clear button. */
@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(AppIcons.Search, contentDescription = stringResource(R.string.a11y_search), modifier = Modifier.size(20.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(AppIcons.Close, contentDescription = stringResource(R.string.action_clear_search), modifier = Modifier.size(20.dp))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(percent = 50),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = scheme.surfaceContainerLowest,
            unfocusedContainerColor = scheme.surfaceContainerLowest,
            unfocusedBorderColor = designColors().chipBorder,
            focusedBorderColor = scheme.primary,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun PatientRow(
    patient: Patient,
    onClick: () -> Unit,
    meta: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PatientAvatar(patient, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(patient.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    meta ?: (Fmt.mobile(patient.mobile) + " · " + patient.addressArea),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
            if (selected) {
                Box(Modifier.padding(start = 8.dp).size(24.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            } else {
                Icon(AppIcons.ChevronRight, contentDescription = null, tint = scheme.outline, modifier = Modifier.padding(start = 4.dp).size(18.dp))
            }
        }
        HorizontalDivider(color = scheme.outlineVariant)
    }
}

@Composable
fun PatientsScreen(onOpenPatient: (String) -> Unit, onNewVisit: () -> Unit, onOpenPayments: () -> Unit) {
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
                PatientListItem(p, last, next, pendingBill(list, payments).amount)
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 132.dp),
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
                        TextButton(onClick = { sortMenu = true }) {
                            Text(stringResource(R.string.action_sort), style = MaterialTheme.typography.labelLarge)
                            Icon(AppIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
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
                SummaryRow(onOpenPayments = onOpenPayments)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchField(value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.patients_search_placeholder))
                    Text(
                        stringResource(R.string.patients_search_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                ChoiceChips(
                    options = listOf(false to stringResource(R.string.filter_all), true to stringResource(R.string.filter_this_month)),
                    selected = thisMonth,
                    onSelect = { thisMonth = it },
                )
            }
        }
        if (rows.isEmpty()) {
            item {
                if (patients.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.patients_empty_title),
                        body = stringResource(R.string.patients_empty_body),
                        actionText = stringResource(R.string.action_new_visit),
                        onAction = onNewVisit,
                        icon = AppIcons.Users,
                        modifier = Modifier.readable(),
                    )
                } else {
                    EmptyState(
                        title = stringResource(R.string.patients_none_title),
                        body = stringResource(R.string.patients_none_body, query),
                        actionText = stringResource(R.string.action_clear_search),
                        onAction = {
                            query = ""
                            thisMonth = false
                        },
                        icon = AppIcons.Search,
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

private class PatientListItem(val patient: Patient, val last: Visit?, val next: Visit?, val due: Int)

@Composable
private fun UnderlineTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            labels.forEachIndexed { i, label ->
                val active = i == selected
                Column(
                    modifier = Modifier.width(IntrinsicSize.Max).clickable(role = Role.Tab, onClick = { onSelect(i) }).padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (active) scheme.primary else scheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(2.dp)).background(if (active) scheme.primary else Color.Transparent))
                }
            }
        }
        HorizontalDivider(color = scheme.outlineVariant)
    }
}

@Composable
fun PatientRecordScreen(
    patientId: String,
    onBack: () -> Unit,
    onOpenVisit: (String) -> Unit,
    onNewVisit: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCollect: (String) -> Unit,
    onCollectAll: (String) -> Unit,
    onReschedule: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val patients by Repo.patients.collectAsState()
    val allVisits by Repo.visits.collectAsState()
    val payments by Repo.payments.collectAsState()
    val patient = patients[patientId]
    if (patient == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.record_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val visits = remember(allVisits, patientId) { visitsOfPatient(patientId, allVisits.values) }
    val patientPayments = remember(payments, patientId) { payments.values.filter { it.patientId == patientId }.sortedByDescending { it.createdAt } }
    val progress = remember(visits) { overallProgress(visits) }
    val bill = remember(visits, payments) { pendingBill(visits, payments) }
    val paid = remember(patientPayments) { patientPayments.filter { it.status == PayStatus.Paid }.sumOf { it.amount } }
    var tab by remember { mutableStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    val identity = listOfNotNull(
        patient.age?.let { age ->
            val gender = patient.gender?.let { stringResource(it.label) }.orEmpty()
            context.resources.getQuantityString(R.plurals.record_meta, age, age, gender).trimEnd(' ', '·')
        } ?: patient.gender?.let { stringResource(it.label) },
        Fmt.mobile(patient.mobile),
    ).joinToString(" · ")

    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.record_title), onBack = onBack) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(AppIcons.More, contentDescription = stringResource(R.string.a11y_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_edit_details)) },
                            onClick = { menuOpen = false; onEdit(patient.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete_patient), color = scheme.error) },
                            onClick = { menuOpen = false; askDelete = true },
                        )
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(Modifier.readable(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PatientAvatar(patient, 72.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(patient.fullName, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Text(identity, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RoundAction(AppIcons.Phone, stringResource(R.string.action_call), onClick = { Intents.call(context, patient.mobile) })
                        RoundAction(AppIcons.Map, stringResource(R.string.action_directions), onClick = {
                            Intents.directions(context, patient.latitude, patient.longitude, patient.addressLine())
                        })
                        RoundAction(AppIcons.Plus, stringResource(R.string.action_new_visit), onClick = { onNewVisit(patient.id) })
                        RoundAction(AppIcons.Calendar, stringResource(R.string.resched_title), onClick = { onReschedule(patient.id) })
                    }
                    Spacer(Modifier.height(14.dp))
                    // This patient's two cards: payment due (tap to collect, amount can be changed)
                    // and visits completed out of all planned, like 3/26.
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val collectAll: () -> Unit = {
                            if (bill.visits > 0) onCollectAll(patient.id) else tab = 3
                        }
                        SummaryCard(
                            icon = AppIcons.Wallet,
                            tone = StatusTone.Warning,
                            label = stringResource(R.string.summary_payment_due),
                            value = Fmt.rupees(bill.amount),
                            caption = if (bill.visits == 0) {
                                stringResource(R.string.summary_all_paid)
                            } else {
                                context.resources.getQuantityString(R.plurals.summary_from_visits, bill.visits, bill.visits)
                            },
                            onClick = collectAll,
                            action = stringResource(if (bill.visits > 0) R.string.action_collect else R.string.action_view_payments),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        SummaryCard(
                            icon = AppIcons.Calendar,
                            tone = StatusTone.Active,
                            label = stringResource(R.string.summary_visits),
                            value = progress.done.toString(),
                            suffix = "/" + progress.total,
                            caption = stringResource(R.string.summary_visits_completed),
                            onClick = { tab = 2 },
                            action = stringResource(R.string.action_view_visits),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    UnderlineTabs(
                        labels = listOf(
                            stringResource(R.string.tab_details),
                            stringResource(R.string.tab_medical),
                            stringResource(R.string.tab_visits),
                            stringResource(R.string.tab_payments),
                        ),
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
                        DetailRow(stringResource(R.string.label_notes), patient.notes, divider = false)
                    }
                }
                1 -> item {
                    AppCard(Modifier.readable()) {
                        Column(Modifier.padding(horizontal = 14.dp)) {
                            DetailRow(stringResource(R.string.label_chief_complaint), patient.chiefComplaint)
                            DetailRow(stringResource(R.string.label_diagnosis), patient.diagnosis)
                            DetailRow(stringResource(R.string.label_medical_history), patient.medicalHistory)
                            DetailRow(stringResource(R.string.label_medications), patient.medications)
                            DetailRow(stringResource(R.string.label_allergies), patient.allergies, valueColor = scheme.error)
                            DetailRow(stringResource(R.string.label_precautions), patient.precautions, divider = false, valueColor = scheme.error)
                        }
                    }
                }
                2 -> {
                    if (visits.isEmpty()) {
                        item { EmptyState(stringResource(R.string.record_visits_empty), stringResource(R.string.home_empty_first_body), Modifier.readable(), icon = AppIcons.Calendar) }
                    } else {
                        items(visits, key = { it.id }) { v -> TimelineVisit(v, onClick = { onOpenVisit(v.id) }) }
                    }
                }
                else -> {
                    if (patientPayments.isEmpty()) {
                        item { EmptyState(stringResource(R.string.record_pay_empty_title), stringResource(R.string.record_pay_empty_body), Modifier.readable(), icon = AppIcons.Wallet) }
                    } else {
                        item {
                            Text(
                                stringResource(R.string.record_total_paid, Fmt.rupees(paid)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.readable().padding(top = 4.dp),
                            )
                        }
                        items(patientPayments, key = { it.id }) { p ->
                            val visitDate = Repo.visit(p.visitId)?.scheduledAt ?: p.createdAt
                            Column(Modifier.readable()) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        when (p.status) {
                                            PayStatus.Paid -> {
                                                Text(Fmt.rupees(p.amount), style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    stringResource(p.method?.label ?: R.string.method_cash) + " · " + Fmt.date(p.receivedAt ?: visitDate),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = scheme.onSurfaceVariant,
                                                )
                                            }
                                            PayStatus.NoFee -> {
                                                Text(stringResource(R.string.pay_status_no_fee), style = MaterialTheme.typography.titleSmall)
                                                Text(Fmt.date(visitDate), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                            }
                                            PayStatus.Due -> {
                                                Text(stringResource(R.string.chip_amount_due, Fmt.rupees(p.amount)), style = MaterialTheme.typography.titleSmall, color = scheme.tertiary)
                                                Text(stringResource(R.string.record_pay_visit_on, Fmt.date(visitDate)), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    when (p.status) {
                                        PayStatus.Paid -> StatusChip(stringResource(R.string.pay_status_paid), StatusTone.Success)
                                        PayStatus.NoFee -> StatusChip(stringResource(R.string.pay_status_no_fee), StatusTone.Neutral)
                                        PayStatus.Due -> TextButton(onClick = { onCollect(p.visitId) }) { Text(stringResource(R.string.action_collect_payment)) }
                                    }
                                }
                                HorizontalDivider(color = scheme.outlineVariant)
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

/** One visit in the record's timeline: dot and line on the left, card on the right. */
@Composable
private fun TimelineVisit(v: Visit, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val d = designColors()
    Row(Modifier.readable().height(IntrinsicSize.Min)) {
        Box(Modifier.width(22.dp).fillMaxHeight()) {
            Box(Modifier.align(Alignment.TopCenter).width(1.dp).fillMaxHeight().background(d.chipSelectedBorder))
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
        Spacer(Modifier.width(8.dp))
        AppCard(Modifier.weight(1f).padding(bottom = 4.dp), onClick = onClick, shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Fmt.date(v.scheduledAt) + ", " + Fmt.time(v.scheduledAt) + " · " + stringResource(R.string.chip_duration, v.durationMin),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f),
                    )
                    StatusChip(stringResource(v.status.label), v.status.tone)
                }
                if (!v.procedures.isNullOrBlank()) {
                    Text(stringResource(R.string.record_visit_procedures, v.procedures), style = MaterialTheme.typography.bodyMedium)
                }
                if (!v.notes.isNullOrBlank()) {
                    Text(v.notes, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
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
        bottomBar = {
            StickyActions {
                PrimaryButton(text = stringResource(R.string.action_save), onClick = { save() }, loading = saving)
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                SectionLabel(stringResource(R.string.tab_medical))
                PatientMedicalFields(draft = draft, onChange = { draft = it; errors = emptyMap() }, errors = errors)
                MedicalField(draft.notes, { draft = draft.copy(notes = it) }, stringResource(R.string.label_notes))
                formError?.let { ErrorText(it) }
                Spacer(Modifier.height(8.dp))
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