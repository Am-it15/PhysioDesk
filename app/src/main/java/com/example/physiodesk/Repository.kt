package com.example.physiodesk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * All app data, cached in memory and on disk for instant screens and offline reading.
 * Network work runs on Dispatchers.IO. Sync only downloads rows changed since the last sync.
 */
object Repo {
    private lateinit var ctx: Context
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Mutex()
    private val diskLock = Mutex()

    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    private val _patients = MutableStateFlow<Map<String, Patient>>(emptyMap())
    val patients: StateFlow<Map<String, Patient>> = _patients.asStateFlow()

    private val _visits = MutableStateFlow<Map<String, Visit>>(emptyMap())
    val visits: StateFlow<Map<String, Visit>> = _visits.asStateFlow()

    /** Keyed by visit id (one payment per visit). */
    private val _payments = MutableStateFlow<Map<String, Payment>>(emptyMap())
    val payments: StateFlow<Map<String, Payment>> = _payments.asStateFlow()

    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private val _photoVersion = MutableStateFlow(0)
    val photoVersion: StateFlow<Int> = _photoVersion.asStateFlow()

    private val since = mutableMapOf<String, String>()
    private var loadedFor: String? = null
    private val photoMemory = LruCache<String, ImageBitmap>(60)

    fun init(context: Context) {
        ctx = context.applicationContext
    }

