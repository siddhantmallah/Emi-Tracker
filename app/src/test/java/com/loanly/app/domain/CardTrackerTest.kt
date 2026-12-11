package com.loanly.app.domain

import com.loanly.app.data.CardBill
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import com.loanly.app.scan.CardCatalog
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
        // The other HDFC card gets only its own spend, and no bill: the bill names 4821.
        val o2nd = o.cards.first { it.card.id == 2L }
        assertEquals(listOf(3_299.0), o2nd.spends.map { it.amount })
        assertEquals(BillState.NO_BILL, o2nd.state)
        assertEquals(50_000.0, o2nd.availableLimit!!, 0.01)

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

    @Test
    fun aPaymentReportedTwiceCountsOnce() {
        val card = CreditCard(id = 1, issuer = "HDFC Bank", last4 = "4821")
        val payment = "Payment of Rs 31,480.00 received towards your HDFC Bank Credit Card ending 4821."
        val messages = listOf(
            msg("VM-HDFCBK", bill, LocalDate.of(2026, 11, 26))!!,
            // The same payment from two of the bank's senders.
            msg("VM-HDFCBK", payment, LocalDate.of(2026, 12, 9))!!,
            msg("AD-HDFCBK", payment, LocalDate.of(2026, 12, 9))!!,
        )
        val s = CardTracker.overview(listOf(card), emptyList(), emptyList(), messages, today, zone).cards.single()
        assertEquals(1, s.payments.size)
        assertEquals(BillState.PAID, s.state)

        // The user also marked it paid by hand: still one payment, the one they typed.
        val typed = CardPayment(id = 7, cardId = 1, paidOn = LocalDate.of(2026, 12, 8), amount = 31_480.0)
        val s2 = CardTracker.overview(listOf(card), emptyList(), listOf(typed), messages, today, zone).cards.single()
        assertEquals(listOf(7L), s2.payments.map { it.paymentId })
        assertEquals(31_480.0, s2.paidTowardsBill, 0.01)
        // List keys never clash between typed and reported payments.
        assertTrue(CardPaid(today, 1.0, paymentId = 3).key != CardPaid(today, 1.0, messageId = 3).key)
    }

    @Test
    fun cardsWithNoBillAreNotAllPaid() {
        val card = CreditCard(id = 1, issuer = "HDFC Bank", last4 = "4821", statementDay = 26)
        val o = CardTracker.overview(listOf(card), emptyList(), emptyList(), emptyList(), today, zone)
        val s = o.cards.single()
        assertEquals(BillState.NO_BILL, s.state)
        assertEquals(LocalDate.of(2026, 12, 26), s.nextStatement)
        assertTrue(CardTracker.dueLabel(s).startsWith("Statement "))
        assertTrue(CardInsights.nudges(o, null, today).none { it.key == "card-clear" })

        val paid = CardTracker.overview(
            listOf(card), listOf(CardBill(id = 1, cardId = 1, dueDate = today.plusDays(4), totalDue = 900.0)),
            listOf(CardPayment(id = 1, cardId = 1, paidOn = today, amount = 900.0)), emptyList(), today, zone,
        )
        assertEquals(BillState.PAID, paid.cards.single().state)
        assertTrue(CardInsights.nudges(paid, null, today).any { it.key == "card-clear" })
    }

    @Test
    fun dueLabels() {
        val card = CreditCard(id = 1, issuer = "HDFC Bank", last4 = "4821")
        fun status(due: LocalDate, paid: Double = 0.0) = CardTracker.overview(
            listOf(card), listOf(CardBill(id = 1, cardId = 1, dueDate = due, totalDue = 10_000.0, minDue = 500.0, statementDate = due.minusDays(20))),
            if (paid > 0) listOf(CardPayment(id = 1, cardId = 1, paidOn = due.minusDays(5), amount = paid)) else emptyList(),
            emptyList(), today, zone,
        ).cards.single()
        assertEquals("Due today", CardTracker.dueLabel(status(today)))
        assertEquals("Due tomorrow", CardTracker.dueLabel(status(today.plusDays(1))))
        assertEquals("Due in 4 days", CardTracker.dueLabel(status(today.plusDays(4))))
        assertEquals("Overdue 6d", CardTracker.dueLabel(status(today.minusDays(6))))
        // The minimum was paid and the date has passed: not "Due" a past date.
        val min = status(today.minusDays(3), paid = 500.0)
        assertEquals(BillState.MIN_PAID, min.state)
        assertEquals("Minimum paid", CardTracker.dueLabel(min))
    }

    @Test
    fun theCycleStartsAfterTheLatestStatement() {
        // The last bill is from October; the card's statement day says a newer cycle began on 27 November.
        val card = CreditCard(id = 1, issuer = "HDFC Bank", last4 = "4821", statementDay = 26)
        val old = CardBill(id = 1, cardId = 1, dueDate = LocalDate.of(2026, 11, 15), totalDue = 5_000.0, statementDate = LocalDate.of(2026, 10, 26))
        val s = CardTracker.overview(listOf(card), listOf(old), emptyList(), emptyList(), today, zone).cards.single()
        assertEquals(LocalDate.of(2026, 11, 27), s.cycleStart)
    }

    @Test
    fun foundCardsAreGroupedAndSkippedWhenTracked() {
        val sbi = "Rs.2,000.00 spent on your SBI Credit Card ending 7730 at INDIAN OIL on 01/12/26. Avl Lmt Rs 45,000"
        val messages = listOfNotNull(
            msg("AD-SBICRD", sbi, LocalDate.of(2026, 12, 1)),
            msg("AD-SBICRD", sbi.replace("INDIAN OIL", "DMART"), LocalDate.of(2026, 12, 4)),
        )
        val found = CardTracker.overview(emptyList(), emptyList(), emptyList(), messages, today, zone).found.single()
        assertEquals(2, found.messages)
        assertEquals("7730", found.last4)
        // The user's only SBI card, entered without its last 4: the messages are already covered.
        val tracked = CreditCard(id = 1, issuer = "SBI Card")
        assertTrue(CardTracker.overview(listOf(tracked), emptyList(), emptyList(), messages, today, zone).found.isEmpty())
    }

    @Test
    fun issuersBudgeeDoesNotKnowStillGroup() {
        assertEquals(CardTracker.issuerKey("OneCard"), CardTracker.issuerKey("AD-ONECRD-S"))
        assertEquals("zetbnk", CardTracker.issuerKey("VM-ZETBNK-S"))
        assertEquals(CardTracker.issuerKey("VM-ZETBNK-S"), CardTracker.issuerKey("JD-ZETBNK"))
        assertTrue("SimplyCLICK" in CardCatalog.namesFor("SBI Card"))
        assertTrue("Regalia" in CardCatalog.namesFor("HDFC"))
    }
}
