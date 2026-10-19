@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.physiodesk

import android.content.Context
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

@Composable
fun HomeScreen(onNewVisit: () -> Unit, onOpenVisit: (String) -> Unit, onOpenPayments: () -> Unit) {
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
    val done = todays.count { it.status == VisitStatus.Completed }
    val upNext = todays.firstOrNull { it.isOpen }

    // Auto check-in while the app is open: needs location permission. Only from the visit's start
    // time, so arriving early (or being at a neighbour's visit) doesn't check you in. While a visit
    // is due, location is checked once a minute.
    var hasLocation by remember { mutableStateOf(Loc.hasPermission(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result.values.any { it }
    }
    val openToday = todays.filter { it.status == VisitStatus.Scheduled }.map { it.id }
    val dueNow = todays.filter { it.status == VisitStatus.Scheduled && inCheckInWindow(it, now) }.map { it.id }
    LaunchedEffect(hasLocation, dueNow) {
        if (!hasLocation || !Prefs.autoCheckIn || dueNow.isEmpty()) return@LaunchedEffect
        while (true) {
            autoCheckIn(context, Loc.current(context), dueNow.mapNotNull { Repo.visit(it) })
            delay(60_000)
        }
    }

    val firstName = Fmt.firstName(profile?.fullName.orEmpty())
    val greetingRes = when (LocalTime.now(Fmt.zone).hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..16 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
    val greeting = stringResource(greetingRes, firstName).trimEnd(',', ' ')

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(Modifier.readable()) {
                Eyebrow(Fmt.date(today))
                Spacer(Modifier.height(4.dp))
                Text(greeting, style = MaterialTheme.typography.headlineSmall)
            }
        }
        item { DailyVisitsCard(todays) }
        if (offline) {
            item { InfoBanner(stringResource(R.string.sys_offline), tone = StatusTone.Neutral, icon = AppIcons.Refresh, modifier = Modifier.readable()) }
        }
        if (!hasLocation && Prefs.autoCheckIn && openToday.isNotEmpty()) {
            item {
                InfoBanner(
                    text = stringResource(R.string.banner_location_off),
                    actionText = stringResource(R.string.action_turn_on),
                    onAction = { permission.launch(Loc.permissions) },
                    icon = AppIcons.Pin,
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
        item { SummaryRow(onOpenPayments = onOpenPayments) }
        item { SectionHeader(stringResource(R.string.home_section_today), Modifier.readable().padding(top = 6.dp)) }
        if (todays.isEmpty()) {
            item {
                if (visits.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.home_empty_first_title),
                        body = stringResource(R.string.home_empty_first_body),
                        actionText = stringResource(R.string.action_new_visit),
                        onAction = onNewVisit,
                        icon = AppIcons.Calendar,
                        modifier = Modifier.readable(),
                    )
                } else {
                    EmptyState(
                        title = stringResource(R.string.home_summary_none),
                        body = stringResource(R.string.home_empty_today_body),
                        icon = AppIcons.Calendar,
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
            item(key = "h$date") { SectionHeader(stringResource(R.string.home_section_day, Fmt.date(date)), Modifier.readable().padding(top = 6.dp)) }
            items(list, key = { "u" + it.id }) { v ->
                VisitCard(visit = v, patient = patients[v.patientId], onClick = { onOpenVisit(v.id) })
            }
        }
    }
}

/** Today's visits as a card: done out of all, a progress bar, and how many are checked in or still to go. */
@Composable
private fun DailyVisitsCard(todays: List<Visit>) {
    val scheme = MaterialTheme.colorScheme
    val total = todays.size
    val done = todays.count { it.status == VisitStatus.Completed }
    val checkedIn = todays.count { it.status == VisitStatus.CheckedIn }
    val toGo = todays.count { it.status == VisitStatus.Scheduled }
    val allDone = total > 0 && done == total
    val colors = toneColors(if (allDone) StatusTone.Success else StatusTone.Active)
    AppCard(Modifier.readable(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.container),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (allDone) AppIcons.Check else AppIcons.Calendar, contentDescription = null, tint = colors.content, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.daily_title).uppercase(), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(done.toString(), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "/$total",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp, bottom = 3.dp),
                        )
                        Text(
                            stringResource(R.string.summary_visits_done),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (total == 0) {
                Text(stringResource(R.string.home_summary_none), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            } else {
                ProgressLine(done.toFloat() / total, color = if (allDone) designColors().stripeDone else scheme.primary)
                Spacer(Modifier.height(10.dp))
                val status = if (allDone) {
                    stringResource(R.string.daily_all_done)
                } else {
                    listOfNotNull(
                        if (checkedIn > 0) stringResource(R.string.daily_checked_in, checkedIn) else null,
                        if (toGo > 0) stringResource(R.string.daily_to_go, toGo) else null,
                    ).joinToString(" · ")
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** "Pending bill" and "Visits this month" cards, shown on Home and Patients. */
@Composable
fun SummaryRow(onOpenPayments: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val visits by Repo.visits.collectAsState()
    val payments by Repo.payments.collectAsState()
    val today = Fmt.localDate(Instant.now())
    val bill = remember(visits, payments) { pendingBill(visits.values, payments) }
    val month = remember(visits, today) { monthProgress(visits.values, today) }
    Row(modifier = modifier.readable(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryCard(
            icon = AppIcons.Wallet,
            tone = StatusTone.Warning,
            label = stringResource(R.string.summary_pending_bill),
            value = Fmt.rupees(bill.amount),
            caption = if (bill.patients == 0) {
                stringResource(R.string.summary_all_paid)
            } else {
                context.resources.getQuantityString(R.plurals.summary_from_patients, bill.patients, bill.patients)
            },
            onClick = onOpenPayments,
            modifier = Modifier.weight(1f),
        )
        SummaryCard(
            icon = AppIcons.Calendar,
            tone = StatusTone.Active,
            label = stringResource(R.string.summary_visits_month),
            value = month.done.toString(),
            suffix = "/" + month.total,
            caption = stringResource(R.string.summary_visits_done),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Auto check-in works from the visit's start time until 2 hours after it should have ended. */
fun inCheckInWindow(v: Visit, now: Instant): Boolean =
    !now.isBefore(v.scheduledAt) && now.isBefore(v.scheduledAt.plus(Duration.ofMinutes(v.durationMin.toLong() + 120)))

/** Checks in at the first scheduled visit within 150 m, once its start time has come. Shows a snackbar with Undo. */
suspend fun autoCheckIn(context: Context, location: Location?, candidates: List<Visit>) {
    if (location == null) return
    val now = Instant.now()
    val arrived = candidates.firstOrNull { v ->
        val patient = Repo.patient(v.patientId)
        val lat = v.latitude ?: patient?.latitude
        val lng = v.longitude ?: patient?.longitude
        v.status == VisitStatus.Scheduled && inCheckInWindow(v, now) && lat != null && lng != null &&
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

/** Visit card with a coloured status stripe on the left edge. */
@Composable
fun VisitCard(
    visit: Visit,
    patient: Patient?,
    onClick: () -> Unit,
    showDate: Boolean = false,
    paid: Payment? = null,
    chip: (@Composable () -> Unit)? = null,
) {
    val d = designColors()
    val scheme = MaterialTheme.colorScheme
    val stripe = when (visit.status) {
        VisitStatus.Completed -> d.stripeDone
        VisitStatus.CheckedIn -> scheme.primary
        VisitStatus.Cancelled -> scheme.outlineVariant
        VisitStatus.Scheduled -> d.stripeScheduled
    }
    val time = if (showDate) Fmt.date(visit.scheduledAt) + ", " + Fmt.time(visit.scheduledAt) else Fmt.time(visit.scheduledAt)
    AppCard(modifier = Modifier.readable(), onClick = onClick) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PatientAvatar(patient, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(patient?.fullName.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.visit_card_meta, time, visit.durationMin, patient?.addressArea.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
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
                Icon(AppIcons.ChevronRight, contentDescription = null, tint = scheme.outline, modifier = Modifier.padding(start = 4.dp).size(17.dp))
            }
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(stripe),
            )
        }
    }
}

@Composable
private fun UpNextCard(visit: Visit, patient: Patient?, now: Instant, onOpen: () -> Unit, onCheckIn: () -> Unit) {
    val context = LocalContext.current
    val d = designColors()
    val scheme = MaterialTheme.colorScheme
    val minutes = Duration.between(now, visit.scheduledAt).toMinutes()
    val end = visit.scheduledAt.plus(Duration.ofMinutes(visit.durationMin.toLong()))
    val whenText = when {
        visit.status == VisitStatus.CheckedIn -> stringResource(R.string.status_checked_in)
        minutes in 1..180 -> stringResource(R.string.home_up_next_in, minutes.toInt())
        minutes > 180 -> Fmt.time(visit.scheduledAt)
        now.isBefore(end) -> stringResource(R.string.home_up_next_now)
        else -> stringResource(R.string.home_up_next_overdue, Fmt.time(visit.scheduledAt))
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = d.upNextEnd,
        border = BorderStroke(1.dp, d.upNextBorder),
        shadowElevation = 2.dp,
        modifier = Modifier.readable(),
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(listOf(d.upNextStart, d.upNextEnd)))
                .clickable(onClick = onOpen)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow(stringResource(R.string.home_up_next), Modifier.weight(1f))
                StatusChip(whenText, StatusTone.Active)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PatientAvatar(patient, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(patient?.fullName.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        Fmt.time(visit.scheduledAt) + " · " + stringResource(R.string.chip_duration, visit.durationMin),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            if (patient != null) {
                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Pin, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(patient.addressLine(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = d.upNextBorder)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (patient != null) {
                    RoundAction(AppIcons.Map, stringResource(R.string.action_directions), onClick = {
                        Intents.directions(context, visit.latitude ?: patient.latitude, visit.longitude ?: patient.longitude, patient.addressLine())
                    }, circle = scheme.surfaceContainerLowest)
                    RoundAction(AppIcons.Phone, stringResource(R.string.action_call), onClick = { Intents.call(context, patient.mobile) }, circle = scheme.surfaceContainerLowest)
                    Spacer(Modifier.width(8.dp))
                }
                if (visit.status == VisitStatus.Scheduled) {
                    PrimaryButton(stringResource(R.string.action_check_in), onClick = onCheckIn, compact = true, modifier = Modifier.weight(1f))
                } else {
                    PrimaryButton(stringResource(R.string.action_complete_visit), onClick = onOpen, compact = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}