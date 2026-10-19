@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

// Visit Details (check in, procedures, complete), Collect Payment (UPI QR or cash) and the Payments tab.

/** "11:50 am" for today, otherwise "Mon, 19 Oct". */
private fun dayOrTime(at: Instant): String =
    if (Fmt.localDate(at) == LocalDate.now(Fmt.zone)) Fmt.time(at) else Fmt.date(at)

@Composable
fun VisitDetailsScreen(
    visitId: String,
    onBack: () -> Unit,
    onCollect: (String) -> Unit,
    onOpenPatient: (String) -> Unit,
    onReschedule: (patientId: String, visitId: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val visits by Repo.visits.collectAsState()
    val patients by Repo.patients.collectAsState()
    val payments by Repo.payments.collectAsState()
    val visit = visits[visitId]
    if (visit == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.visit_details_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val patient = patients[visit.patientId]
    val payment = payments[visit.id]

    var procedures by remember(visit.id) { mutableStateOf(visit.procedures.orEmpty()) }
    var notes by remember(visit.id) { mutableStateOf(visit.notes.orEmpty()) }
    var editingNotes by remember(visit.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var askNoProcedures by remember { mutableStateOf(false) }
    var askCancel by remember { mutableStateOf(false) }

    val lat = visit.latitude ?: patient?.latitude
    val lng = visit.longitude ?: patient?.longitude
    val isToday = Fmt.localDate(visit.scheduledAt) == LocalDate.now(Fmt.zone)
    val canAuto = Prefs.autoCheckIn && lat != null && lng != null && Loc.hasPermission(context)

    // Live auto check-in while this screen is open.
    DisposableEffect(visit.id, visit.status, canAuto, isToday) {
        val stop = if (visit.status == VisitStatus.Scheduled && canAuto && isToday) {
            Loc.watch(context) { location ->
                Repo.scope.launch { autoCheckIn(context, location, listOfNotNull(Repo.visit(visit.id))) }
            }
        } else {
            {}
        }
        onDispose { stop() }
    }

    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Snack.show(context.getString(t.failure().messageRes()))
            } finally {
                busy = false
            }
        }
    }

    fun complete() = act {
        val done = Repo.completeVisit(visit, procedures, notes)
        if (done.fee > 0) onCollect(done.id)
    }

    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.visit_details_title), onBack = onBack) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(AppIcons.More, contentDescription = stringResource(R.string.a11y_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (patient != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_open_record)) },
                                onClick = {
                                    menuOpen = false
                                    onOpenPatient(patient.id)
                                },
                            )
                        }
                        if (visit.status == VisitStatus.Scheduled) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_reschedule)) },
                                onClick = {
                                    menuOpen = false
                                    onReschedule(visit.patientId, visit.id)
                                },
                            )
                        }
                        if (visit.isOpen) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_cancel_visit), color = scheme.error) },
                                onClick = {
                                    menuOpen = false
                                    askCancel = true
                                },
                            )
                        }
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PatientHero(visit = visit, patient = patient, onClick = { patient?.let { onOpenPatient(it.id) } })

                if (patient != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionCard(AppIcons.Map, stringResource(R.string.action_directions), onClick = {
                            Intents.directions(context, lat, lng, patient.addressLine())
                        }, modifier = Modifier.weight(1f))
                        ActionCard(AppIcons.Phone, stringResource(R.string.action_call), onClick = {
                            Intents.call(context, patient.mobile)
                        }, modifier = Modifier.weight(1f))
                    }
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp)) {
                            Eyebrow(stringResource(R.string.label_address), color = scheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Text(patient.addressLine(), style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = { Intents.directions(context, lat, lng, patient.addressLine()) },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(stringResource(R.string.action_open_maps), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (!patient.precautions.isNullOrBlank()) {
                        InfoBanner(
                            text = stringResource(R.string.label_precautions) + ": " + patient.precautions,
                            tone = StatusTone.Danger,
                            icon = AppIcons.Warning,
                        )
                    }
                    if (!patient.allergies.isNullOrBlank()) {
                        InfoBanner(
                            text = stringResource(R.string.label_allergies) + ": " + patient.allergies,
                            tone = StatusTone.Danger,
                            icon = AppIcons.Warning,
                        )
                    }
                }

                when (visit.status) {
                    VisitStatus.Scheduled -> {
                        InfoBanner(
                            text = stringResource(
                                when {
                                    canAuto -> R.string.visit_auto_on
                                    Prefs.autoCheckIn && lat != null -> R.string.visit_auto_paused
                                    else -> R.string.visit_auto_off
                                },
                            ),
                            tone = if (canAuto) StatusTone.Active else StatusTone.Neutral,
                            icon = AppIcons.Pin,
                        )
                        TreatmentFields(procedures, { procedures = it }, notes, { notes = it })
                        PrimaryButton(
                            text = stringResource(R.string.action_check_in),
                            onClick = {
                                act {
                                    val v = Repo.checkIn(visit, auto = false)
                                    Snack.show(context.getString(R.string.visit_checked_in_manual, Fmt.time(v.checkedInAt ?: Instant.now())))
                                }
                            },
                            loading = busy,
                        )
                        SecondaryButton(
                            text = stringResource(R.string.action_complete_visit),
                            onClick = { if (procedures.isBlank()) askNoProcedures = true else complete() },
                            enabled = !busy,
                        )
                    }
                    VisitStatus.CheckedIn -> {
                        val at = visit.checkedInAt ?: visit.scheduledAt
                        InfoBanner(
                            text = stringResource(if (visit.checkInAuto) R.string.visit_checked_in_auto else R.string.visit_checked_in_manual, Fmt.time(at)),
                            actionText = stringResource(R.string.action_undo),
                            onAction = {
                                act {
                                    Repo.undoCheckIn(visit)
                                    Snack.show(context.getString(R.string.check_in_undone))
                                }
                            },
                            tone = StatusTone.Success,
                            icon = AppIcons.Check,
                        )
                        TreatmentFields(procedures, { procedures = it }, notes, { notes = it })
                        PrimaryButton(
                            text = stringResource(R.string.action_complete_visit),
                            onClick = { if (procedures.isBlank()) askNoProcedures = true else complete() },
                            loading = busy,
                        )
                    }
                    VisitStatus.Completed -> {
                        CompletionCard(visit.completedAt ?: visit.scheduledAt)
                        val paid = payment?.takeIf { it.status == PayStatus.Paid }
                        when {
                            paid != null -> InfoBanner(
                                text = stringResource(
                                    R.string.visit_payment_paid,
                                    Fmt.rupees(paid.amount),
                                    stringResource(paid.method?.label ?: R.string.method_cash),
                                    dayOrTime(paid.receivedAt ?: Instant.now()),
                                ),
                                tone = StatusTone.Success,
                                icon = AppIcons.Wallet,
                            )
                            payment?.status == PayStatus.NoFee || visit.fee == 0 ->
                                InfoBanner(stringResource(R.string.pay_status_no_fee), tone = StatusTone.Neutral, icon = AppIcons.Wallet)
                            else -> PaymentDueCard(amount = payment?.amount ?: visit.fee, onCollect = { onCollect(visit.id) })
                        }
                        if (editingNotes) {
                            TreatmentFields(procedures, { procedures = it }, notes, { notes = it })
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SecondaryButton(
                                    text = stringResource(R.string.action_cancel),
                                    onClick = {
                                        procedures = visit.procedures.orEmpty()
                                        notes = visit.notes.orEmpty()
                                        editingNotes = false
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                PrimaryButton(
                                    text = stringResource(R.string.action_save),
                                    onClick = {
                                        act {
                                            Repo.saveVisitNotes(visit, procedures, notes)
                                            editingNotes = false
                                            Snack.show(context.getString(R.string.visit_notes_saved))
                                        }
                                    },
                                    loading = busy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            TreatmentSummary(visit, onEdit = { editingNotes = true })
                        }
                    }
                    VisitStatus.Cancelled -> InfoBanner(stringResource(R.string.visit_cancelled), tone = StatusTone.Muted, icon = AppIcons.Close)
                }
                Spacer(Modifier.height(16.dp).navigationBarsPadding())
            }
        }
    }

    if (askNoProcedures) {
        ConfirmDialog(
            title = stringResource(R.string.noproc_title),
            body = stringResource(R.string.noproc_body),
            confirmText = stringResource(R.string.noproc_complete),
            dismissText = stringResource(R.string.noproc_add),
            onConfirm = {
                askNoProcedures = false
                complete()
            },
            onDismiss = { askNoProcedures = false },
        )
    }
    if (askCancel) {
        ConfirmDialog(
            title = stringResource(R.string.cancel_title),
            body = stringResource(R.string.cancel_body, patient?.fullName.orEmpty()),
            confirmText = stringResource(R.string.action_cancel_visit),
            dismissText = stringResource(R.string.action_keep_visit),
            onConfirm = {
                askCancel = false
                act {
                    Repo.cancelVisit(visit)
                    Snack.show(context.getString(R.string.visit_cancelled))
                }
            },
            onDismiss = { askCancel = false },
            destructive = true,
        )
    }
}

/** White card with the patient, visit time, fee and status. Tap to open the patient record. */
@Composable
private fun PatientHero(visit: Visit, patient: Patient?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AppCard(Modifier.fillMaxWidth(), onClick = onClick, shape = RoundedCornerShape(19.dp)) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            PatientAvatar(patient, 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(patient?.fullName.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.visit_detail_meta, Fmt.date(visit.scheduledAt), Fmt.time(visit.scheduledAt), visit.durationMin),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Fmt.rupees(visit.fee), style = MaterialTheme.typography.titleMedium)
                val statusText = stringResource(visit.status.label)
                val a11y = stringResource(R.string.a11y_status, statusText)
                StatusChip(statusText, visit.status.tone, Modifier.semantics { contentDescription = a11y })
            }
        }
    }
}

