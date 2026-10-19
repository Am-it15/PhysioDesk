@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.Context
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(onNewVisit: () -> Unit, onOpenVisit: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by Repo.profile.collectAsState()
    val visits by Repo.visits.collectAsState()
    val patients by Repo.patients.collectAsState()
    val payments by Repo.payments.collectAsState()
    val offline by Repo.offline.collectAsState()

    var now by remember { mutableStateOf(Instant.now()) }
    val today = Fmt.localDate(now)
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = Instant.now()
        }
    }
    LaunchedEffect(Unit) { Repo.sync() }

    val todays = remember(visits, today) {
        visits.values.filter { Fmt.localDate(it.scheduledAt) == today && it.status != VisitStatus.Cancelled }.sortedBy { it.scheduledAt }
    }
    val upcoming = remember(visits, today) {
        visits.values
            .filter {
                val d = Fmt.localDate(it.scheduledAt)
                d.isAfter(today) && !d.isAfter(today.plusDays(7)) && it.status != VisitStatus.Cancelled
            }
            .sortedBy { it.scheduledAt }
            .groupBy { Fmt.localDate(it.scheduledAt) }
    }
    val attention = remember(visits, payments, today) {
        visits.values.filter { v ->
            val pastOpen = v.isOpen && Fmt.localDate(v.scheduledAt).isBefore(today)
            val pay = payments[v.id]
            val unpaid = v.status == VisitStatus.Completed && v.fee > 0 && (pay == null || pay.status == PayStatus.Due)
            pastOpen || unpaid
        }.sortedByDescending { it.scheduledAt }.take(30)
    }
    val done = todays.count { it.status == VisitStatus.Completed }
    val upNext = todays.firstOrNull { it.isOpen }

    // Auto check-in while the app is open: needs location permission.
    var hasLocation by remember { mutableStateOf(Loc.hasPermission(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result.values.any { it }
    }
    val openToday = todays.filter { it.status == VisitStatus.Scheduled }.map { it.id }
    LaunchedEffect(hasLocation, openToday) {
        if (hasLocation && Prefs.autoCheckIn && openToday.isNotEmpty()) {
            val location = Loc.current(context)
            autoCheckIn(context, location, todays)
        }
    }

    val firstName = Fmt.firstName(profile?.fullName.orEmpty())
    val greetingRes = when (LocalTime.now(Fmt.zone).hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..16 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
    val greeting = stringResource(greetingRes, firstName).trimEnd(',', ' ')
    val summary = if (todays.isEmpty()) {
        stringResource(R.string.home_summary_none)
    } else {
        context.resources.getQuantityString(R.plurals.home_summary_progress, todays.size, done, todays.size)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.readable()) {
                    Text(greeting, style = MaterialTheme.typography.headlineSmall)
                    Text(summary, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (offline) {
                item { InfoBanner(stringResource(R.string.sys_offline), tone = StatusTone.Neutral, modifier = Modifier.readable()) }
            }
            if (!hasLocation && Prefs.autoCheckIn && openToday.isNotEmpty()) {
                item {
                    InfoBanner(
                        text = stringResource(R.string.banner_location_off),
                        actionText = stringResource(R.string.action_turn_on),
                        onAction = { permission.launch(Loc.permissions) },
                        modifier = Modifier.readable(),
                    )
                }
            }
            if (upNext != null) {
                item {
                    UpNextCard(
                        visit = upNext,
                        patient = patients[upNext.patientId],
                        now = now,
                        onOpen = { onOpenVisit(upNext.id) },
                        onCheckIn = {
                            scope.launch {
                                try {
                                    val v = Repo.checkIn(upNext, auto = false)
                                    Snack.show(context.getString(R.string.visit_checked_in_manual, Fmt.time(v.checkedInAt ?: Instant.now())))
                                } catch (t: Throwable) {
                                    if (t is CancellationException) throw t
                                    Snack.show(context.getString(t.failure().messageRes()))
                                }
                            }
                        },
                    )
                }
            }
            if (todays.isNotEmpty() && done == todays.size) {
                item {
                    InfoBanner(
                        text = stringResource(R.string.home_all_done_title) + ". " + stringResource(R.string.home_all_done_body, done),
                        tone = StatusTone.Success,
                        modifier = Modifier.readable(),
                    )
                }
            }
            if (attention.isNotEmpty()) {
                item { SectionHeading(stringResource(R.string.home_section_attention), Modifier.readable()) }
                items(attention, key = { "a" + it.id }) { v ->
                    val pay = payments[v.id]
                    VisitCard(
                        visit = v,
                        patient = patients[v.patientId],
                        showDate = true,
                        onClick = { onOpenVisit(v.id) },
                        chip = {
                            if (v.isOpen) {
                                StatusChip(stringResource(R.string.chip_not_completed), StatusTone.Warning)
                            } else {
                                StatusChip(stringResource(R.string.chip_amount_due, Fmt.rupees(pay?.amount ?: v.fee)), StatusTone.Warning)
                            }
                        },
                    )
                }
            }
            item { SectionHeading(stringResource(R.string.home_section_today), Modifier.readable()) }
            if (todays.isEmpty()) {
                item {
                    if (visits.isEmpty()) {
                        EmptyState(
                            title = stringResource(R.string.home_empty_first_title),
                            body = stringResource(R.string.home_empty_first_body),
                            actionText = stringResource(R.string.action_new_visit),
                            onAction = onNewVisit,
                            modifier = Modifier.readable(),
                        )
                    } else {
                        EmptyState(
                            title = stringResource(R.string.home_summary_none),
                            body = stringResource(R.string.home_empty_today_body),
                            modifier = Modifier.readable(),
                        )
                    }
                }
            } else {
                items(todays, key = { "t" + it.id }) { v ->
                    VisitCard(visit = v, patient = patients[v.patientId], onClick = { onOpenVisit(v.id) }, paid = payments[v.id])
                }
            }
            upcoming.forEach { (date, list) ->
                item(key = "h$date") { SectionHeading(stringResource(R.string.home_section_day, Fmt.date(date)), Modifier.readable()) }
                items(list, key = { "u" + it.id }) { v ->
                    VisitCard(visit = v, patient = patients[v.patientId], onClick = { onOpenVisit(v.id) })
                }
            }
        }
    }
}

/** Checks in at the first scheduled visit within 150 m. Shows a snackbar with Undo. */
suspend fun autoCheckIn(context: Context, location: Location?, candidates: List<Visit>) {
    if (location == null) return
    val now = Instant.now()
    val arrived = candidates.firstOrNull { v ->
        val patient = Repo.patient(v.patientId)
        val lat = v.latitude ?: patient?.latitude
        val lng = v.longitude ?: patient?.longitude
        val window = now.isAfter(v.scheduledAt.minus(Duration.ofHours(2))) &&
            now.isBefore(v.scheduledAt.plus(Duration.ofMinutes(v.durationMin.toLong() + 120)))
        v.status == VisitStatus.Scheduled && window && lat != null && lng != null &&
            Loc.distanceM(location.latitude, location.longitude, lat, lng) <= Loc.CHECK_IN_RADIUS_M
    } ?: return
    try {
        val v = Repo.checkIn(arrived, auto = true)
        Snack.show(
            message = context.getString(R.string.visit_checked_in_auto, Fmt.time(v.checkedInAt ?: now)),
            action = context.getString(R.string.action_undo),
            onAction = {
                Repo.scope.launch {
                    runCatching { Repo.undoCheckIn(v) }
                    Snack.show(context.getString(R.string.check_in_undone))
                }
            },
        )
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
    }
}

@Composable
fun VisitCard(
    visit: Visit,
    patient: Patient?,
    onClick: () -> Unit,
    showDate: Boolean = false,
    paid: Payment? = null,
    chip: (@Composable () -> Unit)? = null,
) {
    val time = if (showDate) Fmt.date(visit.scheduledAt) + ", " + Fmt.time(visit.scheduledAt) else Fmt.time(visit.scheduledAt)
    Card(
        modifier = Modifier.readable(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PatientAvatar(patient, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(patient?.fullName.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.visit_card_meta, time, visit.durationMin, patient?.addressArea.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (chip != null) {
                chip()
            } else if (visit.status == VisitStatus.Completed && paid?.status == PayStatus.Paid) {
                StatusChip(stringResource(R.string.pay_status_paid), StatusTone.Success)
            } else {
                StatusChip(stringResource(visit.status.label), visit.status.tone)
            }
        }
    }
}

@Composable
private fun UpNextCard(visit: Visit, patient: Patient?, now: Instant, onOpen: () -> Unit, onCheckIn: () -> Unit) {
    val context = LocalContext.current
    val minutes = Duration.between(now, visit.scheduledAt).toMinutes()
    val end = visit.scheduledAt.plus(Duration.ofMinutes(visit.durationMin.toLong()))
    val whenText = when {
        visit.status == VisitStatus.CheckedIn -> stringResource(R.string.status_checked_in)
        minutes in 1..180 -> stringResource(R.string.home_up_next_in, minutes.toInt())
        minutes > 180 -> Fmt.time(visit.scheduledAt)
        now.isBefore(end) -> stringResource(R.string.home_up_next_now)
        else -> stringResource(R.string.home_up_next_overdue, Fmt.time(visit.scheduledAt))
    }
    Card(
        modifier = Modifier.readable(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_up_next), style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                PatientAvatar(patient, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(patient?.fullName.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        Fmt.time(visit.scheduledAt) + " · " + whenText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (patient != null) {
                        Text(patient.addressLine(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (patient != null) {
                    IconTextButton(stringResource(R.string.action_directions), Icons.Filled.Place, onClick = {
                        Intents.directions(context, visit.latitude ?: patient.latitude, visit.longitude ?: patient.longitude, patient.addressLine())
                    })
                    IconTextButton(stringResource(R.string.action_call), Icons.Filled.Call, onClick = { Intents.call(context, patient.mobile) })
                }
                if (visit.status == VisitStatus.Scheduled) {
                    Button(onClick = onCheckIn, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.action_check_in)) }
                }
            }
        }
    }
}
