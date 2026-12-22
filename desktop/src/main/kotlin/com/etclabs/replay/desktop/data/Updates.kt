// Updates.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** one Windows release as its metadata (`replay-windows-update.json`, attached to each `windows-v*` GitHub release) describes it */
data class WinRelease(
    val versionName: String,
    val versionCode: Int,
    val channel: String,
    val notes: String,
    val publishedAt: String,
    val installerName: String,
    val installerUrl: String,
    val size: Long,
    val sha256: String,
    val minVersionCode: Int,
    val critical: Boolean,
    val tag: String,
)

/**
 * REPLAY for Windows' updates, the same rules as the Android updater: only the official GitHub releases of
 * etcofficials/REPLAY, only a `windows-v*` release with Windows metadata (an Android APK is never offered here), only a
 * newer version, a download from the official address checked against the published SHA-256 and size before anything
 * runs, and nothing installed without the person choosing to. The installer is per-user and keeps %APPDATA%\REPLAY
 * (settings, the session, the library cache) as it is.
 */
object Updates {
    private const val Owner = "etcofficials"
    private const val Repo = "REPLAY"
    private const val MetadataAsset = "replay-windows-update.json"
    private const val ReleasesApi = "https://api.github.com/repos/$Owner/$Repo/releases?per_page=30"
    private const val DownloadPrefix = "https://github.com/$Owner/$Repo/releases/download/"
    private const val CheckEveryMs = 12 * 3_600_000L

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: WinRelease) : State
        data class Downloading(val release: WinRelease, val progress: Float) : State
        data class Ready(val release: WinRelease, val installer: File) : State
        data class Failed(val reason: String, val release: WinRelease? = null) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** "1.2.3" → 10203; anything unreadable is 0 (never newer) */
    fun codeOf(version: String): Int {
        val parts = version.trim().removePrefix("v").split('.', '-', ' ').mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty()) return 0
        return parts.getOrElse(0) { 0 } * 10_000 + parts.getOrElse(1) { 0 } * 100 + parts.getOrElse(2) { 0 }
    }

    val installedCode: Int get() = codeOf(BuildConfig.VERSION)

    /** the version as people see it, the same as on Android and the website: "2.0", not the package's "2.0.0" */
    fun shownVersion(version: String): String = if (version.count { it == '.' } == 2) version.removeSuffix(".0") else version
    val installedName: String get() = shownVersion(BuildConfig.VERSION)

    fun isOfficialDownload(url: String): Boolean = url.startsWith(DownloadPrefix) && !url.contains("..")

    /** a release's metadata, or null when it's malformed or isn't for Windows */
    fun parse(text: String, tag: String): WinRelease? = runCatching {
        val j = JSONObject(text)
        if (j.optString("platform") != "windows") return null
        val inst = j.getJSONObject("installer")
        WinRelease(
            versionName = j.getString("versionName"),
            versionCode = j.optInt("versionCode", codeOf(j.getString("versionName"))),
            channel = j.optString("channel", "stable").lowercase(),
            notes = j.optString("notes", ""),
            publishedAt = j.optString("publishedAt", ""),
            installerName = inst.getString("name"),
            installerUrl = inst.getString("url"),
            size = inst.getLong("size"),
            sha256 = inst.getString("sha256").lowercase(),
            minVersionCode = j.optInt("minVersionCode", 0),
            critical = j.optBoolean("critical", false),
            tag = tag,
        )
    }.getOrNull()

    /** the newest release this PC may update to, or null: Windows only, official, newer, a well-formed checksum */
    fun pick(candidates: List<WinRelease>, installed: Int, beta: Boolean): WinRelease? = candidates
        .filter { it.versionCode > installed }
        .filter { beta || it.channel == "stable" }
        .filter { isOfficialDownload(it.installerUrl) && it.installerName.endsWith(".exe", ignoreCase = true) }
        .filter { it.sha256.matches(Regex("[0-9a-f]{64}")) && it.size > 0 }
        .maxByOrNull { it.versionCode }

    suspend fun check(force: Boolean): State = withContext(Dispatchers.IO) {
        val last = Settings.get("upd_checked_at", "0").toLongOrNull() ?: 0L
        if (!force && System.currentTimeMillis() - last < CheckEveryMs) {
            cached()?.let { return@withContext offer(it) }
            return@withContext State.UpToDate.also { if (_state.value is State.Idle) _state.value = it }
        }
        _state.value = State.Checking
        val candidates = runCatching { fetch() }.getOrElse {
            return@withContext State.Failed(if (it is java.io.IOException) "offline" else "metadata").also { s -> _state.value = s }
        }
        val picked = pick(candidates, installedCode, Settings.getBool("upd_beta", false))
        Settings.put("upd_checked_at", System.currentTimeMillis().toString())
        Settings.put("upd_cached", picked?.let { toJson(it) } ?: "")
        offer(picked)
    }

    private fun offer(r: WinRelease?): State {
        val s = when {
            r == null || r.versionCode <= installedCode -> State.UpToDate
            else -> downloaded(r)?.let { State.Ready(r, it) } ?: State.Available(r)
        }
        _state.value = s
        return s
    }

    private fun cached(): WinRelease? = Settings.get("upd_cached", "").takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?.let { parse(it.toString(), it.optString("tag")) }

    private fun fetch(): List<WinRelease> {
        val releases = JSONArray(text(ReleasesApi))
        val out = ArrayList<WinRelease>()
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            val tag = r.optString("tag_name")
            if (r.optBoolean("draft") || !tag.startsWith("windows-v")) continue
            val assets = r.optJSONArray("assets") ?: continue
            val meta = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == MetadataAsset } ?: continue
            val url = meta.optString("browser_download_url")
            if (!isOfficialDownload(url)) continue
            val parsed = runCatching { parse(text(url), tag) }.getOrNull() ?: continue
            out += if (r.optBoolean("prerelease")) parsed.copy(channel = "beta") else parsed
        }
        return out
    }

    private fun text(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "REPLAY-Windows/${BuildConfig.VERSION}").build()
        Cloud.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("http ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    // ---- remind me later

    @Volatile var promptedThisSession = false

    fun remindLater(r: WinRelease) {
        promptedThisSession = true
        Settings.put("upd_snooze_code", r.versionCode)
        Settings.put("upd_snooze_until", (System.currentTimeMillis() + 24 * 3_600_000L).toString())
    }

    fun isSnoozed(r: WinRelease): Boolean =
        Settings.get("upd_snooze_code", "-1").toIntOrNull() == r.versionCode &&
            System.currentTimeMillis() < (Settings.get("upd_snooze_until", "0").toLongOrNull() ?: 0L)

    fun shouldPrompt(r: WinRelease): Boolean = !promptedThisSession && r.versionCode > installedCode && !isSnoozed(r)

    // ---- download and install

    private fun dir() = AppDirs.file("updates").apply { mkdirs() }
    private fun target(r: WinRelease) = File(dir(), "${r.tag}-${r.installerName}".replace(Regex("[^A-Za-z0-9._-]"), "_"))

    /** a finished download that still matches the release, or null */
    fun downloaded(r: WinRelease): File? = target(r).takeIf { it.isFile && it.length() == r.size && sha256Of(it) == r.sha256 }

    /** downloads the installer (resuming a partial download), then checks size and SHA-256; a mismatch is deleted, never run */
    suspend fun download(r: WinRelease): State = withContext(Dispatchers.IO) {
        if (!isOfficialDownload(r.installerUrl)) return@withContext State.Failed("untrusted", r).also { _state.value = it }
        downloaded(r)?.let { return@withContext State.Ready(r, it).also { s -> _state.value = s } }
        val part = File(dir(), target(r).name + ".part")
        if (part.length() > r.size) part.delete()
        _state.value = State.Downloading(r, part.length().toFloat() / r.size)
        val result = runCatching {
            val from = part.length()
            val req = Request.Builder().url(r.installerUrl).header("User-Agent", "REPLAY-Windows/${BuildConfig.VERSION}")
                .apply { if (from > 0) header("Range", "bytes=$from-") }.build()
            Cloud.http.newBuilder().readTimeout(60, java.util.concurrent.TimeUnit.SECONDS).callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw java.io.IOException("http ${resp.code}")
                    val resumed = resp.code == 206
                    RandomAccessFile(part, "rw").use { out ->
                        if (resumed) out.seek(from) else out.setLength(0)
                        var done = if (resumed) from else 0L
                        val buf = ByteArray(64 * 1024)
                        val input = resp.body!!.byteStream()
                        var lastShown = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (done - lastShown > 256 * 1024) { lastShown = done; _state.value = State.Downloading(r, (done.toFloat() / r.size).coerceIn(0f, 1f)) }
                        }
                    }
                }
            if (part.length() != r.size) throw IllegalStateException("size")
            if (sha256Of(part) != r.sha256) { part.delete(); throw IllegalStateException("checksum") }
            val final = target(r)
            final.delete()
            if (!part.renameTo(final)) throw java.io.IOException("rename")
            final
        }
        val s = result.fold({ State.Ready(r, it) }, { e ->
            State.Failed(when (e.message) { "checksum" -> "checksum"; "size" -> "size"; else -> if (e is java.io.IOException) "offline" else "download" }, r)
        })
        _state.value = s
        s
    }

    /**
     * Runs the checked installer quietly and then starts REPLAY again; the app closes first so its files can be replaced.
     * The installer keeps the person's data. Returns false (and runs nothing) if the file no longer matches.
     */
    fun installAndRestart(r: WinRelease, installer: File): Boolean {
        if (!installer.isFile || installer.length() != r.size || sha256Of(installer) != r.sha256) {
            _state.value = State.Failed("checksum", r)
            return false
        }
        val self = ProcessHandle.current().info().command().orElse(null)?.takeIf { it.endsWith(".exe", ignoreCase = true) && !it.endsWith("java.exe", true) && !it.endsWith("javaw.exe", true) }
        val relaunch = if (self != null) " & start \"\" \"$self\"" else ""
        val cmd = "timeout /t 2 /nobreak >nul & start /wait \"\" \"${installer.absolutePath}\" /SILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS$relaunch"
        return runCatching { ProcessBuilder("cmd", "/c", cmd).start(); true }.getOrDefault(false)
    }

    fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun toJson(r: WinRelease) = JSONObject()
        .put("platform", "windows").put("versionName", r.versionName).put("versionCode", r.versionCode).put("channel", r.channel)
        .put("notes", r.notes).put("publishedAt", r.publishedAt).put("minVersionCode", r.minVersionCode).put("critical", r.critical).put("tag", r.tag)
        .put("installer", JSONObject().put("name", r.installerName).put("url", r.installerUrl).put("size", r.size).put("sha256", r.sha256))
        .toString()

    /** the notes' own bullet points, short */
    fun whatsNew(notes: String): String = notes.lineSequence().map { it.trim() }
        .takeWhile { !it.startsWith("### Details") && !it.startsWith("### Testing") }
        .filter { it.startsWith("- ") }.map { "• " + it.removePrefix("- ").replace("**", "").replace("`", "") }
        .take(6).joinToString("\n")
}
