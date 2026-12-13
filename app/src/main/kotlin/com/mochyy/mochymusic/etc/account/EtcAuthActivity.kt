// EtcAuthActivity.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.
// (The browser sign-in activity that used to live here went with Google sign-in; ETC Account signs in inside the app.)

package com.mochyy.mochymusic.etc.account

import com.mochyy.mochymusic.etc.sync.EtcCloudSync
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** REPLAY's account services for code Hilt doesn't build (composables, workers) */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface EtcEntryPoint {
    fun etcAccount(): EtcAccount
    fun etcCloudSync(): EtcCloudSync
    fun etcLegacy(): EtcLegacy
    fun blendRepository(): com.mochyy.mochymusic.etc.blend.BlendRepository
}
