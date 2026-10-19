package com.example.physiodesk

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

// Supabase over plain HTTPS (Auth, PostgREST, Storage). No extra SDK needed.

object SupabaseConfig {
    const val URL = "https://oiroyqtgetjfmlgesdfh.supabase.co"

    // Publishable key: made to ship inside apps. Row level security protects the data.
    // Never put the secret key (sb_secret_...) in the app.
    const val KEY = "sb_publishable_lVoeI_IkOA1vK5gE6xk0wA_4jnKGM77"

    const val PHOTO_BUCKET = "patient-photos"
}

/** Supabase answered with an error. [code] is the HTTP status, [errorCode] the Supabase code if any. */
class ApiException(val code: Int, val errorCode: String?, message: String) : Exception(message)

/** The session has ended (refresh token expired or revoked). */
class SignedOutException : Exception("Signed out")

enum class Failure { Offline, RateLimited, Rejected, Server, SignedOut }

fun Throwable.failure(): Failure = when (this) {
    is SignedOutException -> Failure.SignedOut
    is ApiException -> when {
        code == 429 -> Failure.RateLimited
        code in 400..499 -> Failure.Rejected
        else -> Failure.Server
    }
    is IOException -> Failure.Offline
    else -> Failure.Server
}

/** String resource for a failure, for snackbars and error lines. */
fun Failure.messageRes(): Int = when (this) {
    Failure.Offline -> R.string.sys_offline
    Failure.SignedOut -> R.string.error_signed_out
    Failure.RateLimited, Failure.Rejected, Failure.Server -> R.string.error_server
}

data class Session(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val phone: String,
)

