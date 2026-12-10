package com.loanly.app.scan

import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MessageParserTest {
    private val on = LocalDate.of(2026, 11, 5)
    private fun parse(sender: String, body: String) = MessageParser.parse(sender, body, on)

    @Test
    fun emiDebitFromBank() {
        val p = parse("VM-HDFCBK-S", "Rs.15,240.00 debited from A/c XX4321 on 05-11-26 towards EMI for Loan A/c 98765. Avl Bal Rs 42,110.55")!!
        assertEquals(MessageKind.EMI_PAID, p.kind)
        assertEquals(15_240.0, p.amount!!, 0.001)
        assertEquals("HDFC", p.lender)
        // The loan account, not the savings account the EMI was debited from.
        assertEquals("8765", p.accountTail)
    }

    @Test
    fun lenderReceiptWithOutstanding() {
        val p = parse(
            "AD-BAJAJF",
            "Dear Customer, we have received your EMI payment of INR 8,450 for loan account 4XX2231. Principal outstanding is Rs 1,92,300.",
        )!!
        assertEquals(MessageKind.EMI_PAID, p.kind)
        assertEquals(8_450.0, p.amount!!, 0.001)
        assertEquals(192_300.0, p.balance!!, 0.001)
        assertEquals("Bajaj Finance", p.lender)
    }

    @Test
    fun dueReminderIsNotAPayment() {
        val p = parse(
            "JD-ICICIT-S",
            "Reminder: EMI of Rs 22,500 for your Home Loan XX7788 is due on 10-Nov-2026. Please keep sufficient balance to avoid bounce charges.",
        )!!
        assertEquals(MessageKind.EMI_DUE, p.kind)
        assertEquals(22_500.0, p.amount!!, 0.001)
        assertEquals(LocalDate.of(2026, 11, 10), p.dueDate)
        assertEquals("ICICI", p.lender)
    }

    @Test
    fun creditKeepsOnlyTheBalance() {
        val p = parse("AX-FEDBNK-S", "Rs 90,000.00 credited to a/c X7730 on 01Jan27 by NEFT from ACME PVT LTD. Bal Rs 93,734.08 -Federal Bank")!!
        assertEquals(MessageKind.BALANCE, p.kind)
        assertEquals(93_734.08, p.balance!!, 0.001)
    }

    @Test
    fun futureAutoDebitIsDue() {
        val p = parse(
            "VM-FIBETM-S",
            "Hi, your Fibe loan EMI of Rs. 12546.0 will be auto-debited from your HSBC Bank account ending with XXXXXXX4821 on 08-12-2026. Keep sufficient balance on the due date to avoid charges.",
        )!!
        assertEquals(MessageKind.EMI_DUE, p.kind)
        assertEquals(LocalDate.of(2026, 12, 8), p.dueDate)
        assertEquals(MessageKind.EMI_PAID, parse("VM-FIBETM-S", "Your Fibe loan EMI of Rs. 12546 has been auto-debited from your account ending 4821.")!!.kind)
    }

    @Test
    fun futureDebitIsDue() {
        val p = parse("AX-AXISBK", "Your loan EMI of Rs 9,999 will be debited from a/c XX1122 on 07/11/2026 through NACH.")!!
        assertEquals(MessageKind.EMI_DUE, p.kind)
        assertEquals(LocalDate.of(2026, 11, 7), p.dueDate)
        assertTrue(p.autoDebit)
    }

    @Test
    fun bounceIsMissed() {
        val p = parse(
            "VK-KOTAKB",
            "Your EMI of Rs 12,000 for loan a/c XX5566 presented on 05-Nov-26 has bounced due to insufficient funds. Bounce charges of Rs 590 apply.",
        )!!
        assertEquals(MessageKind.EMI_MISSED, p.kind)
        assertEquals(12_000.0, p.amount!!, 0.001)
    }

    @Test
    fun overdueIsMissed() {
        val p = parse("BZ-HOMECR", "Your loan EMI of Rs 3,250 is overdue by 4 days. Pay now to avoid penal charges.")!!
        assertEquals(MessageKind.EMI_MISSED, p.kind)
        assertEquals("Home Credit", p.lender)
    }

    @Test
    fun rateChange() {
        val p = parse("VM-SBIINB", "The rate of interest on your Home Loan a/c XX9001 is revised from 8.50% to 8.75% w.e.f. 01-Nov-26.")!!
        assertEquals(MessageKind.RATE_CHANGE, p.kind)
        assertEquals(8.75, p.rate!!, 1e-9)
        assertEquals("SBI", p.lender)
    }

    @Test
    fun disbursalAndClosure() {
        assertEquals(
            MessageKind.LOAN_DISBURSED,
            parse("VM-TATACP", "Congratulations! Your personal loan of Rs 3,00,000 has been disbursed to your a/c XX3344.")!!.kind,
        )
        assertEquals(
            MessageKind.LOAN_CLOSED,
            parse("VM-HDFCBK", "Your Auto Loan a/c XX8899 has been closed. Your NOC will be sent to your registered address.")!!.kind,
        )
    }

    @Test
    fun cardBill() {
        val p = parse(
            "VM-HDFCBK",
            "HDFC Bank Credit Card XX1234 statement: Total Amt Due Rs 18,450.20, Min Amt Due Rs 920. Pay by 22-11-2026.",
        )!!
        assertEquals(MessageKind.CARD_BILL, p.kind)
        assertEquals(18_450.20, p.amount!!, 0.001)
        assertEquals(LocalDate.of(2026, 11, 22), p.dueDate)
    }

    @Test
    fun upiSpendWithMerchantAndCategory() {
        val p = parse("VM-ICICIB", "Rs 649.00 debited from A/c XX4321 on 05-Nov-26 to VPA netflix@icici. UPI Ref 512345678901. Avl Bal Rs 10,500")!!
        assertEquals(MessageKind.SPEND, p.kind)
        assertEquals(649.0, p.amount!!, 0.001)
        assertEquals("Netflix", p.merchant)
        assertEquals(ExpenseCategory.SUBSCRIPTIONS, p.category)
    }

    @Test
    fun auBankUpiDebitNamesThePayee() {
        // AU Bank puts DR/ between UPI and the reference: UPI/DR/<ref>/<payee>/<payee's bank>/...
        val p = parse("AX-AUBANK-S", "Dr INR 199.00 - AU A/c X1234 01-DEC-2026\nUPI/DR/600000000001/Netflix/YESB/12345\nBal INR 10.00\nFraud? Call 18001000000/SMS BLOCK UPI to 9000000000")!!
        assertEquals(MessageKind.SPEND, p.kind)
        assertEquals("Netflix", p.merchant)
        assertEquals(ExpenseCategory.SUBSCRIPTIONS, p.category)
        val shop = parse("AX-AUBANK-S", "Dr INR 80.00 - AU A/c X1234 02-DEC-2026\nUPI/DR/600000000002/Corner Tea Stall/PYTM/12345\nBal INR 10.00")!!
        assertEquals("Corner Tea Stall", shop.merchant)
    }

    @Test
    fun cardSpendAtMerchant() {
        val p = parse("AD-AXISBK", "INR 1,250.00 spent on Axis Bank Card XX9988 at SWIGGY on 04-11-26. Avl Limit: INR 45,000")!!
        assertEquals(MessageKind.SPEND, p.kind)
        assertEquals(1_250.0, p.amount!!, 0.001)
        assertEquals("Swiggy", p.merchant)
        assertEquals(ExpenseCategory.DINING, p.category)
    }

    @Test
    fun skipsOtpsOffersCreditsAndPromos() {
        assertNull(parse("VM-HDFCBK", "123456 is your OTP for a txn of Rs 2,000 at AMAZON. Do not share it with anyone."))
        // A credit is no spend; only its balance is kept, for the bounce guard.
        assertEquals(MessageKind.BALANCE, parse("VM-HDFCBK", "Rs 50,000 credited to your a/c XX4321 by NEFT from ACME PVT LTD. Avl Bal Rs 92,000")!!.kind)
        assertNull(parse("VM-HDFCBK", "Rs 50,000 credited to your a/c XX4321 by NEFT from ACME PVT LTD."))
        assertEquals(
            MessageKind.LOAN_OFFER,
            parse("VM-BAJAJF", "You are pre-approved for a personal loan up to Rs 5,00,000. Apply now!")!!.kind,
        )
        assertNull(parse("AD-ZOMATO-P", "Get 50% off on your next order of Rs 300 or more"))
    }

    @Test
    fun emailNotificationText() {
        // Mail apps show "Subject\npreview" with the sender's display name as the title.
        val emi = parse(
            "Bajaj Finance Ltd",
            "EMI payment received\nDear Customer, your EMI of INR 8,450.00 for Loan Account XXXX2231 has been received on 05-Nov-2026.",
        )!!
        assertEquals(MessageKind.EMI_PAID, emi.kind)
        assertEquals(8_450.0, emi.amount!!, 0.001)
        assertEquals("Bajaj Finance", emi.lender)
        assertEquals("2231", emi.accountTail)

        val spend = parse(
            "HDFC Bank InstaAlerts",
            "Update on your HDFC Bank Credit Card\nDear Customer, Rs.500.00 has been debited from your HDFC Bank Credit Card ending 1234 towards ZOMATO on 01-11-2026.",
        )!!
        assertEquals(MessageKind.SPEND, spend.kind)
        assertEquals("Zomato", spend.merchant)
        assertEquals(ExpenseCategory.DINING, spend.category)
        assertEquals("HDFC", spend.lender)
    }

    @Test
    fun realWorldFormatsThatWereMisread() {
        // A due reminder that mentions "overdue amount" is not a bounce.
        assertEquals(
            MessageKind.EMI_DUE,
            parse("VM-SMICOP-S", "EMI of Rs. 20000 for Loan a/c 12345 is due on 5th Oct 26.Keep your bank a/c funded to avoid penal charges @24% p.a. on overdue amount. -SMFG India Credit")!!.kind,
        )
        // A real bounce from the same lender still is.
        val bounce = parse("VD-SMICOP-S", "Payment of Rs. 20000 against your Loan a/c. 12345 has BOUNCED. Kindly pay overdue instalment now to avoid further penal charges @24% p.a.")!!
        assertEquals(MessageKind.EMI_MISSED, bounce.kind)
        assertEquals("SMFG India Credit", bounce.lender)
        // Penalties are charges, not a missed EMI.
        listOf(
            "Dear Customer, Penal charge of Rs.39 has been applied on overdue amount on your loan account TWFXXXXX107 for the month of SEP26.",
            "Dear Customer, overdue charges of Rs.1750 for IDFC FIRST Bank Two Wheeler Loan xxxx0998 will be debited on 01-Oct-2026.",
            "EMI paid, but Rs.11685.80 charges are overdue on your IDFC FIRST Bank loan a/c. Pay now",
            "Dear Customer, your SMFG India Credit loan no ending with 48213 is overdue for bounce and penal charges of INR 1000.",
        ).forEach { assertEquals(it, MessageKind.LOAN_CHARGE, parse("JX-KOTAKP-S", it)!!.kind) }
        // Approvals and applications are offers; "due to" is not a due date.
        assertEquals(
            MessageKind.LOAN_OFFER,
            parse("TX-FIBETM-S", "Dear User, as per your application, you're approved for Rs.100000.0 for 6 EMIs from Fibe. Complete your KYC")!!.kind,
        )
        assertNull(parse("BP-BAJAJF-S", "Card Update! EMI Network card blocked due to low CIBIL. Share latest CIBIL report for reconsideration"))
        // A credit-line bill reminder with "Ignore if paid" is a bill, not a spend.
        val bill = parse("AD-FREOIN-S", "Your Freo bill of Rs. 4400 is due. Pay now: https://fr2.in/x to avoid daily late fees of Rs. 40 per day. Ignore if paid.")!!
        assertEquals(MessageKind.CARD_BILL, bill.kind)
        assertEquals(4_400.0, bill.amount!!, 0.001)
        // UPI reference glued to the payee name.
        val upi = parse("CP-FEDBNK-S", "Rs 290.00 sent via UPI on 02-06-2026 at 17:50:39 to Google India Di.Ref:651925535308.Not you? Call 1800")!!
        assertEquals("Google Di", upi.merchant)
        assertEquals(ExpenseCategory.SUBSCRIPTIONS, upi.category)
    }

    @Test
    fun accountTailComesOnlyFromTheLoanAccount() {
        assertEquals("5678", parse("VM-HDFCBK", "Your A/c XX1234 is debited Rs 5000 towards EMI of Loan A/c XXXX5678.")!!.accountTail)
        assertNull(parse("VM-HDFCBK", "Loan Rs.5000 received towards your EMI. Thank you.")!!.accountTail)
        assertEquals("8213", parse("VD-SMICOP-S", "Your EMI of INR 38091 for loan no ending with 48213 has been dishonored.")!!.accountTail)
    }

    @Test
    fun emailDisplayNamesMatchLendersByWholeWord() {
        assertNull(Lenders.fromSender("Airtel Xstream Fiber"))
        assertNull(Lenders.fromSender("ACT Fibernet"))
        assertEquals("Fibe", Lenders.fromSender("Fibe Support"))
        assertEquals("HDFC", Lenders.fromSender("JM-HDFCBK-S"))
    }

    @Test
    fun readsSeveralDateFormats() {
        val dates = MessageParser.dates("due 05-11-26, 7 Dec 2026, Jan 3, 2027 and 2026-11-30, or 15th Nov", on)
        assertTrue(LocalDate.of(2026, 11, 5) in dates)
        assertTrue(LocalDate.of(2026, 12, 7) in dates)
        assertTrue(LocalDate.of(2027, 1, 3) in dates)
        assertTrue(LocalDate.of(2026, 11, 30) in dates)
        assertTrue(LocalDate.of(2026, 11, 15) in dates)
    }
}
