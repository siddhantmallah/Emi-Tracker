package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import com.loanly.app.data.MessageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class SpendIntelTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 9)

    private fun spend(merchant: String?, amount: Double, date: LocalDate, hour: Int = 12, category: ExpenseCategory = ExpenseCategory.OTHER, body: String = "UPI debit") =
        DetectedMessage(
            source = MessageSource.SMS, sender = "BANK", body = body,
            receivedAt = date.atTime(hour, 0).toInstant(zone).toEpochMilli(),
            kind = MessageKind.SPEND, amount = amount, merchant = merchant, category = category,
            fingerprint = "$merchant-$amount-$date-$hour",
        )

    @Test
    fun classifiesEverydayPayees() {
        assertEquals(SpendGroup.PAAN, SpendIntel.classify("Gupta Pan Bi", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.FOOD, SpendIntel.classify("Yadav Tea St", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.FOOD, SpendIntel.classify("M M Chai Wal", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.HEALTH, SpendIntel.classify("Royal Chemis", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.GROCERY, SpendIntel.classify("Mukand Super", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.BILLS, SpendIntel.classify("Vibha Communication", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.SUBSCRIPTIONS, SpendIntel.classify("Google", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.PEOPLE, SpendIntel.classify("Rahul Nishad", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.PEOPLE, SpendIntel.classify("nehakulkarni7", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.TRANSFER, SpendIntel.classify(null, ExpenseCategory.OTHER, "IMPS Debit Alert"))
        assertEquals(SpendGroup.SHOPPING, SpendIntel.classify("Some Brand", ExpenseCategory.SHOPPING, ""))
        assertEquals(SpendGroup.PEOPLE, SpendIntel.classify("Neha Suresh Kulkarni", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.PEOPLE, SpendIntel.classify("Rohanverma143-5", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.PEOPLE, SpendIntel.classify("Kavitajoshi", ExpenseCategory.OTHER, "paid to kavitajoshi1991@okicici on 04-Nov"))
        assertEquals(SpendGroup.HEALTH, SpendIntel.classify("Royal Chemists", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.SHOPPING, SpendIntel.classify("Fashion Creat Vibe", ExpenseCategory.OTHER, ""))
    }

    @Test
    fun keepsCardBillsAndOwnTransfersOutOfSpending() {
        assertEquals(SpendGroup.CARD_PAY, SpendIntel.classify(null, ExpenseCategory.OTHER, "Update from CRED wallet: Your payment of Rs.95000.0, made with CRED wallet, was successful."))
        assertEquals(SpendGroup.CARD_PAY, SpendIntel.classify(null, ExpenseCategory.OTHER, "INR 5,165.00 spent using ICICI Bank Card XX1004 on 20-Nov-26 on Cred. Avl Limit"))
        assertEquals(SpendGroup.TRANSFER, SpendIntel.classify(null, ExpenseCategory.OTHER, "Your a/c no. XXXX2650 is debited for Rs.50000.00 on 28-09-26 and a/c XXXX730 credited (IMPS Ref no 1)."))
        assertEquals(SpendGroup.CARD_PAY, SpendIntel.classify("Freopay", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.CARD_PAY, SpendIntel.classify("Au Small Finance Bank", ExpenseCategory.OTHER, ""))
        assertEquals(SpendGroup.TRANSFER, SpendIntel.classify(null, ExpenseCategory.OTHER, "your HSBC A/c has been debited with INR 12,546.00 on 08DEC as per your request"))
        assertEquals("SNAPMINT FINANCIAL SERVICES PRIVATE LIMITED", SpendIntel.upiName("INR 3258.00 is paid from HSBC account XXXXXX4821 to SNAPMINT FINANCIAL SERVICES PRIVATE LIMITED on 02-Nov-26 with ref 1"))
        assertEquals(SpendGroup.CARD_PAY, SpendIntel.classify("Snapmint Financial Services Private Limited", ExpenseCategory.OTHER, ""))
        assertEquals("NEHA SURESH KULK", SpendIntel.upiName("Dr INR 1,00,000.00 - AU A/c X9142 08-NOV-2026 UPI/DR/123456789/NEHA SURESH KULK Bal INR 18,007.54"))
    }

    @Test
    fun countsADebitSeenTwiceOnce() {
        val a = spend(null, 50_000.0, today, body = "IMPS Debit Alert").copy(sender = "alerts@bank", fingerprint = "a")
        val b = spend(null, 50_000.0, today, body = "IMPS debited").copy(sender = "VM-BANK", fingerprint = "b", receivedAt = a.receivedAt + 5 * 60_000L)
        assertEquals(1, SpendIntel.transactions(listOf(a, b), zone).size)
    }

    @Test
    fun mergesTruncatedPayeeNames() {
        val txns = SpendIntel.transactions(
            listOf(spend("gupta pan bi", 20.0, today), spend("gupta pan bidi shop", 30.0, today.minusDays(1))),
            zone,
        )
        assertEquals(setOf("Gupta Pan Bidi Shop"), txns.map { it.payee }.toSet())
    }

    @Test
    fun findsSmallFrequentHabits() {
        val msgs = (0 until 20).map { spend("yadav tea stall", 15.0, today.minusDays(it * 2L)) } +
            spend("big tv shop", 40_000.0, today.minusDays(3))
        val report = SpendIntel.report(msgs, today, zone)
        val habit = report.habits.single()
        assertEquals("Yadav Tea Stall", habit.payee)
        assertEquals(SpendGroup.FOOD, habit.group)
        assertTrue(habit.perWeek > 3)
        assertTrue(report.nudges.any { it.key == "habit" })
    }

    @Test
    fun transfersStayOutOfSpending() {
        val msgs = listOf(
            spend("rahul nishad", 5_000.0, today),
            spend(null, 50_000.0, today, body = "IMPS Debit Alert"),
            spend("mukand super", 800.0, today),
        )
        val report = SpendIntel.report(msgs, today, zone)
        assertEquals(800.0, report.thisMonth, 0.01)
        assertEquals(55_000.0, report.thisMonthTransfers, 0.01)
    }

    @Test
    fun comparesPaceWithSameDayLastMonth() {
        val msgs = listOf(
            spend("mukand super", 1_000.0, LocalDate.of(2026, 11, 5)),
            spend("mukand super", 9_000.0, LocalDate.of(2026, 11, 25)),
            spend("mukand super", 2_000.0, LocalDate.of(2026, 12, 3)),
        )
        val report = SpendIntel.report(msgs, today, zone)
        assertEquals(1_000.0, report.lastMonthSameDay, 0.01)
        assertEquals(10_000.0, report.lastMonth, 0.01)
        assertTrue(report.nudges.any { it.key == "pace" && it.tone == Tone.HEADS_UP })
    }
}
