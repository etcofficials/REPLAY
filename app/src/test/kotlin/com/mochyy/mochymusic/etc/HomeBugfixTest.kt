package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.home.Fetched
import com.mochyy.mochymusic.etc.home.LoadProblem
import com.mochyy.mochymusic.etc.home.buildShelves
import com.mochyy.mochymusic.etc.home.firstReleases
import com.mochyy.mochymusic.etc.intel.SingleFlight
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

// ETC Labs: regression tests for the three bugs found on a phone (mix pages loading for ever, new releases always
// blaming the connection, See More crashing Home)
class HomeBugfixTest {
    private fun album(id: String) = AlbumItem(browseId = id, playlistId = "p$id", title = "Album $id", thumbnail = "https://example.invalid/$id.jpg")
    private fun playlist(id: String) = PlaylistItem(id = id, title = "Playlist $id")

    // ---- bug 1: a mix page loading for ever ----

    @Test
    fun aComputationCanAskForAnotherKeyWithoutWaitingOnItself() = runBlocking {
        // Super Mix asks for Mix 2 while it is being made; with the old single lock this never finished
        val flight = SingleFlight<String, String>(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val result = withTimeout(5_000) {
            flight.run("super") { "super+" + flight.run("discoveries") { "found" } }
        }
        assertEquals("super+found", result)
    }

    @Test
    fun theSameMixAskedForAtOnceIsMadeOnce() = runBlocking {
        val flight = SingleFlight<String, Int>(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val made = AtomicInteger()
        val results = (1..6).map { async(Dispatchers.Default) { flight.run("chill") { delay(200); made.incrementAndGet() } } }.awaitAll()
        assertEquals(1, made.get())
        assertTrue(results.all { it == 1 })
    }

    @Test
    fun aFailedMixIsTriedAgainNextTime() = runBlocking {
        val flight = SingleFlight<String, String>(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val first = runCatching { flight.run("calm") { error("catalogue down") } }
        assertTrue(first.isFailure)
        assertEquals("made", flight.run("calm") { "made" })
    }

    // ---- bug 2: new releases ----

    @Test
    fun theNextRealSourceIsUsedWhenTheFirstHasNothing() = runBlocking {
        val got = firstReleases(listOf({ Result.success(emptyList()) }, { Result.success(listOf(album("a"), album("b"))) }))
        assertTrue(got is Fetched.Ok && got.value.map { it.browseId } == listOf("a", "b"))
    }

    @Test
    fun noConnectionIsReportedAsOffline() = runBlocking {
        val got = firstReleases(listOf({ Result.failure(java.net.UnknownHostException("music.youtube.com")) }, { Result.failure(java.io.IOException("timeout")) }))
        assertEquals(Fetched.Problem(LoadProblem.Offline), got)
    }

    @Test
    fun aSourceErrorIsNotBlamedOnTheConnection() = runBlocking {
        val got = firstReleases(listOf({ Result.failure(IllegalStateException("parse")) }, { Result.success(emptyList()) }))
        assertEquals(Fetched.Problem(LoadProblem.SourceError), got)
    }

    @Test
    fun nothingAnywhereIsReportedAsEmpty() = runBlocking {
        val got = firstReleases(listOf({ Result.success(emptyList()) }, { Result.success(emptyList()) }))
        assertEquals(Fetched.Problem(LoadProblem.Empty), got)
    }

    @Test
    fun repeatedAlbumsAreShownOnce() = runBlocking {
        val got = firstReleases(listOf({ Result.success(listOf(album("a"), album("a"), album("b"))) }))
        assertTrue(got is Fetched.Ok && got.value.map { it.browseId } == listOf("a", "b"))
    }

    // ---- bug 3: Home crashing ----

    @Test
    fun shelvesNeverRepeatAnItem() {
        // a repeated key in a lazy row throws "Key … was already used" and crashes Home
        val section = HomePage.Section(title = "For you", items = listOf(album("a"), album("a"), album("b"), playlist("x"), playlist("x"), playlist("y")))
        val shelf = buildShelves(listOf(section)).single()
        assertEquals(listOf("a", "b"), shelf.albums.map { it.browseId })
        assertEquals(listOf("x", "y"), shelf.playlists.map { it.id })
    }

    @Test
    fun tabsAreNeverOpenedWithAPlainNavigate() {
        // a plain navigate to a bottom-bar tab pushes it onto the tab you're on, so it slides in and is pulled back
        // (Home's search bar, Albums and Artists, Profile's Settings); they must use navigateToTab
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        val plain = Regex("""\.navigate\((Screens\.(Search|Library|Settings|Home)\.route|"(search_input|library|settings|home)")\)""")
        val offenders = File(root, "app/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, line -> if (plain.containsMatchIn(line)) "${f.name}:${i + 1}" else null } }
            .toList()
        assertTrue("plain navigations to tabs: $offenders", offenders.isEmpty())
    }

    @Test
    fun everyPageHomeOpensIsRegistered() {
        // "See All" on New Releases went to a route with no page, which crashes navigation
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        val src = File(root, "app/src/main/kotlin/com/mochyy/mochymusic")
        val nav = File(src, "ui/screens/NavigationBuilder.kt").readText()
        val home = File(src, "etc/home/ReplayHome.kt").readText()
        assertTrue("New Releases has a page", nav.contains("composable(com.mochyy.mochymusic.etc.home.NewReleasesRoute)"))
        assertTrue("Home's See All uses it", home.contains("navController.navigate(NewReleasesRoute)"))
        // every plain route Home navigates to exists in the navigation graph
        val targets = Regex("""navigate\("([a-z_]+(?:/[a-z_]+)?)"\)""").findAll(home).map { it.groupValues[1] }.toSet()
        assertTrue(targets.isNotEmpty())
        for (t in targets) {
            val registered = nav.contains("\"$t\"") || nav.contains("\"$t/") || (t.startsWith("auto_playlist/") && nav.contains("\"auto_playlist/{playlist}\""))
            assertTrue("route $t is registered", registered)
        }
    }
}