object Supa {
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Mutex()
    private lateinit var prefs: SharedPreferences

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()
    val userId: String? get() = _session.value?.userId

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("physiodesk_session", Context.MODE_PRIVATE)
        val access = prefs.getString("access", null)
        val refresh = prefs.getString("refresh", null)
        val uid = prefs.getString("uid", null)
        if (access != null && refresh != null && uid != null) {
            _session.value = Session(access, refresh, prefs.getLong("expires_at", 0L), uid, prefs.getString("phone", "") ?: "")
        }
    }

    private fun save(s: Session?) {
        _session.value = s
        val e = prefs.edit()
        if (s == null) {
            e.clear()
        } else {
            e.putString("access", s.accessToken)
                .putString("refresh", s.refreshToken)
                .putLong("expires_at", s.expiresAt)
                .putString("uid", s.userId)
                .putString("phone", s.phone)
        }
        e.apply()
    }

    // ---------------- Auth: phone OTP ----------------

    /** [phone] like "+919876543210". */
    suspend fun sendOtp(phone: String) {
        val body = JSONObject().put("phone", phone).put("create_user", true).put("channel", "sms")
        val req = Request.Builder().url("${SupabaseConfig.URL}/auth/v1/otp")
            .header("apikey", SupabaseConfig.KEY)
            .post(body.toString().toRequestBody(JSON))
            .build()
        val (code, text) = exec(req)
        if (code !in 200..299) throw apiError(code, text)
    }

    suspend fun verifyOtp(phone: String, token: String) {
        val body = JSONObject().put("type", "sms").put("phone", phone).put("token", token)
        val req = Request.Builder().url("${SupabaseConfig.URL}/auth/v1/verify")
            .header("apikey", SupabaseConfig.KEY)
            .post(body.toString().toRequestBody(JSON))
            .build()
        val (code, text) = exec(req)
        if (code !in 200..299) throw apiError(code, text)
        save(parseSession(JSONObject(text)))
    }

    /** Signs out on this phone. The server call is best effort. */
    suspend fun signOut() {
        val s = _session.value ?: return
        runCatching {
            val req = Request.Builder().url("${SupabaseConfig.URL}/auth/v1/logout?scope=local")
                .header("apikey", SupabaseConfig.KEY)
                .header("Authorization", "Bearer ${s.accessToken}")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            exec(req)
        }
        save(null)
    }

    /** Forgets the session without calling the server (used after deleting the account). */
    fun clearLocalSession() = save(null)

    private fun parseSession(o: JSONObject): Session {
        val user = o.getJSONObject("user")
        val now = System.currentTimeMillis() / 1000
        val expiresAt = o.optLong("expires_at", 0L).takeIf { it > 0 } ?: (now + o.optLong("expires_in", 3600L))
        return Session(
            accessToken = o.getString("access_token"),
            refreshToken = o.getString("refresh_token"),
            expiresAt = expiresAt,
            userId = user.getString("id"),
            phone = if (user.isNull("phone")) "" else user.optString("phone"),
        )
    }

    private suspend fun refresh(current: Session): Session {
        val body = JSONObject().put("refresh_token", current.refreshToken)
        val req = Request.Builder().url("${SupabaseConfig.URL}/auth/v1/token?grant_type=refresh_token")
            .header("apikey", SupabaseConfig.KEY)
            .post(body.toString().toRequestBody(JSON))
            .build()
        val (code, text) = exec(req)
        if (code in 400..499) {
            save(null)
            throw SignedOutException()
        }
        if (code !in 200..299) throw apiError(code, text)
        val next = parseSession(JSONObject(text))
        save(next)
        return next
    }

    /** A valid access token, refreshed a minute before it expires. */
    private suspend fun token(force: Boolean = false, stale: String? = null): String {
        val s = _session.value ?: throw SignedOutException()
        val now = System.currentTimeMillis() / 1000
        if (!force && now < s.expiresAt - 60) return s.accessToken
        return refreshLock.withLock {
            val latest = _session.value ?: throw SignedOutException()
            val fresh = System.currentTimeMillis() / 1000 < latest.expiresAt - 60 && latest.accessToken != stale
            if (fresh) latest.accessToken else refresh(latest).accessToken
        }
    }

    // ---------------- HTTP ----------------

    private suspend fun exec(req: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { resp -> resp.code to (resp.body?.string() ?: "") }
    }

    private suspend fun execBytes(req: Request): Pair<Int, ByteArray> = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { resp -> resp.code to (resp.body?.bytes() ?: ByteArray(0)) }
    }

    private fun apiError(code: Int, text: String): ApiException {
        val o = runCatching { JSONObject(text) }.getOrNull()
        val errorCode = o?.let { if (it.has("error_code")) it.optString("error_code") else it.optString("code").takeIf { c -> c.isNotEmpty() } }
        val msg = o?.let { it.optString("msg").ifEmpty { it.optString("message") }.ifEmpty { it.optString("error_description") } }
        return ApiException(code, errorCode, msg?.ifEmpty { null } ?: "HTTP $code")
    }

    /** Sends a request as the signed-in user. Retries once with a new token on 401. */
    private suspend fun authed(builder: Request.Builder): String {
        var tok = token()
        repeat(2) { attempt ->
            val req = builder.header("apikey", SupabaseConfig.KEY).header("Authorization", "Bearer $tok").build()
            val (code, text) = exec(req)
            if (code == 401 && attempt == 0) {
                tok = token(force = true, stale = tok)
            } else {
                if (code !in 200..299) throw apiError(code, text)
                return text
            }
        }
        throw SignedOutException()
    }

    private suspend fun authedBytes(builder: Request.Builder): ByteArray {
        val req = builder.header("apikey", SupabaseConfig.KEY).header("Authorization", "Bearer ${token()}").build()
        val (code, bytes) = execBytes(req)
        if (code !in 200..299) throw ApiException(code, null, "HTTP $code")
        return bytes
    }

    private fun restUrl(table: String): HttpUrl.Builder = "${SupabaseConfig.URL}/rest/v1/$table".toHttpUrl().newBuilder()

    // ---------------- Database (PostgREST) ----------------

    suspend fun select(table: String, params: List<Pair<String, String>>): JSONArray {
        val url = restUrl(table)
        params.forEach { (k, v) -> url.addQueryParameter(k, v) }
        return JSONArray(authed(Request.Builder().url(url.build()).get()))
    }

    suspend fun insert(table: String, row: JSONObject): JSONObject {
        val req = Request.Builder().url(restUrl(table).build())
            .header("Prefer", "return=representation")
            .post(row.toString().toRequestBody(JSON))
        return JSONArray(authed(req)).getJSONObject(0)
    }

    /** Inserts several rows in one request (used for repeating visits). */
    suspend fun insertMany(table: String, rows: JSONArray): JSONArray {
        val req = Request.Builder().url(restUrl(table).build())
            .header("Prefer", "return=representation")
            .post(rows.toString().toRequestBody(JSON))
        return JSONArray(authed(req))
    }

    suspend fun update(table: String, id: String, patch: JSONObject): JSONObject {
        val url = restUrl(table).addQueryParameter("id", "eq.$id").build()
        val req = Request.Builder().url(url)
            .header("Prefer", "return=representation")
            .patch(patch.toString().toRequestBody(JSON))
        val arr = JSONArray(authed(req))
        if (arr.length() == 0) throw ApiException(404, "not_found", "Row not found")
        return arr.getJSONObject(0)
    }

    suspend fun delete(table: String, id: String) {
        val url = restUrl(table).addQueryParameter("id", "eq.$id").build()
        authed(Request.Builder().url(url).delete())
    }

    suspend fun rpc(function: String, args: JSONObject = JSONObject()) {
        val req = Request.Builder().url("${SupabaseConfig.URL}/rest/v1/rpc/$function")
            .post(args.toString().toRequestBody(JSON))
        authed(req)
    }

    // ---------------- Storage (private patient-photos bucket) ----------------

    suspend fun upload(path: String, bytes: ByteArray, contentType: String = "image/jpeg") {
        val req = Request.Builder().url("${SupabaseConfig.URL}/storage/v1/object/${SupabaseConfig.PHOTO_BUCKET}/$path")
            .header("x-upsert", "true")
            .post(bytes.toRequestBody(contentType.toMediaType()))
        authed(req)
    }

    suspend fun download(path: String): ByteArray {
        val req = Request.Builder().url("${SupabaseConfig.URL}/storage/v1/object/authenticated/${SupabaseConfig.PHOTO_BUCKET}/$path").get()
        return authedBytes(req)
    }

    suspend fun removeFiles(paths: List<String>) {
        if (paths.isEmpty()) return
        val body = JSONObject().put("prefixes", JSONArray(paths))
        val req = Request.Builder().url("${SupabaseConfig.URL}/storage/v1/object/${SupabaseConfig.PHOTO_BUCKET}")
            .delete(body.toString().toRequestBody(JSON))
        authed(req)
    }
}