// SocialSdkPresence.kt
// ETC Labs: Discord Rich Presence through the Discord app on the phone, with Discord's official Social SDK (1.10+).

package com.mochyy.mochymusic.discord

import android.app.Activity
import android.content.Context
import com.mochyy.mochymusic.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Rich Presence without signing in: Discord's Social SDK (1.10+) sets it on Android "by directly communicating with a
 * running Discord client through RPC", with only the Application ID; no OAuth, no account linking. It needs the
 * Discord app installed and signed in on the same phone, and the SDK itself, which Discord releases once the Social
 * SDK is enabled for the application (Developer Portal → Discord Social SDK → Getting Started → Downloads).
 *
 * The SDK is only in builds made with `third_party/discord_social_sdk/discord_partner_sdk.aar` present
 * (`BuildConfig.DISCORD_SOCIAL_SDK`); without it this object reports unavailable and REPLAY uses the signed-in route.
 *
 * Everything native runs on one thread of its own, as the SDK expects its calls and its callbacks (pumped by
 * `RunCallbacks`) on one thread. Callbacks are pumped only while something is shown or a call is pending, so nothing
 * runs when no music is playing.
 */
object SocialSdkPresence {
    private const val Tag = "SocialSdkPresence"
    private const val DiscordPackage = "com.discord"

    private val thread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "discord-sdk") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + thread)
    private var pump: Job? = null
    @Volatile private var started = false
    @Volatile private var showing = false
    @Volatile private var pendingCalls = 0
    // after a clear, callbacks are pumped a little longer so the SDK can finish it, then the pump rests
    @Volatile private var drainUntil = 0L

    /** what the last call to Discord came back with: true for done, false for refused, null while waiting */
    @Volatile var lastResult: Boolean? = null
        private set
    @Volatile var lastError: String? = null
        private set

    private val libraryLoaded: Boolean by lazy {
        if (!BuildConfig.DISCORD_SOCIAL_SDK) return@lazy false
        runCatching { System.loadLibrary("discord_partner_sdk") }
        runCatching { System.loadLibrary("replay_discord"); true }.getOrElse {
            Timber.tag(Tag).w("Social SDK bridge couldn't load (${it.javaClass.simpleName})")
            false
        }
    }

    /** whether this build carries the Social SDK at all */
    val inBuild: Boolean get() = BuildConfig.DISCORD_SOCIAL_SDK && libraryLoaded

    /** the Discord app is on this phone (the RPC route talks to it; it must also be signed in, which only it knows) */
    fun discordInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(DiscordPackage, 0)
        true
    }.getOrDefault(false)

    /** the route can be tried: the SDK is in this build and the Discord app is installed */
    fun usable(context: Context): Boolean = inBuild && discordInstalled(context)

    /** the SDK's one Android setup step, from the main activity's onCreate (a no-op without the SDK) */
    fun attach(activity: Activity) {
        if (!inBuild) return
        runCatching {
            Class.forName("com.discord.socialsdk.DiscordSocialSdkInit")
                .getMethod("setEngineActivity", Activity::class.java)
                .invoke(null, activity)
        }.onFailure { Timber.tag(Tag).w("Social SDK setup call failed (${it.javaClass.simpleName})") }
    }

    /** sets the presence; [type] is Discord's activity type (2 = Listening); times are epoch seconds, 0 for none */
    suspend fun show(
        applicationId: Long,
        type: Int,
        name: String,
        details: String?,
        detailsUrl: String?,
        state: String?,
        largeImage: String?,
        largeText: String?,
        smallImage: String?,
        smallText: String?,
        startSeconds: Long,
        endSeconds: Long,
    ) = withContext(thread) {
        if (!inBuild) return@withContext
        if (!started) {
            nativeStart(applicationId)
            started = true
        }
        pendingCalls++
        lastResult = null
        nativeUpdate(type, name, details, detailsUrl, state, largeImage, largeText, smallImage, smallText, startSeconds, endSeconds)
        showing = true
        ensurePumping()
    }

    /** takes the presence down (music stopped, paused long enough, or Discord status turned off) */
    suspend fun clear() = withContext(thread) {
        if (!inBuild || !started || !showing) return@withContext
        nativeClear()
        showing = false
        drainUntil = System.currentTimeMillis() + 2_000L
        ensurePumping()
    }

    // callbacks are pumped every quarter second while a call is waiting, once a second while a presence is up (the SDK
    // keeps its link to the Discord app alive and reconnects through them), and not at all otherwise
    private fun ensurePumping() {
        if (pump?.isActive == true) return
        pump = scope.launch {
            while (isActive && (showing || pendingCalls > 0 || System.currentTimeMillis() < drainUntil)) {
                nativeRunCallbacks()
                delay(if (pendingCalls > 0) 250L else 1_000L)
            }
        }
    }

    /** called from the native side (inside RunCallbacks, on the SDK thread) when a call to Discord has an answer */
    @JvmStatic
    fun onResult(ok: Boolean, message: String?) {
        pendingCalls = (pendingCalls - 1).coerceAtLeast(0)
        lastResult = ok
        lastError = message?.takeIf { !ok }
        if (!ok) Timber.tag(Tag).w("Discord didn't take the presence: %s", message?.take(120))
    }

    private external fun nativeStart(applicationId: Long)
    private external fun nativeUpdate(
        type: Int, name: String, details: String?, detailsUrl: String?, state: String?,
        largeImage: String?, largeText: String?, smallImage: String?, smallText: String?,
        startSeconds: Long, endSeconds: Long,
    )
    private external fun nativeClear()
    private external fun nativeRunCallbacks()
}
