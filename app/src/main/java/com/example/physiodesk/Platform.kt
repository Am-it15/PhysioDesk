package com.example.physiodesk

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume

// ---------------------------------------------------------------------------
// Formats: "Mon, 19 Oct", "10:30 am", "₹1,500", "98765 43210"
// ---------------------------------------------------------------------------
object Fmt {
    val zone: ZoneId get() = ZoneId.systemDefault()
    private val indian: Locale = Locale.forLanguageTag("en-IN")
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    private val dayYearFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun time(instant: Instant): String = timeFmt.format(instant.atZone(zone)).lowercase(Locale.ENGLISH)

    fun date(date: LocalDate): String =
        if (date.year == LocalDate.now(zone).year) dayFmt.format(date) else dayYearFmt.format(date)

    fun date(instant: Instant): String = date(localDate(instant))

    fun localDate(instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()

    fun rupees(amount: Int): String = "₹" + NumberFormat.getIntegerInstance(indian).format(amount.toLong())

    /** 9876543210 -> "98765 43210" */
    fun mobile(m: String): String = if (m.length == 10) "${m.substring(0, 5)} ${m.substring(5)}" else m

    /** Supabase phone "919876543210" -> "+91 98765 43210" */
    fun phone(stored: String?): String {
        val p = stored.orEmpty().removePrefix("+")
        return if (p.length == 12 && p.startsWith("91")) "+91 " + mobile(p.substring(2)) else if (p.isEmpty()) "" else "+$p"
    }

    /** "Priya Sharma" -> "Priya"; "Dr. Priya Sharma" -> "Dr. Priya" */
    fun firstName(fullName: String): String {
        val words = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        val first = words.first()
        val isTitle = first.equals("Dr", ignoreCase = true) || first.equals("Dr.", ignoreCase = true)
        return if (isTitle && words.size > 1) "$first ${words[1]}" else first
    }

    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && !it.equals("Dr", true) && !it.equals("Dr.", true) }
        return words.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    }

    fun countdown(seconds: Int): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

// ---------------------------------------------------------------------------
// Validation: same rules as the database checks in 0001_schema.sql
// ---------------------------------------------------------------------------
object Valid {
    private val upi = Regex("^[A-Za-z0-9._-]{2,64}@[A-Za-z][A-Za-z0-9]{1,63}$")
    private val pin = Regex("^[1-9][0-9]{5}$")

    /** Returns a string resource id for the error, or null when the number is fine. */
    fun mobileError(m: String): Int? = when {
        m.length != 10 || !m.all { it.isDigit() } -> R.string.error_mobile_length
        m.first() !in '6'..'9' -> R.string.error_mobile_format
        else -> null
    }

    fun isUpi(v: String) = upi.matches(v)
    fun isPin(v: String) = pin.matches(v)
    fun digits(v: String, max: Int) = v.filter { it.isDigit() }.take(max)
}

// ---------------------------------------------------------------------------
// App settings stored on this phone
// ---------------------------------------------------------------------------
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (!::sp.isInitialized) sp = context.getSharedPreferences("physiodesk_settings", Context.MODE_PRIVATE)
    }

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()
    var appLock: Boolean
        get() = sp.getBoolean("app_lock", false)
        set(v) = sp.edit().putBoolean("app_lock", v).apply()
    var hideContent: Boolean
        get() = sp.getBoolean("hide_content", false)
        set(v) = sp.edit().putBoolean("hide_content", v).apply()
    var autoCheckIn: Boolean
        get() = sp.getBoolean("auto_check_in", true)
        set(v) = sp.edit().putBoolean("auto_check_in", v).apply()
    var themeMode: ThemeMode
        get() = ThemeMode.of(sp.getString("theme_mode", null))
        set(v) = sp.edit().putString("theme_mode", v.key).apply()
}

// ---------------------------------------------------------------------------
// Snackbar messages from anywhere (shown by AppRoot)
// ---------------------------------------------------------------------------
class SnackEvent(val message: String, val action: String?, val onAction: (() -> Unit)?)