/** Procedures and notes, with short-form suggestions. */
@Composable
private fun TreatmentFields(procedures: String, onProcedures: (String) -> Unit, notes: String, onNotes: (String) -> Unit) {
    MedicalField(
        value = procedures,
        onValueChange = onProcedures,
        label = stringResource(R.string.label_procedures),
        placeholder = stringResource(R.string.placeholder_procedures),
        helper = stringResource(R.string.helper_procedures),
    )
    MedicalField(
        value = notes,
        onValueChange = onNotes,
        label = stringResource(R.string.label_notes),
        placeholder = stringResource(R.string.placeholder_visit_notes),
        helper = stringResource(R.string.helper_visit_notes),
    )
}

/** Read-only procedures and notes of a completed visit, with an Edit action. */
@Composable
private fun TreatmentSummary(visit: Visit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow(stringResource(R.string.label_procedures), color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text(stringResource(R.string.action_edit), style = MaterialTheme.typography.labelMedium) }
            }
            val procedures = visit.procedures
            Text(
                if (procedures.isNullOrBlank()) stringResource(R.string.value_not_added) else procedures,
                style = MaterialTheme.typography.bodyMedium,
                color = if (procedures.isNullOrBlank()) scheme.outline else scheme.onSurface,
                modifier = Modifier.padding(end = 10.dp),
            )
            val notes = visit.notes
            if (!notes.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Eyebrow(stringResource(R.string.label_notes), color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 10.dp))
            }
        }
    }
}

