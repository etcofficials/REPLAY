package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.account.UsernameAvailability
import com.mochyy.mochymusic.etc.account.UsernameProblem
import com.mochyy.mochymusic.etc.account.UsernameRules
import com.mochyy.mochymusic.etc.account.usernameUnusable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UsernameRulesTest {
    @Test
    fun acceptsOrdinaryNames() {
        for (name in listOf("Kurox", "etc_fan", "a.b.c", "abc", "x".repeat(20), "  padded  ")) {
            assertNull(name, UsernameRules.check(name))
        }
    }

    @Test
    fun rejectsLengthCharactersEdgesAndReservedNames() {
        assertEquals(UsernameProblem.TooShort, UsernameRules.check("ab"))
        assertEquals(UsernameProblem.TooLong, UsernameRules.check("x".repeat(21)))
        assertEquals(UsernameProblem.BadCharacters, UsernameRules.check("has space"))
        assertEquals(UsernameProblem.BadCharacters, UsernameRules.check("emoji😀"))
        assertEquals(UsernameProblem.BadEdges, UsernameRules.check(".dot"))
        assertEquals(UsernameProblem.BadEdges, UsernameRules.check("dot."))
        assertEquals(UsernameProblem.BadEdges, UsernameRules.check("two..dots"))
        assertEquals(UsernameProblem.Reserved, UsernameRules.check("REPLAY"))
        assertEquals(UsernameProblem.Reserved, UsernameRules.check("Admin"))
    }

    @Test
    fun comparesWithoutCase() {
        assertEquals(UsernameRules.key("Kurox"), UsernameRules.key(" kurox "))
    }

    @Test
    fun reservedNamesMatchRegisteredOnes() {
        // the phone's list (checked offline, as typed) must be REPLAY Cloud's list (etc_reserved_usernames), or setup
        // would call a name reserved that the server would accept, or the other way round
        val migrations = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "supabase/migrations") }
            .first { it.isDirectory }
        val sql = migrations.resolve("20261214000000_etc_account.sql").readText()
        val insert = sql.substringAfter("insert into public.etc_reserved_usernames (username_key) values").substringBefore(";")
        // names later migrations took off the list
        val removed = migrations.listFiles().orEmpty().filter { it.name.endsWith(".sql") }.flatMap { file ->
            Regex("""delete from public\.etc_reserved_usernames where username_key = '([^']+)'""").findAll(file.readText()).map { it.groupValues[1] }.toList()
        }.toSet()
        val server = Regex("""\('([^']+)'\)""").findAll(insert).map { it.groupValues[1] }.toSet() - removed
        assertTrue("found the server's list", server.size > 10)
        for (name in server) {
            // "me" and "you" are refused for their length before the list is looked at
            if (name.length >= UsernameRules.MinLength) assertEquals(name, UsernameProblem.Reserved, UsernameRules.check(name))
            else assertTrue(name, UsernameRules.check(name) != null)
        }
        // ETC Labs' own handle is registrable again, on the server and in the app
        assertTrue("etcofficials no longer reserved on the server", "etcofficials" !in server)
        assertNull(UsernameRules.check("etcofficials"))
    }

    @Test
    fun reservedAndTakenNamesCantBeRegistered() {
        assertTrue(usernameUnusable(null, UsernameAvailability.Taken))
        assertTrue(usernameUnusable(null, UsernameAvailability.Reserved))
        assertTrue(usernameUnusable(UsernameProblem.TooShort, UsernameAvailability.NotChecked))
        assertFalse(usernameUnusable(null, UsernameAvailability.Available))
        // offline or unchecked: REPLAY Cloud decides when the account is made (it refuses taken and reserved names)
        assertFalse(usernameUnusable(null, UsernameAvailability.Offline))
        assertFalse(usernameUnusable(null, UsernameAvailability.NotChecked))
    }
}
