package com.loanly.app.scan

import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CreditCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Published test card numbers only (they pass the Luhn check but belong to no one).
class CardScanTest {
    @Test
    fun luhnAndNetworks() {
        assertTrue(CardNumbers.luhn("4111111111111111"))
        assertFalse(CardNumbers.luhn("4111111111111112"))
        assertEquals(CardNetwork.VISA, CardNumbers.network("4111111111111111"))
        assertEquals(CardNetwork.MASTERCARD, CardNumbers.network("5555555555554444"))
        assertEquals(CardNetwork.MASTERCARD, CardNumbers.network("2223003122003222"))
        assertEquals(CardNetwork.AMEX, CardNumbers.network("378282246310005"))
        assertEquals(CardNetwork.RUPAY, CardNumbers.network("6080012345678903"))
    }

    @Test
    fun readsTheFrontOfACard() {
        val text = """
            HDFC BANK
            Regalia
            4111 1111 1111 1111
            VALID THRU 12/29
            A KUMAR
            VISA
        """.trimIndent()
        val c = CardScan.read(text)!!
        assertEquals("1111", c.last4)
        assertEquals(CardNetwork.VISA, c.network)
        assertEquals("HDFC Bank", c.issuer)
        assertEquals("Regalia", c.name)
        // Nothing in the result holds more than the last 4 digits.
        assertFalse(c.toString().contains("41111111"))
    }

    @Test
    fun fixesMisreadDigitsAndSplitLines() {
        assertEquals("4444", CardScan.read("5555 5555 S555 4444\nmastercard")!!.last4)
        assertEquals("0005", CardScan.read("AMERICAN EXPRESS\n3782 822463\n10005")!!.last4)
        assertEquals(CardNetwork.AMEX, CardScan.read("3782 822463 10005")!!.network)
        // Out-of-order groups are not guessed at: a swapped order passes the checksum too.
        assertNull(CardScan.read("1111 1111 1111\n4111"))
    }

    @Test
    fun ignoresNumbersThatAreNotCards() {
        assertNull(CardScan.read("Customer care 1800 202 6161\nwww.hdfcbank.com"))
        assertNull(CardScan.read("4111 1111 1111 1112"))
    }

    @Test
    fun masksFullCardNumbersInMessages() {
        val sms = "Rs 640 spent on card 4111-1111-1111-1111 at Swiggy. Ref 123456789012. Avl lmt Rs 1,51,651"
        val masked = SensitiveText.mask(sms)
        assertEquals("Rs 640 spent on card XX1111 at Swiggy. Ref 123456789012. Avl lmt Rs 1,51,651", masked)
        // Already-masked numbers, amounts and short references are left alone.
        val bank = "Card XX4821 debited Rs 11,370.00 on 05-01-26. UPI Ref 412345678901"
        assertEquals(bank, SensitiveText.mask(bank))
        // A long number that isn't a card number stays as it is.
        assertEquals("Txn id 1234567890123456", SensitiveText.mask("Txn id 1234567890123456"))
    }

    @Test
    fun storedCardsKeepOnlyTheLastFour() {
        val c = CreditCard(issuer = "HDFC Bank", name = "4111 1111 1111 1111", last4 = "4111111111111111", notes = "pin near 5555555555554444")
            .withoutCardData()
        assertEquals("1111", c.last4)
        assertEquals("XX1111", c.name)
        assertEquals("pin near XX4444", c.notes)
    }

    @Test
    fun rebuildsRowsFromWhereWordsSit() {
        // A card tilted 8 degrees, with the reader listing the first group last.
        val t = Math.toRadians(8.0)
        fun at(text: String, x: Float, y: Float) = CardScan.Piece(text, (x * Math.cos(t) - y * Math.sin(t)).toFloat(), (x * Math.sin(t) + y * Math.cos(t)).toFloat(), 60f)
        val pieces = listOf(
            at("1111", 520f, 600f), at("1111", 860f, 600f), at("1111", 1200f, 600f), at("4111", 180f, 600f),
            at("BANK", 420f, 100f), at("HDFC", 150f, 100f),
            at("12/29", 600f, 780f), at("VALID", 150f, 780f), at("THRU", 360f, 780f),
        ).shuffled(java.util.Random(7))
        val text = CardScan.rows(pieces, 8f)
        assertEquals("HDFC BANK\n4111 1111 1111 1111\nVALID THRU 12/29", text)
        assertEquals("1111", CardScan.read(text)!!.last4)
    }
}