    private fun cacheFile(uid: String) = File(ctx.filesDir, "cache_$uid.json")
    private fun photoFile(patientId: String) = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, "$patientId.jpg")

    // ---------------- Cache on disk ----------------

    /** Loads this user's saved data from disk (fast, works offline). */
    suspend fun loadCache() {
        val uid = Supa.userId ?: return
        if (loadedFor == uid) return
        withContext(Dispatchers.IO) {
            val file = cacheFile(uid)
            clearMemory()
            if (file.exists()) {
                runCatching {
                    val o = JSONObject(file.readText())
                    if (o.has("profile")) _profile.value = Profile.from(o.getJSONObject("profile"))
                    _patients.value = o.optJSONArray("patients").objects().map { Patient.from(it) }.associateBy { it.id }
                    _visits.value = o.optJSONArray("visits").objects().map { Visit.from(it) }.associateBy { it.id }
                    _payments.value = o.optJSONArray("payments").objects().map { Payment.from(it) }.associateBy { it.visitId }
                    val s = o.optJSONObject("since")
                    if (s != null) for (key in s.keys()) since[key] = s.getString(key)
                }
            }
            loadedFor = uid
        }
    }

    private fun persist() {
        val uid = Supa.userId ?: return
        val profile = _profile.value
        val patients = _patients.value.values.toList()
        val visits = _visits.value.values.toList()
        val payments = _payments.value.values.toList()
        val sinceCopy = since.toMap()
        scope.launch {
            diskLock.withLock {
                runCatching {
                    val snapshot = JSONObject()
                        .putN("profile", profile?.toJson())
                        .put("patients", JSONArray(patients.map { it.toJson() }))
                        .put("visits", JSONArray(visits.map { it.toJson() }))
                        .put("payments", JSONArray(payments.map { it.toJson() }))
                        .put("since", JSONObject(sinceCopy))
                    val file = cacheFile(uid)
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(snapshot.toString())
                    if (!tmp.renameTo(file)) {
                        file.delete()
                        tmp.renameTo(file)
                    }
                }
            }
        }
    }

    private fun clearMemory() {
        _profile.value = null
        _patients.value = emptyMap()
        _visits.value = emptyMap()
        _payments.value = emptyMap()
        since.clear()
        photoMemory.evictAll()
    }

    /** After sign out or account deletion: forget everything on this phone. */
    fun clearAll(uid: String? = loadedFor) {
        clearMemory()
        loadedFor = null
        _offline.value = false
        if (uid != null) runCatching { cacheFile(uid).delete() }
        runCatching { File(ctx.cacheDir, "photos").deleteRecursively() }
    }

    // ---------------- Sync ----------------

    /** Downloads changes since the last sync. Safe to call often. */
    suspend fun sync() {
        syncLock.withLock {
            val uid = Supa.userId ?: return
            loadCache()
            try {
                fetchProfile()
                mergePatients(fetchChanged("patients"))
                mergeVisits(fetchChanged("visits"))
                mergePayments(fetchChanged("payments"))
                _offline.value = false
                if (Supa.userId == uid) persist()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                _offline.value = true
            } catch (e: Exception) {
                // Signed out or server error: keep showing cached data.
            }
        }
    }

    fun syncInBackground() {
        scope.launch { sync() }
    }

    suspend fun fetchProfile(): Profile? {
        val uid = Supa.userId ?: return null
        val arr = Supa.select("profiles", listOf("select" to "*", "id" to "eq.$uid"))
        val p = arr.objects().firstOrNull()?.let { Profile.from(it) }
        if (p != null) _profile.value = p
        return p
    }

    private suspend fun fetchChanged(table: String): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        var offset = 0
        val last = since[table]
        while (true) {
            val params = mutableListOf("select" to "*", "order" to "updated_at.asc,id.asc", "limit" to "1000", "offset" to "$offset")
            if (last != null) params.add("updated_at" to "gt.$last")
            val page = Supa.select(table, params).objects()
            out.addAll(page)
            if (page.size < 1000) break
            offset += 1000
        }
        val newest = out.mapNotNull { row -> row.str("updated_at")?.let { s -> parseInstant(s)?.let { it to s } } }.maxByOrNull { it.first }
        if (newest != null) {
            val current = last?.let { parseInstant(it) }
            if (current == null || newest.first.isAfter(current)) since[table] = newest.second
        }
        return out
    }

    private fun mergePatients(rows: List<JSONObject>) {
        if (rows.isEmpty()) return
        val next = _patients.value.toMutableMap()
        rows.forEach { val p = Patient.from(it); next[p.id] = p }
        _patients.value = next
    }

    private fun mergeVisits(rows: List<JSONObject>) {
        if (rows.isEmpty()) return
        val next = _visits.value.toMutableMap()
        rows.forEach { val v = Visit.from(it); next[v.id] = v }
        _visits.value = next
    }

    private fun mergePayments(rows: List<JSONObject>) {
        if (rows.isEmpty()) return
        val next = _payments.value.toMutableMap()
        rows.forEach { val p = Payment.from(it); next[p.visitId] = p }
        _payments.value = next
    }

    private fun putPatient(p: Patient) { _patients.value = _patients.value + (p.id to p); persist() }
    private fun putVisit(v: Visit) { _visits.value = _visits.value + (v.id to v); persist() }
    private fun putPayment(p: Payment) { _payments.value = _payments.value + (p.visitId to p); persist() }

    // ---------------- Lookups ----------------

    fun patient(id: String?): Patient? = id?.let { _patients.value[it] }
    fun visit(id: String?): Visit? = id?.let { _visits.value[it] }
    fun paymentFor(visitId: String): Payment? = _payments.value[visitId]
    fun visitsOf(patientId: String): List<Visit> =
        _visits.value.values.filter { it.patientId == patientId }.sortedByDescending { it.scheduledAt }
    fun patientByMobile(mobile: String): Patient? = _patients.value.values.firstOrNull { it.mobile == mobile }

    // ---------------- Profile ----------------

    suspend fun saveProfile(
        fullName: String,
        qualification: String,
        registrationNumber: String,
        practiceName: String,
        defaultFee: Int?,
        defaultDurationMin: Int?,
        upiId: String,
    ): Profile {
        val uid = Supa.userId ?: throw SignedOutException()
        val patch = JSONObject()
            .put("full_name", fullName.trim())
            .putN("qualification", qualification.blankToNull())
            .putN("registration_number", registrationNumber.blankToNull())
            .putN("practice_name", practiceName.blankToNull())
            .putN("default_fee", defaultFee)
            .putN("default_duration_min", defaultDurationMin)
            .putN("upi_id", upiId.blankToNull())
        val p = Profile.from(Supa.update("profiles", uid, patch))
        _profile.value = p
        persist()
        return p
    }

    // ---------------- Patients ----------------

    suspend fun createPatient(draft: PatientDraft, photo: Bitmap?): Patient {
        var p = Patient.from(Supa.insert("patients", draft.toJson()))
        putPatient(p)
        if (photo != null) p = runCatching { setPhoto(p, photo) }.getOrDefault(p)
        return p
    }

    suspend fun updatePatient(id: String, draft: PatientDraft): Patient {
        val p = Patient.from(Supa.update("patients", id, draft.toJson()))
        putPatient(p)
        return p
    }

    suspend fun setPhoto(patient: Patient, bitmap: Bitmap): Patient {
        val uid = Supa.userId ?: throw SignedOutException()
        val path = "$uid/${patient.id}.jpg"
        val bytes = withContext(Dispatchers.Default) { Img.toJpeg(bitmap) }
        Supa.upload(path, bytes)
        withContext(Dispatchers.IO) { runCatching { photoFile(patient.id).writeBytes(bytes) } }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { photoMemory.put(patient.id, it.asImageBitmap()) }
        val updated = if (patient.photoPath == path) {
            patient
        } else {
            Patient.from(Supa.update("patients", patient.id, JSONObject().put("photo_path", path))).also { putPatient(it) }
        }
        _photoVersion.value = _photoVersion.value + 1
        return updated
    }

    suspend fun removePhoto(patient: Patient): Patient {
        val path = patient.photoPath ?: return patient
        runCatching { Supa.removeFiles(listOf(path)) }
        val updated = Patient.from(Supa.update("patients", patient.id, JSONObject().put("photo_path", JSONObject.NULL)))
        putPatient(updated)
        photoMemory.remove(patient.id)
        withContext(Dispatchers.IO) { runCatching { photoFile(patient.id).delete() } }
        _photoVersion.value = _photoVersion.value + 1
        return updated
    }

    suspend fun deletePatient(patient: Patient) {
        Supa.delete("patients", patient.id)
        patient.photoPath?.let { path -> runCatching { Supa.removeFiles(listOf(path)) } }
        _patients.value = _patients.value - patient.id
        _visits.value = _visits.value.filterValues { it.patientId != patient.id }
        _payments.value = _payments.value.filterValues { it.patientId != patient.id }
        photoMemory.remove(patient.id)
        persist()
    }

    fun cachedPhoto(patientId: String?): ImageBitmap? = patientId?.let { photoMemory.get(it) }

    /** Photo from memory, then disk, then Supabase Storage. */
    suspend fun photo(patient: Patient): ImageBitmap? {
        val path = patient.photoPath ?: return null
        photoMemory.get(patient.id)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = photoFile(patient.id)
            val bytes = if (file.exists()) {
                runCatching { file.readBytes() }.getOrNull()
            } else {
                runCatching { Supa.download(path) }.getOrNull()?.also { b -> runCatching { file.writeBytes(b) } }
            }
            bytes?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }?.also { photoMemory.put(patient.id, it) }
        }
    }

    // ---------------- Visits ----------------

    suspend fun createVisit(
        patientId: String,
        scheduledAt: Instant,
        durationMin: Int,
        fee: Int,
        latitude: Double?,
        longitude: Double?,
        notes: String,
    ): Visit {
        val row = JSONObject()
            .put("patient_id", patientId)
            .put("scheduled_at", scheduledAt.toString())
            .put("duration_min", durationMin)
            .put("fee", fee)
            .putN("latitude", if (latitude != null && longitude != null) latitude else null)
            .putN("longitude", if (latitude != null && longitude != null) longitude else null)
            .putN("notes", notes.blankToNull())
        val v = Visit.from(Supa.insert("visits", row))
        putVisit(v)
        return v
    }

    /** Creates one visit per time in [times] (repeating visits on chosen weekdays). */
    suspend fun createVisits(
        patientId: String,
        times: List<Instant>,
        durationMin: Int,
        fee: Int,
        latitude: Double?,
        longitude: Double?,
        notes: String,
    ): List<Visit> {
        val hasPin = latitude != null && longitude != null
        val rows = JSONArray()
        times.forEach { at ->
            rows.put(
                JSONObject()
                    .put("patient_id", patientId)
                    .put("scheduled_at", at.toString())
                    .put("duration_min", durationMin)
                    .put("fee", fee)
                    .putN("latitude", if (hasPin) latitude else null)
                    .putN("longitude", if (hasPin) longitude else null)
                    .putN("notes", notes.blankToNull()),
            )
        }
        val created = Supa.insertMany("visits", rows).objects().map { Visit.from(it) }
        _visits.value = _visits.value + created.associateBy { it.id }
        persist()
        return created
    }

    private suspend fun patchVisit(id: String, patch: JSONObject): Visit {
        val v = Visit.from(Supa.update("visits", id, patch))
        putVisit(v)
        return v
    }

    suspend fun checkIn(visit: Visit, auto: Boolean): Visit = patchVisit(
        visit.id,
        JSONObject()
            .put("status", VisitStatus.CheckedIn.db)
            .put("checked_in_at", Instant.now().toString())
            .put("check_in_method", if (auto) "auto" else "manual"),
    )

    suspend fun undoCheckIn(visit: Visit): Visit = patchVisit(
        visit.id,
        JSONObject()
            .put("status", VisitStatus.Scheduled.db)
            .put("checked_in_at", JSONObject.NULL)
            .put("check_in_method", JSONObject.NULL),
    )

    suspend fun saveVisitNotes(visit: Visit, procedures: String, notes: String): Visit = patchVisit(
        visit.id,
        JSONObject().putN("procedures", procedures.blankToNull()).putN("notes", notes.blankToNull()),
    )

    /** Completes the visit. A visit with no fee gets a "No fee" payment straight away. */
    suspend fun completeVisit(visit: Visit, procedures: String, notes: String): Visit {
        val v = patchVisit(
            visit.id,
            JSONObject()
                .put("status", VisitStatus.Completed.db)
                .put("completed_at", Instant.now().toString())
                .putN("procedures", procedures.blankToNull())
                .putN("notes", notes.blankToNull()),
        )
        if (v.fee == 0 && paymentFor(v.id) == null) {
            runCatching { recordPayment(v, 0, PayStatus.NoFee, null) }
        }
        return v
    }

    suspend fun reschedule(visit: Visit, at: Instant): Visit =
        patchVisit(visit.id, JSONObject().put("scheduled_at", at.toString()))

    /** Moves several visits, a few requests at a time. */
    suspend fun rescheduleMany(changes: List<Pair<Visit, Instant>>): List<Visit> = coroutineScope {
        changes.chunked(6).flatMap { chunk ->
            chunk.map { (visit, at) -> async { reschedule(visit, at) } }.awaitAll()
        }
    }

    suspend fun cancelVisit(visit: Visit): Visit =
        patchVisit(visit.id, JSONObject().put("status", VisitStatus.Cancelled.db))

    // ---------------- Payments ----------------

    /** Saves money a patient paid for several visits, split by [allocatePayment]. */
    suspend fun collectForPatient(parts: List<PayPart>, method: PayMethod): List<Payment> =
        parts.map { part ->
            recordPayment(part.visit, part.amount, if (part.paid) PayStatus.Paid else PayStatus.Due, if (part.paid) method else null)
        }

    suspend fun recordPayment(visit: Visit, amount: Int, status: PayStatus, method: PayMethod?): Payment {
        val paid = status == PayStatus.Paid
        val body = JSONObject()
            .put("amount", amount)
            .put("status", status.db)
            .putN("method", if (paid) method?.db else null)
            .putN("received_at", if (paid) Instant.now().toString() else null)
        val existing = paymentFor(visit.id)
        val row = if (existing == null) {
            Supa.insert("payments", body.put("visit_id", visit.id).put("patient_id", visit.patientId))
        } else {
            Supa.update("payments", existing.id, body)
        }
        val p = Payment.from(row)
        putPayment(p)
        return p
    }

    // ---------------- Account ----------------

    suspend fun signOut() {
        val uid = Supa.userId
        Supa.signOut()
        clearAll(uid)
    }

    /** Deletes photos first (SQL can't delete Storage files), then the account and all rows. */
    suspend fun deleteAccount() {
        val paths = _patients.value.values.mapNotNull { it.photoPath }
        paths.chunked(100).forEach { chunk -> runCatching { Supa.removeFiles(chunk) } }
        Supa.rpc("delete_my_account")
        val uid = Supa.userId
        Supa.clearLocalSession()
        clearAll(uid)
    }
}

