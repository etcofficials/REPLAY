// ReplayUpdates.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.update

import android.content.Context
import android.os.Build
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.core.updater.ApkVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * One REPLAY release as its trusted update metadata (`replay-update.json`, attached to every Android release on
 * github.com/etcofficials/REPLAY) describes it.
 */
data class ReplayRelease(
    val versionCode: Int,
    val versionName: String,
    /** "stable" or "beta" */
    val channel: String,
    val title: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String,
    val minSdk: Int,
    val publishedAt: String,
    val packageName: String,
    /** SHA-256 of the signing certificate, lower-case hex */
    val signingCertSha256: String,
    val tag: String,
    /** set by the release metadata when the update matters for security or compatibility; it is only ever explained, never forced */
    val critical: Boolean = false,
)

/** why a release in the metadata can't be offered (each is a reason, never a crash) */
enum class ReleaseProblem { WrongPackage, NotNewer, TooNewForAndroid, UntrustedUrl, BadChecksumFormat, BadSize, WrongSigner }

/**
 * REPLAY's in-app updates.
 *
 * Where updates come from: only the official repository, github.com/etcofficials/REPLAY, Android releases (tags
 * "android-v…"). Each release carries `replay-update.json`; a release without it, or whose metadata doesn't check out,
 * is ignored. Stable releases only, unless the person opts into the beta channel.
 *
 * What's checked before an APK is ever offered for installation:
 * 1. the metadata: this app's package, a higher version code than the one installed (no downgrades), an Android
 *    version this phone has, an APK address on the official release download path, a well-formed SHA-256, the same
 *    signing certificate as the installed app;
 * 2. the download (only from that address, every redirect checked by ApkVerifier): its exact size and SHA-256;
 * 3. the APK itself: its package, signing certificate (ApkVerifier) and version code.
 * Android then asks the person to confirm the update, as it always must; nothing installs silently.
 *
 * Lightweight: one check at start-up at most every 12 hours (the metadata is cached), a manual check in Settings, no
 * background service; downloads resume where they stopped.
 */