object Snack {
    val events = MutableSharedFlow<SnackEvent>(extraBufferCapacity = 8)
    fun show(message: String, action: String? = null, onAction: (() -> Unit)? = null) {
        events.tryEmit(SnackEvent(message, action, onAction))
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Blocks screenshots and hides content in recent apps when "Hide App Content" is on. */
fun Activity.applySecureFlag(on: Boolean) {
    if (on) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
}

// ---------------------------------------------------------------------------
// Location: current position, address lookup, distance
// ---------------------------------------------------------------------------
data class FoundAddress(val area: String, val city: String?, val pinCode: String?)

object Loc {
    const val CHECK_IN_RADIUS_M = 150f

    val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Location? {
        if (!hasPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        return withTimeoutOrNull(20_000) {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).awaitOrNull()
        } ?: client.lastLocation.awaitOrNull()
    }

    /** Live location while a visit screen is open. Returns a function that stops updates. */
    @SuppressLint("MissingPermission")
    fun watch(context: Context, onLocation: (Location) -> Unit): () -> Unit {
        if (!hasPermission(context)) return {}
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 15_000L)
            .setMinUpdateIntervalMillis(5_000L)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let(onLocation)
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        return { client.removeLocationUpdates(callback) }
    }

    fun distanceM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, out)
        return out[0]
    }

    @Suppress("DEPRECATION")
    suspend fun addressAt(context: Context, lat: Double, lng: Double): FoundAddress? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        runCatching {
            val a = Geocoder(context, Locale.ENGLISH).getFromLocation(lat, lng, 1)?.firstOrNull() ?: return@runCatching null
            val area = listOfNotNull(a.subThoroughfare, a.thoroughfare, a.subLocality)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .ifBlank { a.getAddressLine(0).orEmpty() }
            FoundAddress(area = area, city = a.locality ?: a.subAdminArea, pinCode = a.postalCode?.takeIf { Valid.isPin(it) })
        }.getOrNull()
    }

    /** Address text -> coordinates, so manually typed addresses still get a check-in pin. */
    @Suppress("DEPRECATION")
    suspend fun geocode(context: Context, query: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent() || query.isBlank()) return@withContext null
        runCatching {
            Geocoder(context, Locale.ENGLISH).getFromLocationName(query, 1)?.firstOrNull()?.let { it.latitude to it.longitude }
        }.getOrNull()
    }
}

private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resume(null) }
    addOnCanceledListener { cont.resume(null) }
}

// ---------------------------------------------------------------------------
// UPI QR code
// ---------------------------------------------------------------------------
object Qr {
    fun upiUri(upiId: String, payeeName: String, amount: Int, note: String): String =
        "upi://pay?pa=" + Uri.encode(upiId) +
                "&pn=" + Uri.encode(payeeName) +
                "&am=" + amount + ".00" +
                "&cu=INR" +
                "&tn=" + Uri.encode(note)

    fun image(content: String, sizePx: Int = 720): ImageBitmap? = runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }.getOrNull()
}

// ---------------------------------------------------------------------------
// Photos: decode from gallery, shrink, compress to JPEG
// ---------------------------------------------------------------------------
object Img {
    fun decode(context: Context, uri: Uri, maxSide: Int = 1280): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val largest = maxOf(w, h)
                if (largest > maxSide) {
                    val s = maxSide.toFloat() / largest
                    decoder.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }.getOrNull()

    /** Square-ish small JPEG (about 50 KB) for the patient record. */
    fun toJpeg(bitmap: Bitmap, maxSide: Int = 640): ByteArray {
        val largest = maxOf(bitmap.width, bitmap.height)
        val scaled = if (largest > maxSide) {
            val s = maxSide.toFloat() / largest
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * s).toInt().coerceAtLeast(1), (bitmap.height * s).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return out.toByteArray()
    }
}

// ---------------------------------------------------------------------------
// Opening other apps
// ---------------------------------------------------------------------------
object Intents {
    private fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, e.message ?: "No app found", Toast.LENGTH_SHORT).show()
        }
    }

    fun call(context: Context, mobile: String) = start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:+91$mobile")))

    fun directions(context: Context, lat: Double?, lng: Double?, address: String) {
        val destination = if (lat != null && lng != null) "$lat,$lng" else Uri.encode(address)
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$destination")))
    }

    fun appSettings(context: Context) = start(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )

    fun locationSettings(context: Context) = start(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}