/** JSONArray -> list of objects (null-safe). */
fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
    return out
}

/** A completed visit that isn't paid yet, and how much is still owed for it. */
data class DueVisit(val visit: Visit, val amount: Int)

/** Unpaid completed visits with a fee, oldest first. */
fun dueVisits(visits: Collection<Visit>, payments: Map<String, Payment>): List<DueVisit> =
    visits
        .filter { v -> v.status == VisitStatus.Completed && v.fee > 0 && (payments[v.id]?.status ?: PayStatus.Due) == PayStatus.Due }
        .sortedBy { it.scheduledAt }
        .map { DueVisit(it, payments[it.id]?.amount ?: it.fee) }

/** Money still to collect: completed visits with a fee and no payment received. */
data class PendingBill(val amount: Int, val patients: Int, val visits: Int)

fun pendingBill(visits: Collection<Visit>, payments: Map<String, Payment>): PendingBill {
    val due = dueVisits(visits, payments)
    return PendingBill(
        amount = due.sumOf { it.amount },
        patients = due.map { it.visit.patientId }.distinct().size,
        visits = due.size,
    )
}

/** What to save for one visit: paid with [amount], or still due with [amount] left to pay. */
data class PayPart(val visit: Visit, val amount: Int, val paid: Boolean)

/**
 * Splits money a patient paid across their unpaid visits, oldest first, keeping the totals exact.
 * Visits are paid in full while the money lasts. Money left over is added to the last paid visit and
 * taken off the next visit's due amount. Extra money (more than the bill) goes on the newest visit.
 * Returns null when there is only one visit and less than its bill was paid: ask before saving that.
 */