object ReplayUpdates {
    const val Owner = "etcofficials"
    const val Repo = "REPLAY"
    const val MetadataAsset = "replay-update.json"
    private const val ReleasesApi = "https://api.github.com/repos/$Owner/$Repo/releases?per_page=20"
    private const val DownloadPrefix = "https://github.com/$Owner/$Repo/releases/download/"
    private const val Prefs = "etc_updates"
    private const val CheckEveryMs = 12 * 3_600_000L

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: ReplayRelease) : State
        data class Downloading(val release: ReplayRelease, val progress: Float) : State
        data class ReadyToInstall(val release: ReplayRelease, val apk: File) : State
        data class Failed(val reason: String, val release: ReplayRelease? = null) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    // ---- what's offered

    /** the newest release this phone may update to, from [releasesJson] (GitHub's releases list) and each one's metadata */
    fun pickRelease(
        candidates: List<ReplayRelease>,
        installedCode: Int,
        sdk: Int,
        installedCert: String?,
        packageName: String,
        betaChannel: Boolean,
    ): ReplayRelease? = candidates
        .filter { betaChannel || it.channel == "stable" }
        .filter { problemWith(it, installedCode, sdk, installedCert, packageName) == null }
        .maxByOrNull { it.versionCode }

    /** the first reason [release] can't be offered to this phone, or null when it can */
    fun problemWith(release: ReplayRelease, installedCode: Int, sdk: Int, installedCert: String?, packageName: String): ReleaseProblem? = when {
        release.packageName != packageName -> ReleaseProblem.WrongPackage
        release.versionCode <= installedCode -> ReleaseProblem.NotNewer
        release.minSdk > sdk -> ReleaseProblem.TooNewForAndroid
        !isOfficialDownload(release.apkUrl) || !release.apkUrl.endsWith("/" + release.apkName) -> ReleaseProblem.UntrustedUrl
        !Regex("^[0-9a-f]{64}$").matches(release.sha256) -> ReleaseProblem.BadChecksumFormat
        release.apkSize <= 0 || release.apkSize > ApkVerifier.MaxApkBytes -> ReleaseProblem.BadSize
        installedCert != null && !release.signingCertSha256.equals(installedCert, ignoreCase = true) -> ReleaseProblem.WrongSigner
        else -> null
    }

    /** only REPLAY's own release downloads, over HTTPS, nothing else */
    fun isOfficialDownload(url: String): Boolean =
        url.startsWith(DownloadPrefix) && !url.contains("..") && !url.contains('?') && !url.contains('#') && !url.contains('@')

    /** a release's metadata file, or null when it's malformed */
    fun parseMetadata(text: String, tag: String): ReplayRelease? = runCatching {
        val j = JSONObject(text)
        val apk = j.getJSONObject("apk")
        ReplayRelease(
            versionCode = j.getInt("versionCode"),
            versionName = j.getString("versionName"),
            channel = j.optString("channel", "stable").lowercase(),
            title = j.optString("title", "REPLAY " + j.getString("versionName")),
            notes = j.optString("notes", ""),
            apkName = apk.getString("name"),
            apkUrl = apk.getString("url"),
            apkSize = apk.getLong("size"),
            sha256 = apk.getString("sha256").lowercase(),
            minSdk = j.optInt("minSdk", 24),
            publishedAt = j.optString("publishedAt", ""),
            packageName = j.getString("packageName"),
            signingCertSha256 = j.getString("signingCertSha256").lowercase(),
            tag = tag,
            critical = j.optBoolean("critical", false),
        )
    }.getOrNull()

    // ---- checking

    /** checks for an update; at start-up ([force] false) at most every 12 hours, from the cached answer in between */
    suspend fun check(context: Context, force: Boolean): State = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        val last = prefs.getLong("checked_at", 0L)
        if (!force && System.currentTimeMillis() - last < CheckEveryMs) {
            cached(context)?.let { return@withContext offer(context, it) }
            return@withContext State.UpToDate.also { if (_state.value is State.Idle) _state.value = it }
        }
        _state.value = State.Checking
        val result = runCatching { fetchCandidates() }
        result.exceptionOrNull()?.let { e ->
            Timber.tag(Tag).w(e, "update check failed")
            return@withContext State.Failed(if (e is IOException) "offline" else "metadata").also { _state.value = it }
        }
        val candidates = result.getOrThrow()
        val installedCert = runCatching { ApkVerifier.installedSigningDigestHex(context) }.getOrNull()
        val picked = pickRelease(candidates, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, installedCert, context.packageName, betaChannel(context))
        prefs.edit().putLong("checked_at", System.currentTimeMillis()).putString("cached", picked?.let { toJson(it) }).apply()
        offer(context, picked)
    }

    private fun offer(context: Context, release: ReplayRelease?): State {
        val state = when {
            release == null || release.versionCode <= BuildConfig.VERSION_CODE -> State.UpToDate
            else -> downloaded(context, release)?.let { State.ReadyToInstall(release, it) } ?: State.Available(release)
        }
        _state.value = state
        return state
    }

    private fun cached(context: Context): ReplayRelease? =
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getString("cached", null)?.let { fromJson(it) }

    private fun fetchCandidates(): List<ReplayRelease> {
        val releases = JSONArray(httpText(ReleasesApi))
        val out = ArrayList<ReplayRelease>()
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            val tag = r.optString("tag_name")
            if (r.optBoolean("draft") || !tag.startsWith("android-v")) continue
            val assets = r.optJSONArray("assets") ?: continue
            val meta = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == MetadataAsset } ?: continue
            val url = meta.optString("browser_download_url")
            if (!isOfficialDownload(url)) continue
            val text = runCatching { verifiedText(url) }.getOrNull() ?: continue
            // a release GitHub marks as a pre-release is beta, whatever its metadata says
            parseMetadata(text, tag)?.let { out += if (r.optBoolean("prerelease")) it.copy(channel = "beta") else it }
        }
        return out
    }

    // ---- remind me later

    /** the pop-up has been offered once in this run of the app; "Remind me later" and a dismissal both set it */
    @Volatile var promptedThisSession = false

    /** "Remind me later": the pop-up and the Home mark wait a day (24 hours), and the pop-up doesn't return this session */
    fun remindLater(context: Context, release: ReplayRelease) {
        promptedThisSession = true
        snooze(context, release, days = 1)
    }

    /** whether the pop-up should appear now: a real newer release, not offered yet this session, not waiting on a reminder */
    fun shouldPrompt(context: Context, release: ReplayRelease): Boolean =
        !promptedThisSession && release.versionCode > BuildConfig.VERSION_CODE && !isSnoozed(context, release)

    fun snooze(context: Context, release: ReplayRelease, days: Int = 3) {
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit()
            .putInt("snoozed_code", release.versionCode)
            .putLong("snoozed_until", System.currentTimeMillis() + days * 86_400_000L).apply()
    }

    /** the subtle "update available" mark on Home waits while the person asked to be reminded later */
    fun isSnoozed(context: Context, release: ReplayRelease): Boolean {
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        return p.getInt("snoozed_code", -1) == release.versionCode && System.currentTimeMillis() < p.getLong("snoozed_until", 0L)
    }

    fun betaChannel(context: Context): Boolean = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getBoolean("beta", false)

    fun setBetaChannel(context: Context, on: Boolean) {
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit().putBoolean("beta", on).remove("checked_at").apply()
    }

    // ---- downloading

    fun apkFile(context: Context, release: ReplayRelease): File = ApkVerifier.safeApkFile(context, release.apkName)

    /** the APK already here and still verified, if any (so it's never downloaded twice) */
    fun downloaded(context: Context, release: ReplayRelease): File? {
        val f = apkFile(context, release)
        if (!f.isFile || f.length() != release.apkSize) return null
        return f.takeIf { sha256Of(it) == release.sha256 && verifyApk(context, it, release) == null }
    }

    /**
     * Downloads [release]'s APK, resuming a part already fetched, then checks its size, SHA-256, package, signer and
     * version. Cancelling the coroutine stops it (the part is kept, so a retry resumes). Never installs anything.
     */
    suspend fun download(context: Context, release: ReplayRelease): State = withContext(Dispatchers.IO) {
        downloaded(context, release)?.let { return@withContext State.ReadyToInstall(release, it).also { s -> _state.value = s } }
        val target = apkFile(context, release)
        val part = File(target.parentFile, target.name + ".part")
        val free = target.parentFile?.usableSpace ?: 0L
        if (free < release.apkSize - part.length() + 20L * 1024 * 1024) {
            return@withContext State.Failed("storage", release).also { _state.value = it }
        }
        try {
            if (part.length() > release.apkSize) part.delete()
            var have = part.length()
            if (have < release.apkSize) {
                val conn = openDownload(release.apkUrl, have)
                try {
                    // a server that ignores the range starts again from the beginning
                    if (have > 0 && conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                        have = 0L
                        part.delete()
                    }
                    RandomAccessFile(part, "rw").use { out ->
                        out.seek(have)
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var lastShown = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                have += read
                                if (have > release.apkSize) throw IOException("larger than announced")
                                out.write(buffer, 0, read)
                                if (have - lastShown > 256 * 1024) {
                                    lastShown = have
                                    _state.value = State.Downloading(release, have.toFloat() / release.apkSize)
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
            if (part.length() != release.apkSize) return@withContext State.Failed("interrupted", release).also { _state.value = it }
            if (sha256Of(part) != release.sha256) {
                part.delete()
                return@withContext State.Failed("checksum", release).also { _state.value = it }
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            verifyApk(context, target, release)?.let { problem ->
                target.delete()
                return@withContext State.Failed(problem, release).also { _state.value = it }
            }
            State.ReadyToInstall(release, target).also { _state.value = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            _state.value = State.Available(release)
            throw e
        } catch (e: SecurityException) {
            Timber.tag(Tag).w(e, "untrusted download")
            State.Failed("untrusted", release).also { _state.value = it }
        } catch (e: IOException) {
            Timber.tag(Tag).w(e, "download stopped")
            State.Failed("interrupted", release).also { _state.value = it }
        }
    }

    /** null when [apk] is REPLAY, signed like this app, and newer than it; otherwise why not */
    private fun verifyApk(context: Context, apk: File, release: ReplayRelease): String? {
        if (!ApkVerifier.verifyUpdateApk(context, apk)) return "signature"
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0) ?: return "signature"
        if (info.packageName != context.packageName) return "signature"
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        if (code <= BuildConfig.VERSION_CODE || code != release.versionCode.toLong()) return "version"
        return null
    }

    /** removes a downloaded or half-downloaded update */
    fun discard(context: Context, release: ReplayRelease) {
        val f = apkFile(context, release)
        f.delete()
        File(f.parentFile, f.name + ".part").delete()
    }

    // ---- after an update

    /** once after REPLAY was updated: the version it's now on, for a short "updated" note; null otherwise */
    fun justUpdatedTo(context: Context): String? {
        val p = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        val seen = p.getInt("seen_code", -1)
        p.edit().putInt("seen_code", BuildConfig.VERSION_CODE).apply()
        if (seen != -1 && seen < BuildConfig.VERSION_CODE) {
            // the APK that installed it isn't needed any more
            runCatching { ApkVerifier.updatesDir(context).listFiles()?.forEach { it.delete() } }
            return BuildConfig.VERSION_NAME
        }
        return null
    }

    // ---- plumbing

    fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n == -1) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun httpText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "replay-android")
        }
        try {
            if (conn.responseCode != 200) throw IOException("GitHub answered ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** a small file from the official release path, following only checked redirects */
    private fun verifiedText(url: String): String {
        val conn = ApkVerifier.openVerifiedConnection(url)
        try {
            val text = conn.inputStream.bufferedReader().use { r ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val n = r.read(buf)
                    if (n == -1) break
                    sb.append(buf, 0, n)
                    if (sb.length > 256 * 1024) throw IOException("metadata too large")
                }
                sb.toString()
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** the APK from its official address, from [from] bytes on (every redirect checked by ApkVerifier) */
    private fun openDownload(url: String, from: Long): HttpURLConnection {
        if (!isOfficialDownload(url)) throw SecurityException("not an official REPLAY download")
        return ApkVerifier.openVerifiedConnection(url, rangeFrom = from)
    }

    private fun toJson(r: ReplayRelease) = JSONObject()
        .put("versionCode", r.versionCode).put("versionName", r.versionName).put("channel", r.channel).put("title", r.title)
        .put("notes", r.notes).put("minSdk", r.minSdk).put("publishedAt", r.publishedAt).put("packageName", r.packageName)
        .put("signingCertSha256", r.signingCertSha256).put("tag", r.tag).put("critical", r.critical)
        .put("apk", JSONObject().put("name", r.apkName).put("url", r.apkUrl).put("size", r.apkSize).put("sha256", r.sha256))
        .toString()

    private fun fromJson(text: String): ReplayRelease? = runCatching { parseMetadata(text, JSONObject(text).optString("tag")) }.getOrNull()

    private const val Tag = "ReplayUpdates"
}
