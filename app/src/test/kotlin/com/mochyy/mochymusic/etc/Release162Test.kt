package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.update.ReplayUpdates
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs 1.6.2: exactly one automatic update check per launch of REPLAY
class Release162Test {
    @Test
    fun onlyTheFirstAutomaticCheckOfALaunchGoesOut() {
        assertTrue("the first check of this launch asks GitHub", ReplayUpdates.claimLaunchCheck())
        repeat(5) { assertFalse("Home recomposing or coming back doesn't ask again", ReplayUpdates.claimLaunchCheck()) }
    }
}