@Composable
private fun CompletionCard(at: Instant) {
    val tone = toneColors(StatusTone.Success)
    Surface(color = tone.container, contentColor = tone.content, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF168A5A)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.visit_completed_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.visit_completed_at, dayOrTime(at)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PaymentDueCard(amount: Int, onCollect: () -> Unit) {
    val d = designColors()
    Surface(
        color = d.attentionBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, d.attentionBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Eyebrow(stringResource(R.string.visit_payment_due_label), color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(Fmt.rupees(amount), style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.width(8.dp))
            PrimaryButton(stringResource(R.string.action_collect_payment), onClick = onCollect, compact = true, fillWidth = false)
        }
    }
}

@Composable
fun CollectPaymentScreen(visitId: String, onBack: () -> Unit, onDone: () -> Unit, onAddUpi: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val profile by Repo.profile.collectAsState()
    val visit = Repo.visits.collectAsState().value[visitId]
    if (visit == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.pay_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val patient = Repo.patient(visit.patientId)
    val existing = Repo.paymentFor(visit.id)
    var amountText by remember(visit.id) { mutableStateOf((existing?.amount ?: visit.fee).toString()) }
    var editingAmount by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val amount = amountText.toIntOrNull() ?: 0
    val upi = profile?.upiId
    val payeeName = profile?.fullName.orEmpty()
    val qr = remember(upi, amount, payeeName) {
        if (upi == null || amount <= 0) null
        else Qr.image(Qr.upiUri(upi, payeeName, amount, "PhysioDesk visit " + Fmt.date(visit.scheduledAt)))
    }

    fun record(status: PayStatus, method: PayMethod?) {
        if (busy) return
        if (status == PayStatus.Paid && amount <= 0) {
            amountError = context.getString(R.string.error_amount)
            editingAmount = true
            return
        }
        busy = true
        formError = null
        scope.launch {
            try {
                val p = Repo.recordPayment(visit, if (status == PayStatus.Due) maxOf(amount, 0) else amount, status, method)
                if (status == PayStatus.Paid) {
                    Snack.show(
                        message = context.getString(R.string.pay_received, Fmt.rupees(p.amount), patient?.fullName.orEmpty()),
                        action = context.getString(R.string.action_undo),
                        onAction = {
                            Repo.scope.launch {
                                runCatching { Repo.recordPayment(visit, p.amount, PayStatus.Due, null) }
                                Snack.show(context.getString(R.string.pay_undone))
                            }
                        },
                    )
                } else {
                    Snack.show(context.getString(R.string.pay_later))
                }
                onDone()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(t.failure().messageRes())
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.pay_title), onBack = onBack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.pay_context, patient?.fullName.orEmpty(), Fmt.date(visit.scheduledAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Amount: shown big, with Change to edit it.
                AppCard(Modifier.fillMaxWidth()) {
                    if (editingAmount) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            FormField(
                                value = amountText,
                                onValueChange = {
                                    amountText = Valid.digits(it, 6)
                                    amountError = null
                                },
                                label = stringResource(R.string.label_amount),
                                prefix = stringResource(R.string.prefix_rupee) + " ",
                                helper = stringResource(R.string.helper_amount, Fmt.rupees(visit.fee)),
                                error = amountError,
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                                onDone = { if (amount > 0) editingAmount = false },
                            )
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Eyebrow(stringResource(R.string.label_amount), color = scheme.onSurfaceVariant)
                                Text(Fmt.rupees(amount), style = MaterialTheme.typography.headlineSmall)
                            }
                            TextButton(onClick = { editingAmount = true }) {
                                Text(stringResource(R.string.action_change), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                if (upi == null) {
                    InfoBanner(
                        text = stringResource(R.string.pay_no_upi_title) + ". " + stringResource(R.string.pay_no_upi_body),
                        actionText = stringResource(R.string.action_add_upi),
                        onAction = onAddUpi,
                        tone = StatusTone.Active,
                        icon = AppIcons.Wallet,
                    )
                } else if (amount > 0) {
                    QrCard(amount = amount, payeeName = payeeName, upi = upi, qr = qr)
                }
                InfoBanner(stringResource(R.string.pay_check_hint), tone = StatusTone.Warning, icon = AppIcons.Warning)
                formError?.let { ErrorText(it, Modifier.fillMaxWidth()) }
                PrimaryButton(
                    text = stringResource(R.string.action_mark_received),
                    onClick = { record(PayStatus.Paid, PayMethod.Upi) },
                    loading = busy,
                )
                SecondaryButton(
                    text = stringResource(R.string.action_paid_cash),
                    onClick = { record(PayStatus.Paid, PayMethod.Cash) },
                    enabled = !busy,
                )
                TextButton(onClick = { record(PayStatus.Due, null) }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_collect_later), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(12.dp).navigationBarsPadding())
            }
        }
    }
}

/**
 * Collect a patient's whole bill from their record. The amount starts at the total of all unpaid visits
 * and can be changed: less keeps the rest due, more is saved on the newest visit (see allocatePayment).
 */
@Composable
fun CollectPatientPaymentScreen(patientId: String, onBack: () -> Unit, onDone: () -> Unit, onAddUpi: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val profile by Repo.profile.collectAsState()
    val patients by Repo.patients.collectAsState()
    val visits by Repo.visits.collectAsState()
    val payments by Repo.payments.collectAsState()
    val patient = patients[patientId]
    if (patient == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.pay_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val due = remember(visits, payments, patientId) { dueVisits(visits.values.filter { it.patientId == patientId }, payments) }
    val total = due.sumOf { it.amount }
    var amountText by remember(patientId) { mutableStateOf(if (total > 0) total.toString() else "") }
    var amountError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var askSettle by remember { mutableStateOf<PayMethod?>(null) }
    val amount = amountText.toIntOrNull() ?: 0
    val upi = profile?.upiId
    val payeeName = profile?.fullName.orEmpty()
    val qr = remember(upi, amount, payeeName) {
        if (upi == null || amount <= 0) null else Qr.image(Qr.upiUri(upi, payeeName, amount, "PhysioDesk " + patient.fullName))
    }
    val amountHelper = when {
        amount <= 0 || amount == total -> stringResource(R.string.pay_clears_bill)
        amount > total -> stringResource(R.string.pay_more_than_bill, Fmt.rupees(amount - total))
        due.size == 1 -> stringResource(R.string.pay_less_than_bill, Fmt.rupees(total))
        else -> stringResource(R.string.pay_stays_due, Fmt.rupees(total - amount))
    }

    fun save(method: PayMethod, parts: List<PayPart>) {
        busy = true
        formError = null
        scope.launch {
            try {
                Repo.collectForPatient(parts, method)
                Snack.show(context.getString(R.string.pay_received, Fmt.rupees(amount), patient.fullName))
                onDone()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(t.failure().messageRes())
            } finally {
                busy = false
            }
        }
    }

    fun collect(method: PayMethod) {
        if (busy) return
        if (amount <= 0) {
            amountError = context.getString(R.string.error_amount)
            return
        }
        val parts = allocatePayment(due, amount)
        if (parts == null) askSettle = method else save(method, parts)
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.pay_title), onBack = onBack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PatientAvatar(patient, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(patient.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            context.resources.getQuantityString(R.plurals.pay_unpaid_count, due.size, due.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (due.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.pay_nothing_due_title),
                        body = stringResource(R.string.pay_nothing_due_body, patient.fullName),
                        icon = AppIcons.Check,
                    )
                } else {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            FormField(
                                value = amountText,
                                onValueChange = {
                                    amountText = Valid.digits(it, 6)
                                    amountError = null
                                },
                                label = stringResource(R.string.label_amount_received),
                                prefix = stringResource(R.string.prefix_rupee) + " ",
                                helper = amountHelper,
                                error = amountError,
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            )
                        }
                    }
                    // The bill: each unpaid visit, oldest first, and the total.
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Eyebrow(stringResource(R.string.pay_unpaid_visits), color = scheme.onSurfaceVariant)
                            due.forEach { d ->
                                Row {
                                    Text(
                                        Fmt.date(d.visit.scheduledAt) + " · " + Fmt.time(d.visit.scheduledAt),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(Fmt.rupees(d.amount), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            HorizontalDivider(color = scheme.outlineVariant)
                            Row {
                                Text(stringResource(R.string.pay_total_bill), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                Text(Fmt.rupees(total), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (upi == null) {
                        InfoBanner(
                            text = stringResource(R.string.pay_no_upi_title) + ". " + stringResource(R.string.pay_no_upi_body),
                            actionText = stringResource(R.string.action_add_upi),
                            onAction = onAddUpi,
                            tone = StatusTone.Active,
                            icon = AppIcons.Wallet,
                        )
                    } else if (amount > 0) {
                        QrCard(amount = amount, payeeName = payeeName, upi = upi, qr = qr)
                    }
                    InfoBanner(stringResource(R.string.pay_check_hint), tone = StatusTone.Warning, icon = AppIcons.Warning)
                    formError?.let { ErrorText(it, Modifier.fillMaxWidth()) }
                    PrimaryButton(
                        text = stringResource(R.string.action_mark_received),
                        onClick = { collect(PayMethod.Upi) },
                        loading = busy,
                    )
                    SecondaryButton(
                        text = stringResource(R.string.action_paid_cash),
                        onClick = { collect(PayMethod.Cash) },
                        enabled = !busy,
                    )
                }
                Spacer(Modifier.height(12.dp).navigationBarsPadding())
            }
        }
    }

    askSettle?.let { method ->
        ConfirmDialog(
            title = stringResource(R.string.settle_title, Fmt.rupees(amount)),
            body = stringResource(R.string.settle_body, Fmt.rupees(total)),
            confirmText = stringResource(R.string.action_save_amount, Fmt.rupees(amount)),
            dismissText = stringResource(R.string.action_change_amount),
            onConfirm = {
                askSettle = null
                save(method, listOf(PayPart(due[0].visit, amount, paid = true)))
            },
            onDismiss = { askSettle = null },
        )
    }
}

/** "Scan to pay ₹600" card with the UPI QR code on a white square (scannable in dark mode too). */
@Composable
private fun QrCard(amount: Int, payeeName: String, upi: String, qr: ImageBitmap?) {
    val scheme = MaterialTheme.colorScheme
    AppCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.pay_qr_heading, Fmt.rupees(amount)), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(stringResource(R.string.pay_qr_hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            if (qr != null) {
                Box(
                    Modifier
                        .size(220.dp)
                        .border(1.dp, Color(0xFFE6E6E6), RoundedCornerShape(12.dp))
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                ) {
                    Image(
                        bitmap = qr,
                        contentDescription = stringResource(R.string.a11y_pay_qr, Fmt.rupees(amount), payeeName),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                ErrorText(stringResource(R.string.error_qr))
            }
            Spacer(Modifier.height(12.dp))
            Text(payeeName, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(upi, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------
// Payments tab: this month's income, visits still to collect, recent payments
// ---------------------------------------------------------------------------

@Composable
fun PaymentsScreen(onCollect: (String) -> Unit, onOpenVisit: (String) -> Unit) {
    val context = LocalContext.current
    val visits by Repo.visits.collectAsState()
    val patients by Repo.patients.collectAsState()
    val payments by Repo.payments.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Repo.sync() }

    val today = LocalDate.now(Fmt.zone)
    val bill = remember(visits, payments) { pendingBill(visits.values, payments) }
    val due = remember(visits, payments) {
        visits.values
            .filter { v -> v.status == VisitStatus.Completed && v.fee > 0 && (payments[v.id]?.status ?: PayStatus.Due) == PayStatus.Due }
            .sortedBy { it.scheduledAt }
    }
    val paid = remember(payments) {
        payments.values.filter { it.status == PayStatus.Paid }.sortedByDescending { it.receivedAt ?: it.createdAt }
    }
    val collected = remember(paid, today) {
        paid.filter {
            val d = Fmt.localDate(it.receivedAt ?: it.createdAt)
            d.year == today.year && d.month == today.month
        }.sumOf { it.amount }
    }
    val fraction = if (collected + bill.amount == 0) 0f else collected.toFloat() / (collected + bill.amount)
    val monthName = today.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    val shownPaid = if (showAll) paid else paid.take(6)

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 132.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Column(Modifier.readable().padding(bottom = 12.dp)) {
                Text(stringResource(R.string.payments_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.payments_overview, monthName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            IncomeCard(
                collected = collected,
                pendingText = if (bill.visits == 0) {
                    stringResource(R.string.payments_nothing_pending)
                } else {
                    context.resources.getQuantityString(R.plurals.payments_pending_from, bill.visits, Fmt.rupees(bill.amount), bill.visits)
                },
                fraction = fraction,
            )
        }
        item {
            Row(Modifier.readable().padding(top = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.payments_needs_collection), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (bill.amount > 0) StatusChip(stringResource(R.string.chip_amount_due, Fmt.rupees(bill.amount)), StatusTone.Warning)
            }
        }
        if (due.isEmpty()) {
            item {
                InfoBanner(stringResource(R.string.payments_all_collected), tone = StatusTone.Success, icon = AppIcons.Check, modifier = Modifier.readable())
            }
        } else {
            items(due, key = { "d" + it.id }) { v ->
                val patient = patients[v.patientId]
                MoneyRow(
                    leading = { PatientAvatar(patient, 44.dp) },
                    title = patient?.fullName.orEmpty(),
                    subtitle = Fmt.date(v.scheduledAt) + " · " + Fmt.rupees(payments[v.id]?.amount ?: v.fee),
                    onClick = { onOpenVisit(v.id) },
                    trailing = {
                        TextButton(onClick = { onCollect(v.id) }) {
                            Text(stringResource(R.string.action_collect), style = MaterialTheme.typography.labelLarge)
                        }
                    },
                )
            }
        }
        item {
            SectionHeader(
                title = stringResource(R.string.payments_recent),
                modifier = Modifier.readable().padding(top = 16.dp),
                actionText = if (!showAll && paid.size > shownPaid.size) stringResource(R.string.action_view_all) else null,
                onAction = { showAll = true },
            )
        }
        if (paid.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.record_pay_empty_title),
                    body = stringResource(R.string.record_pay_empty_body),
                    icon = AppIcons.Wallet,
                    modifier = Modifier.readable(),
                )
            }
        } else {
            items(shownPaid, key = { "p" + it.id }) { p ->
                val patient = patients[p.patientId]
                MoneyRow(
                    leading = { MoneyIcon() },
                    title = Fmt.rupees(p.amount) + " · " + patient?.fullName.orEmpty(),
                    subtitle = stringResource(p.method?.label ?: R.string.method_cash) + " · " + Fmt.date(p.receivedAt ?: p.createdAt),
                    onClick = { onOpenVisit(p.visitId) },
                    trailing = { StatusChip(stringResource(R.string.pay_status_paid), StatusTone.Success) },
                )
            }
        }
    }
}

/** Blue gradient card: money collected this month, what's pending, and a progress bar. */
@Composable
private fun IncomeCard(collected: Int, pendingText: String, fraction: Float) {
    val shape = RoundedCornerShape(20.dp)
    val blue = Color(0xFF3A64F2)
    Box(
        Modifier
            .readable()
            .shadow(12.dp, shape, ambientColor = blue, spotColor = blue)
            .clip(shape)
            .background(Brush.linearGradient(listOf(blue, Color(0xFF5178F5))))
            .padding(18.dp),
    ) {
        Column {
            Text(
                stringResource(R.string.payments_collected_month).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(4.dp))
            Text(Fmt.rupees(collected), style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text(pendingText, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Color.White))
            }
        }
    }
}

/** Green circle with a rupee sign, for paid rows. */
@Composable
private fun MoneyIcon() {
    val tone = toneColors(StatusTone.Success)
    Box(Modifier.size(44.dp).clip(CircleShape).background(tone.container), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.prefix_rupee), color = tone.content, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MoneyRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.readable()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        HorizontalDivider(color = scheme.outlineVariant)
    }
}

// ---------------------------------------------------------------------------
// Reschedule: move one visit, or several visits by the same number of days
// ---------------------------------------------------------------------------

private enum class MovePick { Later, All }

/**
 * Reschedule a patient's scheduled visits.
 * Single day: pick one visit (today's by default) and move it to a new date and/or time.
 * Multiple days: tick several visits; the first moves to the new date and the others move by the
 * same number of days. A new time can be set for all of them.
 */
@Composable
fun RescheduleScreen(patientId: String, visitId: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val patients by Repo.patients.collectAsState()
    val visits by Repo.visits.collectAsState()
    val patient = patients[patientId]
    if (patient == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.resched_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    // Only scheduled visits can move (not checked in, completed or cancelled). Oldest first.
    val open = remember(visits, patientId) {
        visits.values.filter { it.patientId == patientId && it.status == VisitStatus.Scheduled }.sortedBy { it.scheduledAt }
    }
    val today = LocalDate.now(Fmt.zone)
    val todayStart = today.atStartOfDay(Fmt.zone).toInstant()
    val anchor = open.firstOrNull { it.id == visitId }
    // Single day starts on the visit you came from, else today's visit, else the next one.
    val defaultOne = anchor
        ?: open.firstOrNull { Fmt.localDate(it.scheduledAt) == today }
        ?: open.firstOrNull { !it.scheduledAt.isBefore(todayStart) }
        ?: open.firstOrNull()
    val fromToday = open.filter { !it.scheduledAt.isBefore(todayStart) }.map { it.id }.toSet()
    val laterIds = anchor?.let { a -> open.filter { !it.scheduledAt.isBefore(a.scheduledAt) }.map { it.id }.toSet() } ?: fromToday
    val allIds = open.map { it.id }.toSet()

    var multi by remember { mutableStateOf(false) }
    var selected by remember(patientId) { mutableStateOf(setOfNotNull(defaultOne?.id)) }
    var newDate by remember { mutableStateOf<LocalDate?>(null) } // null: the day after the first visit
    var newTime by remember { mutableStateOf<LocalTime?>(null) } // null: keep each visit's time
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val chosen = open.filter { it.id in selected }
    val firstDate = chosen.firstOrNull()?.let { Fmt.localDate(it.scheduledAt) }
    // Default: the day after the first chosen visit (or tomorrow, for a visit that was missed).
    val targetDate = newDate ?: firstDate?.plusDays(1)?.let { if (it.isBefore(today)) today.plusDays(1) else it }
    val shift = if (firstDate != null && targetDate != null) java.time.temporal.ChronoUnit.DAYS.between(firstDate, targetDate) else 0L
    val changes = remember(chosen, shift, newTime) {
        chosen.map { v ->
            val local = v.scheduledAt.atZone(Fmt.zone)
            v to local.toLocalDate().plusDays(shift).atTime(newTime ?: local.toLocalTime()).atZone(Fmt.zone).toInstant()
        }
    }
    val intoPast = changes.any { (_, at) -> at.isBefore(Instant.now()) }
    val nothingChanges = changes.all { (v, at) -> v.scheduledAt == at }
    val pick = when {
        laterIds.isNotEmpty() && selected == laterIds -> MovePick.Later
        selected == allIds -> MovePick.All
        else -> null
    }

    fun save() {
        if (busy || changes.isEmpty() || intoPast || nothingChanges) return
        busy = true
        formError = null
        scope.launch {
            try {
                Repo.rescheduleMany(changes)
                val (_, at) = changes.first()
                Snack.show(
                    if (changes.size == 1) context.getString(R.string.visit_rescheduled, Fmt.date(at), Fmt.time(at))
                    else context.resources.getQuantityString(R.plurals.visits_rescheduled, changes.size, changes.size),
                )
                onDone()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                formError = context.getString(t.failure().messageRes())
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.resched_title), onBack = onBack) },
        bottomBar = {
            if (open.isNotEmpty()) {
                StickyActions {
                    PrimaryButton(
                        text = if (changes.size > 1) {
                            context.resources.getQuantityString(R.plurals.action_move_visits, changes.size, changes.size)
                        } else {
                            stringResource(R.string.action_reschedule_visit)
                        },
                        onClick = { save() },
                        enabled = changes.isNotEmpty() && !intoPast && !nothingChanges,
                        loading = busy,
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PatientAvatar(patient, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(patient.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            context.resources.getQuantityString(R.plurals.resched_open_count, open.size, open.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (open.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.resched_none_title),
                        body = stringResource(R.string.resched_none_body),
                        icon = AppIcons.Calendar,
                    )
                } else {
                    // Single day or multiple days
                    ChipGrid(
                        options = listOf(false to stringResource(R.string.resched_single), true to stringResource(R.string.resched_multiple)),
                        selected = multi,
                        onSelect = { m ->
                            if (m != multi) {
                                multi = m
                                selected = if (m) {
                                    laterIds.ifEmpty { allIds }
                                } else {
                                    setOfNotNull(open.firstOrNull { it.id in selected }?.id ?: defaultOne?.id)
                                }
                                newDate = null
                            }
                        },
                        columns = 2,
                    )

                    LabeledGroup(
                        stringResource(if (multi) R.string.resched_visits else R.string.resched_visit),
                        helper = stringResource(if (multi) R.string.resched_visits_helper else R.string.resched_visit_helper),
                    ) {
                        if (multi) {
                            ChoiceChips(
                                options = listOfNotNull(
                                    if (laterIds.isNotEmpty()) {
                                        MovePick.Later to stringResource(if (anchor != null) R.string.resched_later else R.string.resched_from_today)
                                    } else {
                                        null
                                    },
                                    MovePick.All to stringResource(R.string.resched_all),
                                ),
                                selected = pick,
                                onSelect = { p ->
                                    selected = if (p == MovePick.Later) laterIds else allIds
                                    newDate = null
                                },
                            )
                        }
                        AppCard(Modifier.fillMaxWidth()) {
                            Column {
                                open.forEachIndexed { i, v ->
                                    val on = v.id in selected
                                    val pickRow = if (multi) {
                                        Modifier.toggleable(value = on, role = Role.Checkbox, onValueChange = { checked ->
                                            selected = if (checked) selected + v.id else selected - v.id
                                        })
                                    } else {
                                        Modifier.selectable(selected = on, role = Role.RadioButton, onClick = {
                                            selected = setOf(v.id)
                                            newDate = null
                                        })
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().then(pickRow).padding(start = 4.dp, end = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (multi) {
                                            Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(10.dp))
                                        } else {
                                            RadioButton(selected = on, onClick = null, modifier = Modifier.padding(10.dp))
                                        }
                                        Text(
                                            Fmt.date(v.scheduledAt) + " · " + Fmt.time(v.scheduledAt),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        when {
                                            v.id == visitId -> StatusChip(stringResource(R.string.resched_this), StatusTone.Active)
                                            Fmt.localDate(v.scheduledAt) == today -> StatusChip(stringResource(R.string.day_today), StatusTone.Active)
                                            v.scheduledAt.isBefore(todayStart) -> StatusChip(stringResource(R.string.resched_missed), StatusTone.Warning)
                                        }
                                    }
                                    if (i < open.lastIndex) HorizontalDivider(color = scheme.outlineVariant)
                                }
                            }
                        }
                    }

                    if (targetDate != null) {
                        LabeledGroup(
                            stringResource(R.string.resched_new_date),
                            helper = if (chosen.size > 1) stringResource(R.string.resched_new_date_helper) else null,
                        ) {
                            DateField(
                                text = Fmt.date(targetDate),
                                a11y = stringResource(R.string.a11y_new_date, Fmt.date(targetDate)),
                                onClick = { showDate = true },
                            )
                            val quick = listOf(0, 1, 2, 7)
                            ChoiceChips(
                                options = quick.map { days ->
                                    days to when (days) {
                                        0 -> stringResource(R.string.chip_same_day)
                                        7 -> stringResource(R.string.chip_plus_week)
                                        else -> context.resources.getQuantityString(R.plurals.chip_plus_days, days, days)
                                    }
                                },
                                selected = shift.toInt().takeIf { it in quick },
                                onSelect = { days -> newDate = firstDate?.plusDays(days.toLong()) },
                            )
                        }
                    }

                    LabeledGroup(stringResource(R.string.resched_time)) {
                        val picked = newTime
                        ChoiceChips(
                            options = listOf(
                                0 to stringResource(R.string.resched_keep_time),
                                1 to if (picked != null) timeLabel(picked) else stringResource(R.string.resched_change_time),
                            ),
                            selected = if (picked == null) 0 else 1,
                            onSelect = { if (it == 0) newTime = null else showTime = true },
                        )
                    }

                    when {
                        chosen.isEmpty() -> InfoBanner(stringResource(R.string.resched_pick_one), tone = StatusTone.Neutral, icon = AppIcons.Calendar)
                        intoPast -> InfoBanner(stringResource(R.string.resched_past), tone = StatusTone.Warning, icon = AppIcons.Warning)
                        nothingChanges -> InfoBanner(stringResource(R.string.resched_no_change), tone = StatusTone.Neutral, icon = AppIcons.Calendar)
                        changes.size == 1 -> {
                            val (v, at) = changes.first()
                            InfoBanner(
                                stringResource(
                                    R.string.resched_summary_one,
                                    Fmt.date(v.scheduledAt) + ", " + Fmt.time(v.scheduledAt),
                                    Fmt.date(at) + ", " + Fmt.time(at),
                                ),
                                tone = StatusTone.Active,
                                icon = AppIcons.Calendar,
                            )
                        }
                        else -> InfoBanner(
                            context.resources.getQuantityString(
                                R.plurals.resched_summary_many, changes.size, changes.size,
                                Fmt.date(changes.first().second), Fmt.date(changes.last().second),
                            ),
                            tone = StatusTone.Active,
                            icon = AppIcons.Calendar,
                        )
                    }
                    formError?.let { ErrorText(it) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showDate && targetDate != null) {
        PickDateDialog(initial = targetDate, onPick = { picked -> newDate = picked }, onDismiss = { showDate = false })
    }
    if (showTime) {
        val initial = newTime ?: chosen.firstOrNull()?.scheduledAt?.atZone(Fmt.zone)?.toLocalTime() ?: LocalTime.of(9, 0)
        PickTimeDialog(initial = initial, onPick = { picked -> newTime = picked }, onDismiss = { showTime = false })
    }
}