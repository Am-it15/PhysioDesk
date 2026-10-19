package com.example.physiodesk

import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

// Rows from the Supabase tables in 0001_schema.sql, plus JSON helpers.

enum class Gender(val db: String, val label: Int) {
    Female("female", R.string.gender_female),
    Male("male", R.string.gender_male),
    Other("other", R.string.gender_other);

    companion object {
        fun of(db: String?) = entries.firstOrNull { it.db == db }
    }
}

enum class VisitStatus(val db: String, val label: Int, val tone: StatusTone) {
    Scheduled("scheduled", R.string.status_scheduled, StatusTone.Neutral),
    CheckedIn("checked_in", R.string.status_checked_in, StatusTone.Active),
    Completed("completed", R.string.status_completed, StatusTone.Success),
    Cancelled("cancelled", R.string.status_cancelled, StatusTone.Muted);

    companion object {
        fun of(db: String?) = entries.firstOrNull { it.db == db } ?: Scheduled
    }
}

enum class PayStatus(val db: String) {
    Paid("paid"), Due("due"), NoFee("no_fee");

    companion object {
        fun of(db: String?) = entries.firstOrNull { it.db == db } ?: Due
    }
}

enum class PayMethod(val db: String, val label: Int) {
    Upi("upi", R.string.method_upi), Cash("cash", R.string.method_cash);

    companion object {
        fun of(db: String?) = entries.firstOrNull { it.db == db }
    }
}

data class Profile(
    val id: String,
    val fullName: String,
    val qualification: String?,
    val registrationNumber: String?,
    val practiceName: String?,
    val defaultFee: Int?,
    val defaultDurationMin: Int?,
    val upiId: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("full_name", fullName)
        .putN("qualification", qualification)
        .putN("registration_number", registrationNumber)
        .putN("practice_name", practiceName)
        .putN("default_fee", defaultFee)
        .putN("default_duration_min", defaultDurationMin)
        .putN("upi_id", upiId)

    companion object {
        fun from(o: JSONObject) = Profile(
            id = o.getString("id"),
            fullName = o.str("full_name").orEmpty(),
            qualification = o.str("qualification"),
            registrationNumber = o.str("registration_number"),
            practiceName = o.str("practice_name"),
            defaultFee = o.int("default_fee"),
            defaultDurationMin = o.int("default_duration_min"),
            upiId = o.str("upi_id"),
        )
    }
}

/** Editable patient fields. Used for both new patients and edits. */
data class PatientDraft(
    val fullName: String = "",
    val age: String = "",
    val gender: Gender? = null,
    val mobile: String = "",
    val addressFlat: String = "",
    val addressArea: String = "",
    val city: String = "",
    val pinCode: String = "",
    val landmark: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val chiefComplaint: String = "",
    val diagnosis: String = "",
    val medicalHistory: String = "",
    val medications: String = "",
    val allergies: String = "",
    val precautions: String = "",
    val notes: String = "",
) {
    fun addressLine(): String = listOf(addressFlat, addressArea, landmark, city, pinCode)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")

    fun toJson(): JSONObject = JSONObject()
        .put("full_name", fullName.trim())
        .putN("age", age.trim().toIntOrNull())
        .putN("gender", gender?.db)
        .put("mobile", mobile.trim())
        .putN("address_flat", addressFlat.blankToNull())
        .put("address_area", addressArea.trim())
        .putN("city", city.blankToNull())
        .putN("pin_code", pinCode.blankToNull())
        .putN("landmark", landmark.blankToNull())
        .putN("latitude", latitude)
        .putN("longitude", longitude)
        .put("chief_complaint", chiefComplaint.trim())
        .putN("diagnosis", diagnosis.blankToNull())
        .putN("medical_history", medicalHistory.blankToNull())
        .putN("medications", medications.blankToNull())
        .putN("allergies", allergies.blankToNull())
        .putN("precautions", precautions.blankToNull())
        .putN("notes", notes.blankToNull())
}

