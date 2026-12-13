// EtcAuthActivity.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.etc.sync.EtcCloudSync
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EtcEntryPoint {
    fun etcAccount(): EtcAccount
    fun etcCloudSync(): EtcCloudSync
    fun etcLegacy(): EtcLegacy
}

/** Google's sign-in page, through Supabase, sends the browser back here with a one-time code; this hands it on and goes back to the app */
class EtcAuthActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent?.data?.let { redirect ->
            EntryPointAccessors.fromApplication(applicationContext, EtcEntryPoint::class.java).etcAccount().handleRedirect(redirect)
        }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
