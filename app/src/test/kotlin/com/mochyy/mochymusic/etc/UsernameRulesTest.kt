package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.account.UsernameProblem
import com.mochyy.mochymusic.etc.account.UsernameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}
