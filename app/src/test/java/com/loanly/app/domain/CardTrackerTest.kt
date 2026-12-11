package com.loanly.app.domain

import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import com.loanly.app.scan.CardSms
import com.loanly.app.scan.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CardTrackerTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val zone = ZoneOffset.UTC
    private var nextId = 1L

    /** Parses [body] the way the inbox scan does and stores it as a message row. */
    private fun msg(sender: String, body: String, on: LocalDate): DetectedMessage? {
        val p = MessageParser.parse(sender, body, on) ?: return null
        return DetectedMessage(
            id = nextId++, source = MessageSource.SMS, sender = sender, body = body,
            receivedAt = on.atTime(10, 0).toInstant(zone).toEpochMilli(), kind = p.kind, amount = p.amount,
            lender = p.lender, accountTail = p.accountTail, dueDate = p.dueDate, balance = p.balance,
            merchant = p.merchant, category = p.category, fingerprint = "f$nextId",
        )
    }

    private val bill = "Your HDFC Bank Credit Card XX4821 statement is generated. Total Amount Due Rs.31,480.00, Minimum Amount Due Rs.1,580.00. Payment Due Date 15-12-2026."
    private val spend = "Rs.640.00 spent on HDFC Bank Credit Card ending 4821 at SWIGGY on 02-12-26. Avl Lmt: Rs.1,68,520.00"

    @Test
    fun readsCardFacts() {
        val f = CardSms.read(bill, today)
        assertEquals("4821", f.last4)
        assertTrue(f.credit)
        assertEquals(31_480.0, f.totalDue!!, 0.01)
        assertEquals(1_580.0, f.minDue!!, 0.01)

        val s = CardSms.read(spend, today)
        assertEquals("4821", s.last4)
        assertEquals(168_520.0, s.availableLimit!!, 0.01)
        assertTrue(s.credit)

        assertEquals("1093", CardSms.tail("Payment of INR 6,000.00 has been received on your ICICI Bank Credit Card Account 4xxx xxxx xxxx 1093 on 05-Dec-26."))
        assertEquals("7730", CardSms.tail("Rs.2,000.00 spent on your SBI Credit Card ending 7730 at INDIAN OIL on 01/12/26."))
        assertFalse(CardSms.read("Rs 500 spent on your HDFC Bank Debit Card 1234 at DMART", today).credit)
    }

    @Test
    fun knowsCardNamesAndNetworks() {
        val f = CardSms.read("Thank you for using your Amazon Pay ICICI Bank Visa Credit Card XX1093", today)
        assertEquals("Amazon Pay", f.cardName)
        assertEquals(CardNetwork.VISA, f.network)
    }

    @Test
    fun cardPaymentIsKeptNotDropped() {
        val p = MessageParser.parse("VM-HDFCBK", "Payment of Rs 22,900.00 received towards your HDFC Bank Credit Card ending 4821. Thank you.", today)!!
        assertEquals(MessageKind.CARD_PAYMENT, p.kind)
        assertEquals(22_900.0, p.amount!!, 0.01)
        // Not a payment: a bill reminder that mentions what happens to late payments.
        val r = MessageParser.parse("VM-HDFCBK", bill + " Payment received after the due date attracts late fee.", today)!!
        assertEquals(MessageKind.CARD_BILL, r.kind)
    }

    @Test
    fun billPaymentsAndSpendsLandOnTheRightCard() {
        val card = CreditCard(id = 1, issuer = "HDFC Bank", name = "Regalia", last4 = "4821", creditLimit = 200_000.0)
        val other = CreditCard(id = 2, issuer = "HDFC Bank", last4 = "9999")
        val messages = listOfNotNull(
            msg("VM-HDFCBK", bill, LocalDate.of(2026, 11, 26)),
            msg("VM-HDFCBK", spend, LocalDate.of(2026, 12, 2)),
            msg("VM-HDFCBK", "Rs.3,299.00 spent on HDFC Bank Credit Card ending 9999 at AMAZON on 03-12-26. Avl Lmt: Rs.50,000", LocalDate.of(2026, 12, 3)),
        )
        val o = CardTracker.overview(listOf(card, other), emptyList(), emptyList(), messages, today, zone)
        val s = o.cards.first { it.card.id == 1L }
        assertEquals(BillState.UNPAID, s.state)
        assertEquals(31_480.0, s.leftToPay, 0.01)
        assertEquals(4L, s.daysToDue)
        assertEquals(1, s.spends.size)
        assertEquals(640.0, s.unbilled, 0.01)
        // Owed comes from the bank's available limit: 2,00,000 − 1,68,520.
        assertEquals(31_480.0, s.owed, 0.01)
        assertTrue(o.found.isEmpty())

        // Paying the minimum, then the rest.
        val min = CardPayment(id = 1, cardId = 1, paidOn = LocalDate.of(2026, 12, 5), amount = 1_580.0)
        val o2 = CardTracker.overview(listOf(card, other), emptyList(), listOf(min), messages, today, zone)
        assertEquals(BillState.MIN_PAID, o2.cards.first { it.card.id == 1L }.state)
        val paid = messages + listOfNotNull(msg("VM-HDFCBK", "Payment of Rs 29,900.00 received towards your HDFC Bank Credit Card ending 4821.", LocalDate.of(2026, 12, 9)))
        val o3 = CardTracker.overview(listOf(card, other), emptyList(), listOf(min), paid, today, zone)
        assertEquals(BillState.PAID, o3.cards.first { it.card.id == 1L }.state)
    }

    @Test
    fun overdueAndFoundCards() {
        val messages = listOfNotNull(
            msg("VM-HDFCBK", bill, LocalDate.of(2026, 11, 26)),
            msg("AD-SBICRD", "Rs.2,000.00 spent on your SBI Credit Card ending 7730 at INDIAN OIL on 01/12/26. Avl Lmt Rs 45,000", LocalDate.of(2026, 12, 1)),
        )
        val late = today.plusDays(10)
        val o = CardTracker.overview(listOf(CreditCard(id = 1, issuer = "HDFC Bank", last4 = "4821")), emptyList(), emptyList(), messages, late, zone)
        assertEquals(BillState.OVERDUE, o.cards.single().state)
        assertTrue(CardTracker.urgency(o.cards.single()) > 1f)
        val found = o.found.single()
        assertEquals("7730", found.last4)
        assertEquals("SBI Card", found.issuer)
        assertNull(o.cards.single().limit)
    }
}
