@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

// Visit Details (check in, procedures, complete) and Collect Payment (UPI QR or cash).

@Composable
fun VisitDetailsScreen(
    visitId: String,
    onBack: () -> Unit,
    onCollect: (String) -> Unit,
    onOpenPatient: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visits by Repo.visits.collectAsState()
    val patients by Repo.patients.collectAsState()
    val payments by Repo.payments.collectAsState()
    val visit = visits[visitId]
    if (visit == null) {
        Scaffold(topBar = { AppTopBar("", onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val patient = patients[visit.patientId]
    val payment = payments[visit.id]

    var procedures by remember(visit.id) { mutableStateOf(visit.procedures.orEmpty()) }
    var notes by remember(visit.id) { mutableStateOf(visit.notes.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var askNoProcedures by remember { mutableStateOf(false) }
    var askCancel by remember { mutableStateOf(false) }
    var rescheduleStep by remember { mutableStateOf(0) } // 0 none, 1 date, 2 time
    var newDate by remember { mutableStateOf(LocalDate.now(Fmt.zone)) }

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
            AppTopBar(patient?.fullName.orEmpty(), onBack = onBack) {
                if (visit.isOpen) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.a11y_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_reschedule)) },
                                onClick = {
                                    menuOpen = false
                                    newDate = Fmt.localDate(visit.scheduledAt)
                                    rescheduleStep = 1
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_cancel_visit)) },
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
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { patient?.let { onOpenPatient(it.id) } },
                ) {
                    PatientAvatar(patient, 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.visit_detail_meta, Fmt.date(visit.scheduledAt), Fmt.time(visit.scheduledAt), visit.durationMin),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(Fmt.rupees(visit.fee), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val statusText = stringResource(visit.status.label)
                    val a11y = stringResource(R.string.a11y_status, statusText)
                    StatusChip(statusText, visit.status.tone, Modifier.semantics { contentDescription = a11y })
                }

                if (patient != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconTextButton(stringResource(R.string.action_directions), Icons.Filled.Place, onClick = {
                            Intents.directions(context, lat, lng, patient.addressLine())
                        }, modifier = Modifier.weight(1f))
                        IconTextButton(stringResource(R.string.action_call), Icons.Filled.Call, onClick = {
                            Intents.call(context, patient.mobile)
                        }, modifier = Modifier.weight(1f))
                    }
                    DetailRow(stringResource(R.string.label_address), patient.addressLine())
                    if (!patient.precautions.isNullOrBlank()) {
                        InfoBanner(stringResource(R.string.label_precautions) + ": " + patient.precautions, tone = StatusTone.Danger)
                    }
                    if (!patient.allergies.isNullOrBlank()) {
                        InfoBanner(stringResource(R.string.label_allergies) + ": " + patient.allergies, tone = StatusTone.Danger)
                    }
                }

                // Check-in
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
                        )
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
                            tone = StatusTone.Active,
                        )
                    }
                    VisitStatus.Completed -> {
                        Text(
                            stringResource(R.string.visit_completed_at, Fmt.time(visit.completedAt ?: visit.scheduledAt)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    VisitStatus.Cancelled -> {
                        InfoBanner(stringResource(R.string.visit_cancelled), tone = StatusTone.Muted)
                    }
                }

                // Payment summary for completed visits
                if (visit.status == VisitStatus.Completed) {
                    val paid = payment?.takeIf { it.status == PayStatus.Paid }
                    when {
                        paid != null -> InfoBanner(
                            text = stringResource(
                                R.string.visit_payment_paid,
                                Fmt.rupees(paid.amount),
                                stringResource(paid.method?.label ?: R.string.method_cash),
                                Fmt.time(paid.receivedAt ?: Instant.now()),
                            ),
                            tone = StatusTone.Success,
                        )
                        payment?.status == PayStatus.NoFee || visit.fee == 0 -> InfoBanner(stringResource(R.string.pay_status_no_fee), tone = StatusTone.Neutral)
                        else -> {
                            InfoBanner(
                                text = stringResource(R.string.visit_payment_due, Fmt.rupees(payment?.amount ?: visit.fee)),
                                tone = StatusTone.Warning,
                            )
                            PrimaryButton(text = stringResource(R.string.action_collect_payment), onClick = { onCollect(visit.id) })
                        }
                    }
                }

                // Treatment notes
                if (visit.status != VisitStatus.Cancelled) {
                    SectionHeading(stringResource(R.string.label_procedures))
                    MedicalField(
                        value = procedures,
                        onValueChange = { procedures = it },
                        label = stringResource(R.string.label_procedures),
                        helper = stringResource(R.string.helper_procedures),
                    )
                    MedicalField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = stringResource(R.string.label_notes),
                        helper = stringResource(R.string.helper_visit_notes),
                    )
                    if (visit.isOpen) {
                        PrimaryButton(
                            text = stringResource(R.string.action_complete_visit),
                            onClick = { if (procedures.isBlank()) askNoProcedures = true else complete() },
                            loading = busy,
                        )
                    } else if (procedures != visit.procedures.orEmpty() || notes != visit.notes.orEmpty()) {
                        PrimaryButton(
                            text = stringResource(R.string.action_save),
                            onClick = {
                                act {
                                    Repo.saveVisitNotes(visit, procedures, notes)
                                    Snack.show(context.getString(R.string.patient_updated))
                                }
                            },
                            loading = busy,
                        )
                    }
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
    if (rescheduleStep == 1) {
        PickDateDialog(
            initial = newDate,
            onPick = { picked ->
                newDate = picked
                rescheduleStep = 2
            },
            onDismiss = { if (rescheduleStep == 1) rescheduleStep = 0 },
        )
    }
    if (rescheduleStep == 2) {
        PickTimeDialog(
            initial = visit.scheduledAt.atZone(Fmt.zone).toLocalTime(),
            onPick = { t: LocalTime ->
                val at = newDate.atTime(t).atZone(Fmt.zone).toInstant()
                act {
                    Repo.reschedule(visit, at)
                    Snack.show(context.getString(R.string.visit_rescheduled, Fmt.date(at), Fmt.time(at)))
                }
            },
            onDismiss = { rescheduleStep = 0 },
        )
    }
}

@Composable
fun CollectPaymentScreen(visitId: String, onBack: () -> Unit, onDone: () -> Unit, onAddUpi: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by Repo.profile.collectAsState()
    val visit = Repo.visits.collectAsState().value[visitId]
    if (visit == null) {
        Scaffold(topBar = { AppTopBar(stringResource(R.string.pay_title), onBack = onBack) }) { p -> LoadingBox(Modifier.padding(p)) }
        return
    }
    val patient = Repo.patient(visit.patientId)
    val existing = Repo.paymentFor(visit.id)
    var amountText by remember(visit.id) { mutableStateOf((existing?.amount ?: visit.fee).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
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
            error = context.getString(R.string.error_amount)
            return
        }
        busy = true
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
                error = context.getString(t.failure().messageRes())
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
                modifier = Modifier.readable().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.pay_context, patient?.fullName.orEmpty(), Fmt.date(visit.scheduledAt)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                FormField(
                    value = amountText,
                    onValueChange = {
                        amountText = Valid.digits(it, 6)
                        error = null
                    },
                    label = stringResource(R.string.label_amount),
                    prefix = stringResource(R.string.prefix_rupee) + " ",
                    helper = stringResource(R.string.helper_amount, Fmt.rupees(visit.fee)),
                    error = error,
                    keyboardType = KeyboardType.Number,
                )

                if (upi == null) {
                    InfoBanner(
                        text = stringResource(R.string.pay_no_upi_title) + ". " + stringResource(R.string.pay_no_upi_body),
                        actionText = stringResource(R.string.action_add_upi),
                        onAction = onAddUpi,
                    )
                } else if (amount > 0) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.pay_qr_heading, Fmt.rupees(amount)), style = MaterialTheme.typography.titleLarge)
                            if (qr != null) {
                                Box(
                                    Modifier
                                        .size(260.dp)
                                        .background(Color.White, MaterialTheme.shapes.medium)
                                        .padding(12.dp),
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
                            Text(
                                stringResource(R.string.pay_qr_payee, payeeName, upi),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(stringResource(R.string.pay_qr_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(
                    stringResource(R.string.pay_check_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                TextButton(onClick = { record(PayStatus.Due, null) }, enabled = !busy) {
                    Text(stringResource(R.string.action_collect_later))
                }
                Spacer(Modifier.height(16.dp).navigationBarsPadding())
            }
        }
    }
}
