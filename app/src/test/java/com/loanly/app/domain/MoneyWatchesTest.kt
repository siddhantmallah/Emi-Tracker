package com.loanly.app.domain

import com.loanly.app.data.CreditCard
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Income
import com.loanly.app.data.IncomeType
import com.loanly.app.data.LentMoney
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanType
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import com.loanly.app.data.GoldPrices
import com.loanly.app.scan.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class MoneyWatchesTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val zone = ZoneOffset.UTC
    private var nextId = 1L

    /** Parses [body] the way the inbox scan does and stores it as a message row. */
    private fun sms(sender: String, body: String, on: LocalDate): DetectedMessage {
        val p = MessageParser.parse(sender, body, on) ?: error("not kept: $body")
        return DetectedMessage(
            id = nextId++, source = MessageSource.SMS, sender = sender, body = body,
            receivedAt = on.atTime(10, 0).toInstant(zone).toEpochMilli(), kind = p.kind, amount = p.amount,
            lender = p.lender, accountTail = p.accountTail, dueDate = p.dueDate, balance = p.balance,
            merchant = p.merchant, category = p.category, fingerprint = "f$nextId",
        )
    }

    private fun summary(loans: List<Loan> = emptyList(), incomes: List<Income> = emptyList(), on: LocalDate = today) =
        FinanceSummary.build(on, incomes, loans, emptyList(), loans.flatMap { it.assumedPayments(on) })

    // --- Card fee waiver ------------------------------------------------------------------------

    private val regalia = CreditCard(id = 1, issuer = "HDFC Bank", name = "Regalia", last4 = "4821", statementDay = 10, feeMonth = 3)

    private fun cardSpends(amount: Int, months: Int) = (0 until months).map { i ->
        val on = LocalDate.of(2026, 3, 15).plusMonths(i.toLong())
        sms("VM-HDFCBK", "Rs.$amount.00 spent on HDFC Bank Credit Card ending 4821 at AMAZON on ${on.dayOfMonth}-${on.monthValue}-26. Avl Lmt: Rs.1,00,000", on)
    }

    @Test
    fun knowsTheUsualFeeAndWaiver() {
        val t = CardFees.terms(regalia)
        assertEquals(2_500.0, t.fee!!, 0.01)
        assertEquals(300_000.0, t.waiverSpend!!, 0.01)
        assertTrue(t.fromCatalog)
        // The user's own fee replaces the catalog's, waiver included.
        val own = CardFees.terms(regalia.copy(annualFee = 1_000.0))
        assertEquals(1_000.0, own.fee!!, 0.01)
        assertNull(own.waiverSpend)
        assertTrue(CardFees.terms(CreditCard(issuer = "IDFC First Bank", name = "Select")).free)
    }

    @Test
    fun tracksSpendTowardsTheWaiver() {
        // March to November: nine months of spends so far this card year (December's is still to come).
        val o = CardTracker.overview(listOf(regalia), emptyList(), emptyList(), cardSpends(28_000, 10), today, zone)
        val w = CardFees.waiver(o.cards.single(), null, today)!!
        assertEquals(LocalDate.of(2027, 3, 10), w.feeDate)
        assertEquals(252_000.0, w.spent, 0.01)
        assertEquals(48_000.0, w.left, 0.01)
        assertTrue(w.onTrack(today))
        assertFalse(w.outOfReach(today))
        assertTrue(CardFees.nudge(w, today)!!.title.startsWith("Spend"))
        // Far from the target: better to ask for a waiver than to spend for it.
        val low = CardTracker.overview(listOf(regalia), emptyList(), emptyList(), cardSpends(5_000, 10), today, zone)
        val lw = CardFees.waiver(low.cards.single(), null, today)!!
        assertTrue(lw.outOfReach(today))
        assertTrue(CardFees.nudge(lw, today)!!.title.startsWith("Ask to waive"))
        // Months away from the fee date: nothing to say yet.
        assertNull(CardFees.nudge(lw, LocalDate.of(2026, 6, 1)))
    }

    @Test
    fun theFeeMonthComesFromTheFeeMessage() {
        val card = regalia.copy(feeMonth = null)
        val fee = Fee(FeeType.ANNUAL_FEE, 2_950.0, LocalDate.of(2026, 4, 10), "HDFC", "4821", onCard = true, messageId = 9)
        val report = FeeReport(listOf(fee), today.minusYears(1))
        assertEquals(LocalDate.of(2027, 4, 10), CardFees.feeDate(card, CardFees.lastCharged(card, report), today))
        assertNull(CardFees.feeDate(card, null, today))
    }

    @Test
    fun aBounceChargeInsideAMissedEmiMessageIsAFee() {
        val m = sms("VM-HDFCBK", "Your EMI of Rs 38,091.00 for Loan A/c XX1234 has bounced due to insufficient funds. Bounce charges of Rs 590 have been levied. -HDFC Bank", LocalDate.of(2026, 12, 6))
        assertEquals(MessageKind.EMI_MISSED, m.kind)
        val fee = FeeFinder.read(m, zone)!!
        assertEquals(FeeType.BOUNCE, fee.type)
        assertEquals(590.0, fee.amount, 0.01)
        // A warning that a charge will be levied is not a fee taken.
        val warn = sms("VM-HDFCBK", "Your EMI of Rs 38,091.00 for Loan A/c XX1234 has bounced. Bounce charges of Rs 590 will be levied. -HDFC Bank", LocalDate.of(2026, 12, 6))
        assertNull(FeeFinder.read(warn, zone))
    }

    // --- Tax-aware prepayment -------------------------------------------------------------------

    private val home = Loan(id = 1, name = "Home loan", type = LoanType.HOME, principal = 2_000_000.0, annualRate = 9.0, emi = 17_995.0, tenureMonths = 240, startDate = LocalDate.of(2025, 1, 1), dueDay = 5)
    private val car = Loan(id = 2, name = "Car loan", type = LoanType.CAR, principal = 800_000.0, annualRate = 8.5, emi = 16_413.0, tenureMonths = 60, startDate = LocalDate.of(2025, 1, 1), dueDay = 5)

    @Test
    fun taxFlipsWhichLoanToPrepay() {
        val loans = summary(listOf(home, car)).activeLoans
        // Old regime, 30% slab: the 9% home loan really costs 9 × (1 − 0.312) ≈ 6.2%.
        val old = TaxPrepay.options(loans, TaxProfile(TaxRegime.OLD, 30), today)
        assertEquals("Car loan", old.first().status.loan.name)
        val h = old.first { it.status.loan.type == LoanType.HOME }
        assertEquals(TaxBreak.HOME_24B, h.taxBreak)
        assertEquals(9.0 * (1 - 0.312), h.afterTax, 0.001)
        // New regime: no deduction, so the higher rate wins.
        val new = TaxPrepay.options(loans, TaxProfile(TaxRegime.NEW, 30), today)
        assertEquals("Home loan", new.first().status.loan.name)
        assertEquals(TaxBreak.HOME_NEW_REGIME, new.first().taxBreak)
    }

    @Test
    fun homeInterestAboveTheCapGetsNoBreak() {
        val big = home.copy(principal = 6_000_000.0, emi = 53_984.0)
        val o = TaxPrepay.options(summary(listOf(big, car)).activeLoans, TaxProfile(TaxRegime.OLD, 30), today)
        val h = o.first { it.status.loan.type == LoanType.HOME }
        assertTrue(h.yearInterest > TaxPrepay.HOME_INTEREST_CAP)
        assertEquals(TaxBreak.HOME_ABOVE_CAP, h.taxBreak)
        assertEquals(9.0, h.afterTax, 0.001)
    }

    @Test
    fun educationLoanInterestIsDeductibleForEightYears() {
        val edu = Loan(id = 3, name = "Education", type = LoanType.EDUCATION, principal = 1_000_000.0, annualRate = 10.0, emi = 13_215.0, tenureMonths = 120, startDate = LocalDate.of(2022, 1, 1), dueDay = 5)
        val o = TaxPrepay.options(summary(listOf(edu)).activeLoans, TaxProfile(TaxRegime.OLD, 20), today).single()
        assertEquals(TaxBreak.EDUCATION_80E, o.taxBreak)
        assertEquals(10.0 * (1 - 0.208), o.afterTax, 0.001)
        val later = TaxPrepay.options(summary(listOf(edu)).activeLoans, TaxProfile(TaxRegime.OLD, 20), LocalDate.of(2030, 6, 1)).single()
        assertEquals(TaxBreak.EDUCATION_EXPIRED, later.taxBreak)
    }

    // --- Salary delay ---------------------------------------------------------------------------

    private fun salaryCredit(on: LocalDate) = sms(
        "VM-HDFCBK", "Rs 85,000.00 credited to a/c XX1234 on ${on.dayOfMonth}-${on.monthValue}-26 by NEFT SALARY ACME TECHNOLOGIES PVT LTD. Avl Bal Rs 1,02,345.00 -HDFC Bank", on,
    )

    private val salaryIncome = Income(source = "Salary", type = IncomeType.SALARY, amount = 85_000.0, creditDay = 1)
    private val emiLoan = Loan(id = 5, name = "Bike loan", type = LoanType.CAR, principal = 100_000.0, annualRate = 11.0, emi = 4_500.0, tenureMonths = 24, startDate = LocalDate.of(2026, 6, 1), dueDay = 15)

    @Test
    fun creditsKeepTheAmountNotTheBalance() {
        val m = salaryCredit(LocalDate.of(2026, 11, 1))
        assertEquals(MessageKind.BALANCE, m.kind)
        assertEquals(85_000.0, m.amount!!, 0.01)
        assertEquals(102_345.0, m.balance!!, 0.01)
    }

    @Test
    fun noticesALateSalary() {
        val pays = listOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 30)).map(::salaryCredit)
        val s = summary(listOf(emiLoan), listOf(salaryIncome))
        assertEquals(3, SalaryWatch.credits(pays, 85_000.0, today, zone).size)
        // Usually by the 1st (30 Oct counts as November's, paid early); 11 Dec is ten days late.
        // A card bill already overdue isn't one of the payments waiting on this salary.
        val overdue = DueItem("Test Bank •• 1111", "Card bill", 20_000.0, today.minusDays(5), -5, isLoan = false, refId = 9, cardId = 9)
        val d = SalaryWatch.check(s, pays, listOf(overdue), null, today, zone)!!
        assertEquals(LocalDate.of(2026, 12, 1), d.expectedOn)
        assertEquals(10L, d.daysLate)
        assertEquals("Bike loan", d.dues.single().title)
        assertEquals(Tone.ALERT, SalaryWatch.nudge(d).tone)
        // Once it lands, nothing more to say.
        assertNull(SalaryWatch.check(s, pays + salaryCredit(LocalDate.of(2026, 12, 8)), emptyList(), null, today, zone))
        // On the day it's due, it isn't late yet.
        assertNull(SalaryWatch.check(s, pays, emptyList(), null, LocalDate.of(2026, 12, 1), zone))
    }

    @Test
    fun aWeekendPayDayMovesToMonday() {
        // 1 November 2026 is a Sunday.
        val pays = listOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 1)).map(::salaryCredit)
        val mon = LocalDate.of(2026, 11, 2)
        val tue = LocalDate.of(2026, 11, 3)
        val loans = listOf(emiLoan.copy(dueDay = 5))
        assertNull(SalaryWatch.check(summary(loans, listOf(salaryIncome), mon), pays, emptyList(), null, mon, zone))
        assertNotNull(SalaryWatch.check(summary(loans, listOf(salaryIncome), tue), pays, emptyList(), null, tue, zone))
    }

    @Test
    fun oneSalaryCreditIsEnoughToNoticeTheNextIsLate() {
        // A new job: one salary so far, by NEFT from the company, nothing entered in Budgee.
        val pay = sms(
            "JM-HSBCIN",
            "HSBC: A/c 003-123***-004 is credited with INR 91,500.00+ on 06NOV at 18.38.06 with UTR AUBLH26310000001 as NEFT from ABCD A/c ***0123 of ACME PRIVATE L*** . Your Avl Bal is INR 91,800.00 .",
            LocalDate.of(2026, 11, 6),
        )
        assertEquals(1, SalaryWatch.credits(listOf(pay), 0.0, today, zone).size)
        // The next EMI is on 5 Jan: not this week, but still what the late salary puts at risk.
        val loans = listOf(emiLoan.copy(dueDay = 5))
        val d = SalaryWatch.check(summary(loans), listOf(pay), emptyList(), null, today, zone)!!
        // 6 Dec 2026 is a Sunday, so Monday the 7th; 11 Dec is four days on.
        assertEquals(LocalDate.of(2026, 12, 7), d.expectedOn)
        assertEquals(4L, d.daysLate)
        assertFalse(d.soon)
        assertEquals(LocalDate.of(2027, 1, 5), d.dues.single().date)
        assertEquals(Tone.HEADS_UP, SalaryWatch.nudge(d).tone)
        // The pay day the user entered counts when it is later than the one seen.
        val twelfth = Income(source = "Salary", type = IncomeType.SALARY, amount = 91_500.0, creditDay = 12)
        assertNull(SalaryWatch.check(summary(loans, listOf(twelfth)), listOf(pay), emptyList(), null, today, zone))
    }

    // --- Subscriptions --------------------------------------------------------------------------

    @Test
    fun readsAutopayMessages() {
        val set = MessageParser.parse("VM-HDFCBK", "Your UPI AutoPay mandate of Rs 649.00 has been successfully created for Netflix via HDFC Bank UPI. UMN 1234@hdfc", today)!!
        assertEquals(MessageKind.MANDATE, set.kind)
        assertEquals("Netflix", set.merchant)
        assertEquals(649.0, set.amount!!, 0.01)
        val notice = MessageParser.parse("AD-ICICIB", "Rs 199.00 will be debited on 14-12-2026 from your ICICI Bank Credit Card XX1093 towards Spotify as per e-mandate.", today)!!
        assertEquals(MessageKind.MANDATE, notice.kind)
        assertEquals(LocalDate.of(2026, 12, 14), notice.dueDate)
        val gone = MessageParser.parse("VM-HDFCBK", "UPI AutoPay mandate for Hotstar has been revoked successfully.", today)!!
        assertEquals(MessageKind.MANDATE, gone.kind)
    }

    private fun spend(name: String, amount: Int, on: LocalDate, autopay: Boolean = true) = sms(
        "VM-HDFCBK", "Rs.$amount.00 debited from a/c XX1234 on ${on.dayOfMonth}-${on.monthValue}-26 ${if (autopay) "via UPI AutoPay " else ""}to $name. Ref 123", on,
    )

    @Test
    fun findsSubscriptionsAndPriceRises() {
        val messages = listOf(
            spend("Netflix", 499, LocalDate.of(2026, 9, 5)),
            spend("Netflix", 499, LocalDate.of(2026, 10, 5)),
            spend("Netflix", 649, LocalDate.of(2026, 11, 5)),
            // A shop visited monthly is not a subscription.
            spend("Dmart", 3_200, LocalDate.of(2026, 9, 9), autopay = false),
            spend("Dmart", 2_900, LocalDate.of(2026, 10, 9), autopay = false),
            spend("Dmart", 3_100, LocalDate.of(2026, 11, 9), autopay = false),
            sms("VM-HDFCBK", "Your UPI AutoPay mandate of Rs 2.00 has been successfully created for Spotify via HDFC Bank UPI.", LocalDate.of(2026, 12, 2)),
            sms("VM-HDFCBK", "Your UPI AutoPay mandate of Rs 999.00 has been successfully created for Cult via HDFC Bank UPI.", LocalDate.of(2026, 5, 2)),
        )
        val r = Subscriptions.report(messages, today, zone)
        val netflix = r.subs.first { it.name == "Netflix" }
        assertEquals(1, netflix.everyMonths)
        assertEquals(649.0, netflix.amount, 0.01)
        assertEquals(499.0, netflix.previousAmount!!, 0.01)
        assertTrue(SubFlag.PRICE_UP in netflix.flags)
        assertEquals(PayRail.UPI, netflix.rail)
        assertTrue(r.subs.none { it.name == "Dmart" })
        assertTrue(SubFlag.TRIAL in r.subs.first { it.name == "Spotify" }.flags)
        assertTrue(SubFlag.IDLE in r.subs.first { it.name == "Cult" }.flags)
        assertEquals(649.0, r.monthly, 0.01)
        assertTrue(Subscriptions.howToCancel(netflix).first().startsWith("Netflix"))
        assertEquals(3, Subscriptions.nudges(r, today).size)
    }

    @Test
    fun readsMoreBankAutopayFormats() {
        fun p(sender: String, body: String) = MessageParser.parse(sender, body, today)!!
        val created = p("CP-FEDBNK-S", "Dear Customer, You have successfully created a mandate on Zee5 for a ASPRESENTED frequency starting from 01-12-2026 for a maximum amount of Rs 299.00 Mandate Ref No- abc123@fbl - Federal Bank")
        assertEquals(MessageKind.MANDATE, created.kind)
        assertEquals("Zee5", created.merchant)
        // A mandate that ran is a spend, paid to the mandate's payee.
        val ran = p("CP-FEDBNK-S", "Dear Customer, Your mandate with ref no- abc123@fbl registered against Zee5 for Rs 99.00 successfully executed on 01-12-2026 10:14:05. TXN Ref No -123456789012- Federal Bank")
        assertEquals(MessageKind.SPEND, ran.kind)
        assertEquals("Zee5", ran.merchant)
        assertEquals(99.0, ran.amount!!, 0.01)
        val revoked = p("VA-SBIUPI-S", "UPI-Mandate successfully Revoked  by Notion for Rs1900.00 -SBI")
        assertEquals("Notion", revoked.merchant)
        val noRupee = p("JM-HSBCIN-S", "Dear Customer, Your HSBC UPI AutoPay Mandate for 399.00 is successfully created towards Netflix from 01/12/2026 to 31/12/2036 for ASPRESENTED deduction from A/c No XXXXXX1234")
        assertEquals(399.0, noRupee.amount!!, 0.01)
        assertEquals("Netflix", noRupee.merchant)
        val si = p("JX-ICICIT-T", "We have successfully processed payment of INR 49.00 to Merchant Canva, as per Standing Instruction Abc123 on 01/12/2026 for ICICI Bank Credit Card 1234.")
        assertEquals(MessageKind.SPEND, si.kind)
        assertEquals("Canva", si.merchant)
    }

    @Test
    fun twoPlansFromOnePayeeAreTwoSubscriptions() {
        fun charge(amount: Int, on: LocalDate) = sms("AD-FEDBNK-T", "Debited Rs $amount.00 from a/c X1234 for UPI mandate towards Google Play on ${on.dayOfMonth}-${on.monthValue}-2026 01:45:20. Ref: 123456789012. - Federal Bank", on)
        val messages = listOf(
            charge(199, LocalDate.of(2026, 11, 6)), charge(70, LocalDate.of(2026, 11, 6)),
            charge(199, LocalDate.of(2026, 12, 6)), charge(70, LocalDate.of(2026, 12, 6)),
            // The same payee under a longer name, and a new autopay for a real amount: new, not a trial.
            sms("AD-SBIUPI-S", "UPI-Mandate successfully created towards Airtel for Rs5000.00 -SBI", LocalDate.of(2026, 8, 24)),
            sms("AD-AIRINF-S", "Hi! We have registered your request for Standing Instruction on your Bank a/c through UPI for Airtel Postpaid number 9999999999.", LocalDate.of(2026, 8, 24)),
            sms("AX-HSBCIN-S", "Dear Customer, Your HSBC UPI AutoPay Mandate for 2400.00 is successfully created towards Notion from 01/12/2026 to 30/11/2056 for ASPRESENTED deduction from A/c No XXXXXX1234", LocalDate.of(2026, 12, 1)),
        )
        val r = Subscriptions.report(messages, today, zone)
        val play = r.subs.filter { it.name == "Google Play" }
        assertEquals(setOf(199.0, 70.0), play.map { it.amount }.toSet())
        assertTrue(play.all { it.everyMonths == 1 })
        assertEquals(r.subs.size, r.subs.map { it.key }.toSet().size)
        assertEquals(1, r.subs.count { it.name.startsWith("Airtel") })
        val airtel = r.subs.single { it.name.startsWith("Airtel") }
        assertTrue(SubFlag.IDLE in airtel.flags)
        assertEquals(5_000.0, airtel.amount, 0.01)
        assertTrue(r.subs.single { it.name == "Notion" }.flags.isEmpty())
    }

    @Test
    fun renewalNoticesAndOneOffChargesReadRight() {
        val notice = MessageParser.parse("AD-AIRTEL-S", "Your annual Canva subscription is due for renewal. If you do not wish to continue, please cancel your auto-renewal mandate before the renewal date to avoid any additional charges.", today)!!
        assertEquals(MessageKind.MANDATE, notice.kind)
        assertEquals("Canva", notice.merchant)
        assertTrue(MessageParser.isGenericPayee("Standing Instruction"))
        assertTrue(MessageParser.isGenericPayee("Renewal"))
        val messages = listOf(
            // A months-old renewal notice that never led anywhere: nothing to show.
            sms("AD-AIRTEL-S", "Your annual Canva subscription is due for renewal. If you do not wish to continue, please cancel your auto-renewal mandate before the renewal date.", LocalDate.of(2026, 7, 11)),
            // Set up and charged the same day: a live autopay, with its last charge.
            sms("AX-HSBCIN-S", "Dear Customer, Your HSBC UPI AutoPay Mandate for 2400.00 is successfully created towards Notion from 01/12/2026 to 30/11/2056 for ASPRESENTED deduction from A/c No XXXXXX1234", LocalDate.of(2026, 12, 1)),
            sms("JM-HSBCIN-S", "INR 1081.40 is paid from HSBC account XXXXXX1234 to Notion on 01-Dec-26 with ref 123456789012. If this is not done by you, call 18002673456 to report.", LocalDate.of(2026, 12, 1)),
        )
        val r = Subscriptions.report(messages, today, zone)
        assertTrue(r.subs.none { it.name == "Canva" })
        val notion = r.subs.single()
        assertEquals("Notion", notion.name)
        assertEquals(1_081.40, notion.amount, 0.01)
        assertEquals(LocalDate.of(2026, 12, 1), notion.lastCharged)
        assertTrue(notion.flags.isEmpty())
    }

    @Test
    fun aRevokedMandateIsGone() {
        val messages = listOf(
            sms("VM-HDFCBK", "Your UPI AutoPay mandate of Rs 999.00 has been successfully created for Cult via HDFC Bank UPI.", LocalDate.of(2026, 5, 2)),
            sms("VM-HDFCBK", "UPI AutoPay mandate for Cult has been revoked successfully.", LocalDate.of(2026, 6, 2)),
        )
        assertTrue(Subscriptions.report(messages, today, zone).isEmpty)
    }

    @Test
    fun keepsAMonthlyOrYearlyBeat() {
        val d = LocalDate.of(2026, 1, 3)
        assertEquals(1, Subscriptions.rhythm(listOf(d, d.plusDays(31), d.plusDays(59))))
        assertEquals(12, Subscriptions.rhythm(listOf(d, d.plusDays(366))))
        assertNull(Subscriptions.rhythm(listOf(d, d.plusDays(31))))
        assertNull(Subscriptions.rhythm(listOf(d, d.plusDays(12), d.plusDays(50))))
    }

    // --- Money lent -----------------------------------------------------------------------------

    @Test
    fun remindsGentlyAboutMoneyLent() {
        val l = LentMoney(id = 1, person = "Rahul Sharma", amount = 20_000.0, lentOn = LocalDate.of(2026, 10, 1))
        assertEquals(LocalDate.of(2026, 10, 31), Lending.remindOn(l, LocalDate.of(2026, 10, 20)))
        // Then every three weeks.
        assertEquals(LocalDate.of(2026, 11, 21), Lending.remindOn(l, today))
        assertTrue(Lending.due(l, today))
        assertFalse(Lending.due(l, LocalDate.of(2026, 10, 30)))
        val text = Lending.reminder(l, today, upi = true)
        assertTrue(text.startsWith("Hi Rahul"))
        assertTrue(text.contains("UPI"))
        assertEquals("Rahul Sharma still has ₹20,000", Lending.nudges(listOf(l), today).single().title)
        // Part paid back, then settled.
        val part = l.copy(returned = 5_000.0)
        assertEquals(15_000.0, Lending.outstanding(listOf(part)), 0.01)
        assertTrue(Lending.reminder(part, today, upi = false).contains("still left"))
        assertTrue(Lending.nudges(listOf(l.copy(returned = 20_000.0, closedOn = today)), today).isEmpty())
    }

    @Test
    fun suggestsTransfersToPeople() {
        val txns = listOf(
            SpendTxn(LocalDateTime.of(2026, 12, 5, 10, 0), 15_000.0, "Amit Verma", SpendGroup.PEOPLE),
            SpendTxn(LocalDateTime.of(2026, 12, 6, 10, 0), 500.0, "Chai Wala", SpendGroup.PEOPLE),
            SpendTxn(LocalDateTime.of(2026, 12, 6, 10, 0), 15_000.0, "Croma", SpendGroup.SHOPPING),
        )
        assertEquals(listOf("Amit Verma"), Lending.hints(txns, emptyList(), today).map { it.person })
        // Money sent to the user's own account in another bank is not a loan.
        val own = txns + SpendTxn(LocalDateTime.of(2026, 12, 7, 10, 0), 15_000.0, "PRIYA R NAIR", SpendGroup.PEOPLE)
        assertEquals(listOf("Amit Verma"), Lending.hints(own, emptyList(), today, self = "Priya Nair").map { it.person })
        assertFalse(Lending.isSelf("Priya Sharma", "Priya Nair"))
        // Without the user's name: the same sum credited to another of their accounts that day.
        val landed = sms("AX-AUBANK-S", "Credited INR 15,000.00 to A/c X1111 on 07-DEC-2026 Ref UPI/CR/123456789012/PRIYA R NAI. Bal INR 15,052.54. -AU Bank", LocalDate.of(2026, 12, 7))
        val outgoing = sms("BT-YESBAK-S", "Your a/c no. XXXXXXXX2222 is debited  for Rs.15000.00 on 07-12-26 and a/c  XXXXXXXX111 credited (IMPS Ref no  123456789012). Warm Regards, YES Bank", LocalDate.of(2026, 12, 7))
        val credits = Lending.credits(listOf(landed, outgoing), zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 7) to 15_000.0), credits)
        assertEquals(listOf("Amit Verma"), Lending.hints(own, emptyList(), today, credits = credits).map { it.person })
        val noted = LentMoney(person = "Amit", amount = 15_000.0, lentOn = LocalDate.of(2026, 12, 5))
        assertTrue(Lending.hints(txns, listOf(noted), today).isEmpty())
    }

    // --- Gold loans -----------------------------------------------------------------------------

    private fun goldLoan(owed: Double) = Loan(
        id = 9, name = "Gold loan", type = LoanType.GOLD, principal = owed, annualRate = 0.0001, emi = owed / 12, tenureMonths = 12,
        startDate = LocalDate.of(2026, 12, 20), dueDay = 20, goldGrams = 50.0, goldKarat = 22,
    )

    private fun quote(perGram: Double) = GoldQuote(perGram, "INR", Instant.parse("2026-12-11T09:30:54Z"))

    @Test
    fun watchesTheGoldAgainstTheLimit() {
        // 50 g of 22K at ₹12,000/g (24K) is worth ₹5.5 lakh. A ₹3.5 lakh loan: 64%, limit 80%.
        val s = summary(listOf(goldLoan(350_000.0))).activeLoans
        val safe = GoldWatch.check(s.single(), quote(12_000.0), india = true)!!
        assertEquals(550_000.0, safe.value, 1.0)
        assertEquals(0.80, safe.cap, 1e-9)
        assertEquals(GoldRisk.SAFE, safe.risk)
        assertEquals(1 - (350_000.0 / 550_000.0) / 0.80, safe.dropToCap, 1e-6)
        assertNull(GoldWatch.nudge(safe, today))
        // Gold falls 25%: the loan is now 85% of the gold's value.
        val fallen = GoldWatch.check(s.single(), quote(9_000.0), india = true)!!
        assertEquals(GoldRisk.MARGIN_CALL, fallen.risk)
        assertEquals(350_000.0 - 412_500.0 * 0.80, fallen.repayToCap, 1.0)
        assertEquals(Tone.ALERT, GoldWatch.nudge(fallen, today)!!.tone)
        assertEquals(GoldRisk.AUCTION, GoldWatch.check(s.single(), quote(8_000.0), india = true)!!.risk)
        // No weight entered: nothing to check, but the page asks for it.
        val bare = summary(listOf(goldLoan(350_000.0).copy(goldGrams = null))).activeLoans
        assertNull(GoldWatch.check(bare.single(), quote(12_000.0), india = true))
        assertEquals(1, GoldWatch.missingWeight(bare).size)
    }

    @Test
    fun rbiLimitsByLoanSize() {
        assertEquals(0.85, GoldWatch.cap(200_000.0, india = true), 1e-9)
        assertEquals(0.80, GoldWatch.cap(400_000.0, india = true), 1e-9)
        assertEquals(0.75, GoldWatch.cap(900_000.0, india = true), 1e-9)
        assertEquals(0.75, GoldWatch.cap(200_000.0, india = false), 1e-9)
    }

    @Test
    fun readsTheGoldPriceFeed() {
        val json = """{"currency":"INR","currencySymbol":"₹","exchangeRate":92.8376,"name":"Gold","price":345984.38440875197,"symbol":"XAU","updatedAt":"2026-12-11T09:30:54Z"}"""
        val q = GoldPrices.parse(json, "INR")!!
        assertEquals(345_984.384 / GoldWatch.TROY_OUNCE_GRAMS * 1.06, q.perGram24k, 0.01)
        assertEquals(Instant.parse("2026-12-11T09:30:54Z"), q.at)
        assertNull(GoldPrices.parse(json, "USD"))
        assertNull(GoldPrices.parse("""{"error":"rate limited"}""", "INR"))
    }
}
