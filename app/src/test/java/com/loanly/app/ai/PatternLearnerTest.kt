package com.loanly.app.ai

import com.loanly.app.domain.SpendGroup
import com.loanly.app.domain.SpendIntel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternLearnerTest {
    @Test
    fun readsOneLinePerName_andIgnoresNoise() {
        val reply = """
            Here you go:
            Shree Ganesh Vadapav|FOOD
            - kumar autoworks | transport
            Unknown Place|SOMETHING
            not asked|FOOD
        """.trimIndent()
        val got = PatternLearner.parse(reply, listOf("Shree Ganesh Vadapav", "Kumar Autoworks", "Unknown Place"))
        assertEquals(SpendGroup.FOOD, got["shree ganesh vadapav"])
        assertEquals(SpendGroup.TRANSPORT, got["kumar autoworks"])
        assertFalse("an invalid group is dropped", "unknown place" in got)
        assertFalse("names that weren't asked are dropped", "not asked" in got)
    }

    @Test
    fun transferGroupsOtherThanPeopleAreNeverAccepted() {
        val got = PatternLearner.parse("Axis Card|CARD_PAY\nRahul|PEOPLE", listOf("Axis Card", "Rahul"))
        assertFalse("axis card" in got)
        assertEquals(SpendGroup.PEOPLE, got["rahul"])
    }

    @Test
    fun promptListsEveryName() {
        val p = PatternLearner.prompt(listOf("A One Traders", "Hotel Sai"))
        assertTrue(p.contains("A One Traders\n") && p.contains("Hotel Sai\n"))
        assertTrue(p.contains("name|GROUP"))
    }

    @Test
    fun likelyPeopleStayOnThePhone() {
        assertTrue(SpendIntel.mayBePerson("Neha Suresh Kulk"))
        assertTrue(SpendIntel.mayBePerson("Rahul"))
        assertFalse(SpendIntel.mayBePerson("Sai Medical"))
        assertFalse(SpendIntel.mayBePerson("Jay Ambe Kirana Stores Pvt"))
        assertFalse(SpendIntel.mayBePerson("Shop 42"))
    }

    @Test
    fun phoneNumbersAndCodesAreNotAskedAbout() {
        assertFalse(PatternLearner.worthAsking("9876543210"))
        assertFalse(PatternLearner.worthAsking("ab12345"))
        assertTrue(PatternLearner.worthAsking("Sonu Shop"))
    }

    @Test
    fun storedLearningSkipsUnknownGroupNames() {
        val parsed = SpendIntel.parseLearned(mapOf("hotel sai" to "FOOD", "x" to "NOT_A_GROUP"))
        assertEquals(mapOf("hotel sai" to SpendGroup.FOOD), parsed)
    }
}