data class Patient(
    val id: String,
    val fullName: String,
    val age: Int?,
    val gender: Gender?,
    val mobile: String,
    val addressFlat: String?,
    val addressArea: String,
    val city: String?,
    val pinCode: String?,
    val landmark: String?,
    val latitude: Double?,
    val longitude: Double?,
    val photoPath: String?,
    val chiefComplaint: String,
    val diagnosis: String?,
    val medicalHistory: String?,
    val medications: String?,
    val allergies: String?,
    val precautions: String?,
    val notes: String?,
    val createdAt: Instant,
    val updatedAt: String,
) {
    val hasPin: Boolean get() = latitude != null && longitude != null

    fun addressLine(): String = listOfNotNull(addressFlat, addressArea, landmark, city, pinCode)
        .filter { it.isNotBlank() }
        .joinToString(", ")

    fun toDraft() = PatientDraft(
        fullName = fullName,
        age = age?.toString().orEmpty(),
        gender = gender,
        mobile = mobile,
        addressFlat = addressFlat.orEmpty(),
        addressArea = addressArea,
        city = city.orEmpty(),
        pinCode = pinCode.orEmpty(),
        landmark = landmark.orEmpty(),
        latitude = latitude,
        longitude = longitude,
        chiefComplaint = chiefComplaint,
        diagnosis = diagnosis.orEmpty(),
        medicalHistory = medicalHistory.orEmpty(),
        medications = medications.orEmpty(),
        allergies = allergies.orEmpty(),
        precautions = precautions.orEmpty(),
        notes = notes.orEmpty(),
    )

    /** Text that patient search looks through. */
    val searchText: String by lazy {
        listOfNotNull(fullName, mobile, addressFlat, addressArea, city, pinCode, landmark, chiefComplaint, diagnosis, medicalHistory)
            .joinToString(" ")
            .lowercase()
    }

    fun toJson(): JSONObject = toDraft().toJson()
        .put("id", id)
        .putN("photo_path", photoPath)
        .put("created_at", createdAt.toString())
        .put("updated_at", updatedAt)

    companion object {
        fun from(o: JSONObject) = Patient(
            id = o.getString("id"),
            fullName = o.str("full_name").orEmpty(),
            age = o.int("age"),
            gender = Gender.of(o.str("gender")),
            mobile = o.str("mobile").orEmpty(),
            addressFlat = o.str("address_flat"),
            addressArea = o.str("address_area").orEmpty(),
            city = o.str("city"),
            pinCode = o.str("pin_code"),
            landmark = o.str("landmark"),
            latitude = o.dbl("latitude"),
            longitude = o.dbl("longitude"),
            photoPath = o.str("photo_path"),
            chiefComplaint = o.str("chief_complaint").orEmpty(),
            diagnosis = o.str("diagnosis"),
            medicalHistory = o.str("medical_history"),
            medications = o.str("medications"),
            allergies = o.str("allergies"),
            precautions = o.str("precautions"),
            notes = o.str("notes"),
            createdAt = o.instant("created_at") ?: Instant.EPOCH,
            updatedAt = o.str("updated_at").orEmpty(),
        )
    }
}

data class Visit(
    val id: String,
    val patientId: String,
    val scheduledAt: Instant,
    val durationMin: Int,
    val fee: Int,
    val status: VisitStatus,
    val latitude: Double?,
    val longitude: Double?,
    val checkedInAt: Instant?,
    val checkInAuto: Boolean,
    val completedAt: Instant?,
    val procedures: String?,
    val notes: String?,
    val updatedAt: String,
) {
    val isOpen: Boolean get() = status == VisitStatus.Scheduled || status == VisitStatus.CheckedIn

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("patient_id", patientId)
        .put("scheduled_at", scheduledAt.toString())
        .put("duration_min", durationMin)
        .put("fee", fee)
        .put("status", status.db)
        .putN("latitude", latitude)
        .putN("longitude", longitude)
        .putN("checked_in_at", checkedInAt?.toString())
        .putN("check_in_method", if (checkedInAt == null) null else if (checkInAuto) "auto" else "manual")
        .putN("completed_at", completedAt?.toString())
        .putN("procedures", procedures)
        .putN("notes", notes)
        .put("updated_at", updatedAt)

    companion object {
        fun from(o: JSONObject) = Visit(
            id = o.getString("id"),
            patientId = o.getString("patient_id"),
            scheduledAt = o.instant("scheduled_at") ?: Instant.EPOCH,
            durationMin = o.int("duration_min") ?: 30,
            fee = o.int("fee") ?: 0,
            status = VisitStatus.of(o.str("status")),
            latitude = o.dbl("latitude"),
            longitude = o.dbl("longitude"),
            checkedInAt = o.instant("checked_in_at"),
            checkInAuto = o.str("check_in_method") == "auto",
            completedAt = o.instant("completed_at"),
            procedures = o.str("procedures"),
            notes = o.str("notes"),
            updatedAt = o.str("updated_at").orEmpty(),
        )
    }
}

data class Payment(
    val id: String,
    val visitId: String,
    val patientId: String,
    val amount: Int,
    val status: PayStatus,
    val method: PayMethod?,
    val receivedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("visit_id", visitId)
        .put("patient_id", patientId)
        .put("amount", amount)
        .put("status", status.db)
        .putN("method", method?.db)
        .putN("received_at", receivedAt?.toString())
        .put("created_at", createdAt.toString())
        .put("updated_at", updatedAt)

    companion object {
        fun from(o: JSONObject) = Payment(
            id = o.getString("id"),
            visitId = o.getString("visit_id"),
            patientId = o.getString("patient_id"),
            amount = o.int("amount") ?: 0,
            status = PayStatus.of(o.str("status")),
            method = PayMethod.of(o.str("method")),
            receivedAt = o.instant("received_at"),
            createdAt = o.instant("created_at") ?: Instant.EPOCH,
            updatedAt = o.str("updated_at").orEmpty(),
        )
    }
}

// ---------------- JSON helpers (org.json is built into Android) ----------------

/** Puts SQL NULL for null values (plain put(key, null) would drop the key). */
fun JSONObject.putN(key: String, value: Any?): JSONObject = put(key, value ?: JSONObject.NULL)

fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key)

fun JSONObject.int(key: String): Int? = if (isNull(key)) null else optInt(key)

fun JSONObject.dbl(key: String): Double? = if (isNull(key)) null else optDouble(key)

fun JSONObject.instant(key: String): Instant? = str(key)?.let { parseInstant(it) }

fun parseInstant(s: String): Instant? = runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()
    ?: runCatching { Instant.parse(s) }.getOrNull()

fun String.blankToNull(): String? = trim().ifEmpty { null }
