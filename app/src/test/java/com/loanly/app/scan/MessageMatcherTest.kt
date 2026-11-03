package com.loanly.app.scan

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanType
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import com.loanly.app.data.PaymentSource
import com.loanly.app.data.ReviewState
import com.loanly.app.domain.LoanMath
import com.loanly.app.domain.assumedPayments
import com.loanly.app.domain.status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MessageMatcherTest {
    private val today = LocalDate.of(2026, 11, 6)
    private val car = Loan(
        id = 1, name = "Car loan", lender = "HDFC Bank", type = LoanType.CAR, principal = 600_000.0, annualRate = 9.0,
        emi = 12_455.0, tenureMonths = 60, startDate = LocalDate.of(2025, 1, 5), dueDay = 5,
    )
    private val home = Loan(
        id = 2, name = "Home loan", lender = "SBI", type = LoanType.HOME, principal = 3_000_000.0, annualRate = 8.5,
        emi = LoanMath.emi(3_000_000.0, 8.5, 240), tenureMonths = 240, startDate = LocalDate.of(2024, 6, 10), dueDay = 10,
    )

    private fun decide(sender: String, body: String, date: LocalDate, payments: Map<Long, List<com.loanly.app.data.LoanPayment>>): Decision {
        val loans = listOf(car, home).map { it.status(today, payments[it.id] ?: it.assumedPayments(today)) }
        val p = MessageParser.parse(sender, body, date)!!
        return MessageMatcher.decide(p, body, date, today, loans)
    }

    @Test
    fun bankDebitAndLenderReceiptTickOnlyOneEmi() {
        // EMI 22 is overdue; the 5 Nov bank debit ticked it. The lender's receipt the same day must
        // not tick EMI 23 as well.
        val ticks = car.assumedPayments(today).filter { it.instalment!! < 22 } +
            com.loanly.app.data.LoanPayment(loanId = car.id, instalment = 22, paidOn = LocalDate.of(2026, 11, 5), source = PaymentSource.SMS)
        val d = decide(
            "AD-HDFCBK", "We have received your EMI payment of Rs 12,455 for your Car Loan.", LocalDate.of(2026, 11, 5),
            mapOf(car.id to ticks),
        )
        assertNull(d.action)
    }

    @Test
    fun bounceDoesNotUntickARepaymentMadeAfterIt() {
        // NACH bounced on 5 Nov; the user paid on 7 Nov (SMS tick); a late bounce notice arrives on 8 Nov.
        val ticks = car.assumedPayments(today).map {
            if (it.instalment == 23) it.copy(source = PaymentSource.SMS, paidOn = LocalDate.of(2026, 11, 7)) else it
        }
        val d = decide(
            "VK-HDFCBK", "Your car loan EMI of Rs 12,455 presented on 05-Nov-26 has bounced. Charges of Rs 590 apply.",
            LocalDate.of(2026, 11, 8), mapOf(car.id to ticks),
        )
        assertNull(d.action)
    }

    @Test
    fun emiDebitTicksTheMissingEmi() {
        // EMI 23 (05 Nov) not yet ticked: today is after it, but the loan's ticks stop at 22.
        val payments = mapOf(car.id to car.assumedPayments(LocalDate.of(2026, 11, 5)))
        val d = decide("VM-HDFCBK", "Rs 12,455 debited from a/c XX4321 towards EMI for loan a/c 7788.", LocalDate.of(2026, 11, 5), payments)
        assertEquals(ReviewState.APPLIED, d.state)
        val tick = d.action as LoanAction.Tick
        assertEquals(car.id, tick.loanId)
        assertEquals(23, tick.instalment)
        assertNull(tick.amount)
    }

    @Test
    fun emiDebitConfirmsAnAssumedTick() {
        val d = decide("VM-HDFCBK", "Rs 12,455 debited from a/c XX4321 towards EMI for loan a/c 7788.", LocalDate.of(2026, 11, 5), emptyMap())
        val confirm = d.action as LoanAction.Confirm
        assertEquals(23, confirm.payment.instalment)
        assertEquals(PaymentSource.AUTO, confirm.payment.source)
    }

    @Test
    fun duplicateSmsForSameEmiIsIgnored() {
        val ticks = car.assumedPayments(today).map {
            if (it.instalment == 23) it.copy(source = PaymentSource.SMS, paidOn = LocalDate.of(2026, 11, 5)) else it
        }
        val d = decide(
            "AD-HDFCBK", "We have received your EMI payment of Rs 12,455 for your Car Loan.", LocalDate.of(2026, 11, 6),
            mapOf(car.id to ticks),
        )
        assertNull(d.action)
        assertEquals(ReviewState.INFO, d.state)
    }

    @Test
    fun bounceUnticksTheAssumedEmi() {
        val d = decide(
            "VK-HDFCBK", "Your EMI of Rs 12,455 for car loan presented on 05-Nov-26 has bounced due to insufficient funds.",
            LocalDate.of(2026, 11, 6), emptyMap(),
        )
        assertEquals(ReviewState.APPLIED, d.state)
        assertEquals(23, (d.action as LoanAction.Untick).payment.instalment)
    }

    @Test
    fun balanceAndRateChangesAreSuggestedNotApplied() {
        val balance = decide(
            "VM-SBIINB", "Your Home Loan a/c XX9001 principal outstanding is Rs 25,10,000 as on 31-Oct-26.", LocalDate.of(2026, 11, 1), emptyMap(),
        )
        assertEquals(ReviewState.NEW, balance.state)
        assertTrue(balance.action == null && balance.loanId == home.id)

        val rate = decide(
            "VM-SBIINB", "Rate of interest on your Home Loan is revised to 8.75% w.e.f. 01-Nov-26.", LocalDate.of(2026, 11, 1), emptyMap(),
        )
        assertEquals(ReviewState.NEW, rate.state)
        assertEquals(home.id, rate.loanId)
    }

    @Test
    fun unknownLenderEmiWaitsForReview() {
        val d = decide("VM-KOTAKB", "EMI of Rs 4,100 for loan a/c XX1111 debited from your account.", LocalDate.of(2026, 11, 3), emptyMap())
        assertEquals(ReviewState.NEW, d.state)
        assertNull(d.loanId)
    }

    private fun refined(sender: String, body: String, date: LocalDate): Decision {
        val loans = listOf(car, home).map { it.status(today, it.assumedPayments(date)) }
        val p = MessageMatcher.refine(MessageParser.parse(sender, body, date)!!, date, loans)
        return MessageMatcher.decide(p, body, date, today, loans)
    }

    @Test
    fun plainBankDebitOfTheExactEmiTicksIt() {
        // No "EMI" or "loan" anywhere: only the amount and the date link it.
        val d = refined("JM-HSBCIN-S", "HSBC: Dear Customer, your HSBC A/c 003-406***-006 has been debited with INR 12,455.00- on 05NOV as per your request . Your avl Bal is 3,236.05 .", LocalDate.of(2026, 11, 5))
        assertEquals(ReviewState.APPLIED, d.state)
        assertEquals(23, (d.action as LoanAction.Tick).instalment)
    }

    @Test
    fun upiToTheLenderTicksIt() {
        val d = refined("AX-FEDBNK-S", "Debited Rs 12455.00 from a/c X5512 on 07Nov26 11:04 via UPI to HDFC Bank Car Loan. Ref 666628795590.Bal Rs 5412.62.", LocalDate.of(2026, 11, 7))
        assertEquals(ReviewState.APPLIED, d.state)
        assertEquals(car.id, d.loanId)
    }

    @Test
    fun latePaymentClearsTheOldestOverdueEmi() {
        // EMI 22 (05 Oct) bounced and was unticked; a payment on 27 Oct pays it, not November's.
        val ticks = car.assumedPayments(today).filter { it.instalment != 22 && it.instalment != 23 }
        val loans = listOf(car, home).map { it.status(today, if (it.id == car.id) ticks else it.assumedPayments(today)) }
        val body = "Debited Rs 12455.00 from a/c X5512 on 27Oct26 via UPI to HDFC Bank Car Loan. Ref 666628795590."
        val date = LocalDate.of(2026, 10, 27)
        val p = MessageMatcher.refine(MessageParser.parse("AX-FEDBNK-S", body, date)!!, date, loans)
        assertEquals(22, (MessageMatcher.decide(p, body, date, today, loans).action as LoanAction.Tick).instalment)
    }

    @Test
    fun emiSizedTransferToAPersonOnlyAsks() {
        val d = refined("AD-HSBCIN-S", "INR 12455.00 is paid from HSBC account XXXXXX5006 to RAHUL KUMAR SHARMA on 04-Nov-26 with ref 664328795984.", LocalDate.of(2026, 11, 4))
        assertEquals(ReviewState.NEW, d.state)
        assertEquals(car.id, d.loanId)
        assertNull(d.action)
    }

    @Test
    fun ordinarySpendStaysASpend() {
        val loans = listOf(car, home).map { it.status(today) }
        val p = MessageParser.parse("VM-ICICIB", "Rs 649.00 debited from A/c XX4321 on 05-Nov-26 to VPA netflix@icici.", LocalDate.of(2026, 11, 5))!!
        assertEquals(MessageKind.SPEND, MessageMatcher.refine(p, LocalDate.of(2026, 11, 5), loans).kind)
    }

    @Test
    fun recurringSubscriptionIsSuggested() {
        fun spend(merchant: String, amount: Double, date: LocalDate) = DetectedMessage(
            source = MessageSource.SMS, sender = "VM-ICICIB", body = "", kind = MessageKind.SPEND, amount = amount,
            merchant = merchant, category = ExpenseCategory.SUBSCRIPTIONS, fingerprint = "$merchant$date",
            receivedAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        val messages = listOf(
            spend("Netflix", 649.0, LocalDate.of(2026, 9, 3)),
            spend("Netflix", 649.0, LocalDate.of(2026, 10, 3)),
            spend("Swiggy", 420.0, LocalDate.of(2026, 10, 12)),
        )
        val found = SpendAnalysis.recurring(messages, emptyList(), today)
        assertEquals(listOf("Netflix"), found.map { it.merchant })
        assertEquals(3, found.single().dueDay)

        val planned = Expense(name = "Netflix", category = ExpenseCategory.SUBSCRIPTIONS, amount = 649.0, dueDay = 3, startDate = today)
        assertTrue(SpendAnalysis.recurring(messages, listOf(planned), today).isEmpty())
    }
}
