// Cloud.kt
// REPLAY for Windows (ETC Labs). The REPLAY Cloud backend (Supabase) and ETC Account, exactly as the Android app calls
// them: the publishable key plus the signed-in user's own token; no secret ever ships in the app.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** where REPLAY keeps its files on this PC: %APPDATA%\REPLAY */
object AppDirs {
    val root: File by lazy {
        val base = System.getenv("APPDATA")?.let(::File) ?: File(System.getProperty("user.home"), ".replay")
        File(base, "REPLAY").apply { mkdirs() }
    }
    fun file(name: String) = File(root, name)
}

/** small JSON settings file */
object Settings {
    private val file = AppDirs.file("settings.json")
    private val json: JSONObject by lazy { runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject()) }

    @Synchronized fun get(key: String, default: String): String = json.optString(key, default)
    @Synchronized fun getBool(key: String, default: Boolean): Boolean = json.optBoolean(key, default)
    @Synchronized fun getFloat(key: String, default: Float): Float = json.optDouble(key, default.toDouble()).toFloat()
    @Synchronized fun put(key: String, value: Any) {
        json.put(key, value)
        runCatching { file.writeText(json.toString(2)) }
    }
}

class CloudException(val code: Int, val error: String, message: String) : Exception(message)

object Cloud {
    val url = BuildConfig.SUPABASE_URL
    private val key = BuildConfig.SUPABASE_KEY
    val configured: Boolean = url.startsWith("https://") && key.isNotBlank()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build()
    private val Json = "application/json; charset=utf-8".toMediaType()

    data class Reply(val code: Int, val body: String) {
        val ok get() = code in 200..299
    }

    suspend fun call(method: String, path: String, token: String? = null, body: String? = null, headers: Map<String, String> = emptyMap()): Reply =
        withContext(Dispatchers.IO) {
            check(configured) { "REPLAY Cloud isn't set up in this build" }
            val req = Request.Builder().url(url + path)
                .header("apikey", key)
                .header("Authorization", "Bearer ${token ?: key}")
                .header("X-Client-Info", "replay-windows/${BuildConfig.VERSION}")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .method(method, body?.toRequestBody(Json) ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody(Json))
                .build()
            http.newCall(req).execute().use { Reply(it.code, it.body?.string().orEmpty()) }
        }

    fun fail(r: Reply): CloudException {
        val j = runCatching { JSONObject(r.body) }.getOrNull()
        val err = j?.optString("error")?.takeIf { it.isNotBlank() } ?: j?.optString("message")?.takeIf { it.isNotBlank() } ?: "http_${r.code}"
        return CloudException(r.code, err, err)
    }
}

data class Session(val accessToken: String, val refreshToken: String, val expiresAt: Long, val userId: String, val username: String?, val replayId: String?) {
    fun toJson(): JSONObject = JSONObject().put("access_token", accessToken).put("refresh_token", refreshToken).put("expires_at", expiresAt)
        .put("user_id", userId).put("username", username ?: JSONObject.NULL).put("replay_id", replayId ?: JSONObject.NULL)

    companion object {
        fun fromJson(j: JSONObject) = Session(
            j.getString("access_token"), j.getString("refresh_token"), j.getLong("expires_at"), j.getString("user_id"),
            j.optString("username").takeIf { it.isNotBlank() && it != "null" }, j.optString("replay_id").takeIf { it.isNotBlank() && it != "null" },
        )

        /** a token reply from Supabase Auth or one of REPLAY's account functions (which add username and replay_id) */
        fun fromReply(r: JSONObject, previous: Session? = null): Session {
            val user = r.getJSONObject("user")
            val trusted = user.optJSONObject("app_metadata") ?: JSONObject()
            return Session(
                accessToken = r.getString("access_token"),
                refreshToken = r.getString("refresh_token"),
                expiresAt = System.currentTimeMillis() + r.optLong("expires_in", 3600) * 1000,
                userId = user.getString("id"),
                username = r.optString("username").ifBlank { trusted.optString("username") }.ifBlank { previous?.username.orEmpty() }.ifBlank { null },
                replayId = r.optString("replay_id").takeIf { it.isNotBlank() && it != "null" } ?: trusted.optString("replay_id").takeIf { it.isNotBlank() } ?: previous?.replayId,
            )
        }
    }
}