fun allocatePayment(due: List<DueVisit>, amount: Int): List<PayPart>? {
    if (due.isEmpty() || amount <= 0) return emptyList()
    val parts = mutableListOf<PayPart>()
    var left = amount
    var i = 0
    while (i < due.size && left >= due[i].amount) {
        parts.add(PayPart(due[i].visit, due[i].amount, paid = true))
        left -= due[i].amount
        i++
    }
    if (left == 0) return parts
    return when {
        i == due.size -> {
            parts[parts.lastIndex] = parts.last().copy(amount = parts.last().amount + left)
            parts
        }
        parts.isNotEmpty() -> {
            parts[parts.lastIndex] = parts.last().copy(amount = parts.last().amount + left)
            parts.add(PayPart(due[i].visit, due[i].amount - left, paid = false))
            parts
        }
        due.size >= 2 -> listOf(
            PayPart(due[0].visit, left, paid = true),
            PayPart(due[1].visit, due[1].amount + due[0].amount - left, paid = false),
        )
        else -> null
    }
}

/** Visits done out of all visits planned this month (cancelled ones don't count). */
data class VisitProgress(val done: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

fun monthProgress(visits: Collection<Visit>, today: java.time.LocalDate): VisitProgress {
    val month = visits.filter {
        val d = Fmt.localDate(it.scheduledAt)
        d.year == today.year && d.month == today.month && it.status != VisitStatus.Cancelled
    }
    return VisitProgress(month.count { it.status == VisitStatus.Completed }, month.size)
}

fun overallProgress(visits: Collection<Visit>): VisitProgress {
    val planned = visits.filter { it.status != VisitStatus.Cancelled }
    return VisitProgress(planned.count { it.status == VisitStatus.Completed }, planned.size)
}