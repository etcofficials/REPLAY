// Supabase.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.cloud

import com.mochyy.mochymusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The REPLAY Cloud backend as this build knows it: a Supabase project's address and its public anon key, both from
 * local.properties (ETC_SUPABASE_URL, ETC_SUPABASE_ANON_KEY). The anon key is meant to be public; what keeps data
 * private is Row Level Security on every table plus the signed-in user's own access token on every call.
 * No service-role key ever ships in the app.
 */
object Supabase {
    val url: String = BuildConfig.ETC_SUPABASE_URL
    private val anonKey: String = BuildConfig.ETC_SUPABASE_ANON_KEY
    /** the project's publishable (anon) key, already part of every request; Realtime takes it in its address */
    val publishableKey: String get() = anonKey

    /** false in a build without a REPLAY Cloud project: the account page says so and nothing ever goes online */
    val isConfigured: Boolean = url.startsWith("https://") && anonKey.isNotBlank()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(com.mochyy.mochymusic.utils.AppProxy.dispatcher)
            .connectionPool(com.mochyy.mochymusic.utils.AppProxy.connectionPool)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    data class Reply(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
    }

    class HttpException(val code: Int, body: String) : IOException("REPLAY Cloud answered $code: ${body.take(300)}")

    private val Json = "application/json; charset=utf-8".toMediaType()

    /**
     * One call to the project. [path] starts with /auth/v1, /rest/v1 or /functions/v1; [token] is the user's access
     * token (the anon key stands in when there's no user yet, as for signing in).
     */
    suspend fun call(
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Reply = withContext(Dispatchers.IO) {
        check(isConfigured) { "REPLAY Cloud isn't set up in this build" }
        val request = Request.Builder()
            .url(url + path)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer ${token ?: anonKey}")
            .header("X-Client-Info", "replay-android/${BuildConfig.VERSION_NAME}")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .method(method, body?.toRequestBody(Json) ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody(Json))
            .build()
        client.newCall(request).execute().use { response -> Reply(response.code, response.body?.string().orEmpty()) }
    }
}