/** ETC Account: username and password only, the same functions as Android */
object Account {
    private val file = AppDirs.file("session.json")
    private val lock = Mutex()
    private val _session = MutableStateFlow(runCatching { Session.fromJson(JSONObject(file.readText())) }.getOrNull())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private fun save(s: Session?) {
        _session.value = s
        runCatching { if (s == null) file.delete() else file.writeText(s.toJson().toString()) }
    }

    suspend fun signIn(username: String, password: String) {
        val r = Cloud.call("POST", "/functions/v1/account-login", body = JSONObject().put("username", username.trim()).put("password", password).toString())
        if (!r.ok) throw Cloud.fail(r)
        save(Session.fromReply(JSONObject(r.body)))
    }

    /** returns the one-time recovery codes, shown once */
    suspend fun register(username: String, password: String): List<String> {
        val r = Cloud.call("POST", "/functions/v1/account-register", body = JSONObject().put("username", username.trim()).put("password", password).toString())
        if (!r.ok) throw Cloud.fail(r)
        val j = JSONObject(r.body)
        save(Session.fromReply(j))
        val codes = j.optJSONArray("recovery_codes")
        return (0 until (codes?.length() ?: 0)).map { codes!!.getString(it) }
    }

    suspend fun recover(username: String, code: String, newPassword: String) {
        val r = Cloud.call("POST", "/functions/v1/account-recover", body = JSONObject().put("username", username.trim()).put("code", code.trim()).put("new_password", newPassword).toString())
        if (!r.ok) throw Cloud.fail(r)
        save(Session.fromReply(JSONObject(r.body)))
    }

    suspend fun usernameFree(username: String): Boolean {
        val r = Cloud.call("POST", "/rest/v1/rpc/etc_username_available", body = JSONObject().put("p_username", username.trim()).toString())
        return r.ok && r.body.trim() == "true"
    }

    suspend fun signOut() {
        val s = _session.value ?: return
        runCatching { Cloud.call("POST", "/auth/v1/logout?scope=local", s.accessToken) }
        save(null)
    }

    /** a token that's valid for at least a minute, refreshed when needed; null when signed out or the session ended */
    suspend fun token(): String? = lock.withLock {
        val s = _session.value ?: return null
        if (s.expiresAt - System.currentTimeMillis() > 60_000) return s.accessToken
        val r = Cloud.call("POST", "/auth/v1/token?grant_type=refresh_token", body = JSONObject().put("refresh_token", s.refreshToken).toString())
        if (r.code in 400..499) {
            save(null)
            return null
        }
        if (!r.ok) return s.accessToken
        val fresh = Session.fromReply(JSONObject(r.body), s)
        save(fresh)
        fresh.accessToken
    }

    suspend fun deleteAccount() {
        val s = _session.value ?: return
        val t = token() ?: return
        val r = Cloud.call("POST", "/functions/v1/delete-account", t, JSONObject().put("confirm", s.userId).toString())
        if (!r.ok) throw Cloud.fail(r)
        save(null)
    }

    fun friendly(e: Throwable): String = when ((e as? CloudException)?.error) {
        "wrong_credentials" -> "Wrong username or password"
        "username_taken" -> "That username is taken"
        "rate_limited" -> "Too many tries. Wait a few minutes and try again"
        "wrong_code" -> "That recovery code didn't work"
        "username_too_short" -> "Usernames need at least 3 characters"
        "username_bad_characters" -> "Use letters, numbers, . and _ only"
        "password_too_short" -> "Passwords need at least 8 characters"
        null -> e.message ?: "Something went wrong"
        else -> (e as CloudException).error.replace('_', ' ')
    }
}
