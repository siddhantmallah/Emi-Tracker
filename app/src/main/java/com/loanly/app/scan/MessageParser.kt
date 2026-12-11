package com.loanly.app.scan

import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import com.loanly.app.domain.BounceGuard
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What a bank / lender message says, independent of whether it came by SMS or email. */
data class ParsedMessage(
    val kind: MessageKind,
    val amount: Double? = null,
    val lender: String? = null,
    val accountTail: String? = null,
    val dueDate: LocalDate? = null,
    /** Loan outstanding quoted in the message (card "total due" goes in [amount]). */
    val balance: Double? = null,
    val rate: Double? = null,
    val merchant: String? = null,
    val category: ExpenseCategory? = null,
    val autoDebit: Boolean = false,
)

/**
 * Rule-based reader for Indian bank, NBFC and card messages.
 *
 * It errs on the side of catching loan messages: anything mentioning an EMI, loan or instalment
 * is classified, and only OTPs, promotions and offers are skipped. Everything runs on the device.
 */
object MessageParser {
    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private val AMOUNT = rx("""(?:rs\.?|inr|₹|rupees)\s*:?\s*(\d[\d,]*(?:\.\d{1,2})?)""")
    private val PERCENT = rx("""(\d{1,2}(?:\.\d{1,3})?)\s*%""")
    private val WHITESPACE = Regex("""\s+""")

    private val OTP = rx("""\botp\b|one[- ]time password|verification code|\bpasscode\b""")
    private val OFFER = rx(
        """pre-?approved|apply now|eligible for (?:an? )?(?:instant )?(?:personal |home |gold |business )?loan|""" +
            """get (?:an? )?instant (?:loan|cash)|loan offer|avail (?:an? |your )?(?:instant )?loan|limited[- ]period offer|""" +
            """you have been selected|loans? (?:of )?up ?to|top-?up (?:loan )?(?:offer|available)|click .{0,40}apply|""" +
            """lowest (?:interest )?rates?|disbursal in \d|instant approval|approved for|you(?:'re| are) approved|""" +
            """loan application|complete (?:your )?kyc|\bunlocked\b|qualif(?:y|ies) (?:you )?for""",
    )
    private val LOAN = rx("""\b(?:emi|emis|loan|instal?ments?|repayment|equated)\b""")
    private val CARD = rx("""credit ?card|\bcard (?:ending|no\.?|number|xx|\*|x?\d{4}\b)""")

    private val MISSED_STRONG = rx(
        """bounced|dishono(?:u)?red|returned unpaid|has been returned|\bunpaid\b|\bmissed\b|past due|\bdpd\b|""" +
            """could not be (?:debited|processed|collected|presented|honou?red)|not been (?:paid|received|honou?red|debited|cleared)|""" +
            """unsuccessful|\bfailed\b|\bdeclined\b""",
    )
    private val MISSED_WEAK = rx("""insufficient (?:funds|balance)|\bbounce\b|\bpenal\b|late (?:payment )?(?:fee|charge)""")
    private val OVERDUE = rx("""\boverdue\b""")
    /** Penalties and charges levied on a loan, as opposed to the EMI itself bouncing. */
    private val CHARGE = rx(
        """\b(?:penal|penalty|bounce|overdue|late(?: payment)?|cheque return|dishono(?:u)?r)\s+(?:and penal\s+)?(?:charges?|fees?)\b(?! @)|""" +
            """\bcharges? (?:of|are|is|has|have)\b|\bcharges? applied\b|\bpenal interest of\b""",
    )
    /** "…to avoid penal charges" is a warning, not a charge that was levied. */
    private val AVOID_CLAUSE = rx("""(?:to )?avoid (?:any |further |the )?(?:[\w-]+ ){0,4}?(?:charges?|fees?|penalt\w*)(?: of [^.]{0,30})?""")
    /** "Ignore if paid" and similar sign-offs would otherwise read as a payment. */
    private val SIGN_OFF = rx("""ignore if (?:already )?paid\.?|please ignore if (?:already )?paid\.?|if (?:already )?paid,? (?:please )?ignore\.?""")
    private val AVOID = rx("""avoid|ensure|keep (?:sufficient|adequate|enough)|maintain""")

    private val CLOSED = rx(
        """\bnoc\b|no objection certificate|fully (?:re)?paid|loan closure (?:is )?(?:complete|processed|done)|""" +
            """(?:has been|is now|successfully|was) (?:fully )?(?:closed|foreclosed|pre-?closed|repaid)""",
    )
    private val DISBURSED = rx("""disburs(?:ed|al)|\bsanctioned\b""")
    private val RATE = rx("""rate of interest|\broi\b|interest rate""")
    private val RATE_CHANGE = rx("""revis|chang|increas|decreas|reduc|reset|w\.?e\.?f|effective""")
    private val CARD_DUE = rx("""total (?:amount |amt\.? )?due|min(?:imum)?\.? (?:amount |amt\.? )?due|statement|payment due|\bbill\b|overdue""")
    private val TOTAL_DUE = rx("""total (?:amount |amt\.? )?due|\btotal of\b|amount due|amt due""")

    private val PAST_STRONG = rx(
        """(?:has been|have been|was|is|successfully) (?:auto-?)?(?:debited|deducted|paid|received|collected|processed|realised|realized)|""" +
            """(?<!will be )(?<!to be )(?<!auto-)(?<!auto)debited (?:from|to|on|by|for|via|towards|with)|received (?:towards|against|for)|""" +
            """(?:have|has) received (?:your|the|an?)|received your (?:emi|payment|instal)|""" +
            """credited to (?:your )?loan|paid (?:towards|for|successfully)|payment (?:of .{0,30})?(?:received|successful)|thank you for (?:the |your )?payment""",
    )
    private val FUTURE = rx(
        """will be (?:debited|presented|deducted|collected|processed|auto-?debited)|is due|due on|due date|falls due|""" +
            """scheduled (?:for|on)|reminder|upcoming|keep (?:sufficient|adequate|enough) (?:balance|funds)|""" +
            """(?:maintain|ensure) (?:sufficient|adequate)""",
    )
    private val DUE = rx("""\bdue\b(?! to)|payable""")
    private val BILL = rx("""\bbill\b|statement""")
    private val DEBITED = rx(
        """debited|deducted|\bspent\b|\bpaid\b|payment (?:of .{0,30})?(?:made|successful|done)|withdrawn|\bsent\b|purchase|""" +
            """txn of|transaction of|charged|\bdr\b|auto-?debit(?:ed)?""",
    )
    private val CREDITED = rx("""credited|deposited|refund|cashback|reversed""")
    private val BALANCE_WORD = rx(
        """outstanding|\bo/s\b|\bpos\b|principal (?:due|balance)|foreclosure (?:amount|amt)|balance (?:amount|outstanding|due)""",
    )
    /** An autopay being set up, cancelled or paused, or the notice before it charges. */
    private val MANDATE_SET = rx(
        """(?:mandate|auto-?pay|e-?nach|standing instruction|\bsi\b|recurring payment|subscription)\b.{0,80}?""" +
            """\b(?:created|registered|set ?up|activated|approved|successful(?:ly)?|revoked|cancell?ed|paused|deactivated)\b|""" +
            """\b(?:created|registered|set ?up|activated|revoked|cancell?ed|paused)\b.{0,40}?\b(?:mandate|auto-?pay|standing instruction)""",
    )
    private val MANDATE_WORD = rx("""mandate|auto-?pay|e-?nach|standing instruction|\bsi\b|subscription|recurring""")
    private val MANDATE_PAYEE = rx(
        """\b(?:for|towards|in favou?r of|merchant|payee|to|against|by|on)[:\s]+""" +
            """(?!rs\b|rs\.?\s*\d|inr\b|the\b|your\b|a/c\b|upto\b|up to\b|max|an?\b|request\b)([a-z][a-z0-9 .&'+-]{1,30}?)""" +
            """(?=\s+(?:via|on|from|with|of|for|is|has|was|valid|max|upto|up to|ref|umn|using|starting|will|amount|frequency|to|by|""" +
            """registered|successfully|number|no)\b|[,;:(]|\.\s|\.?$)""",
    )
    /** An autopay that just charged: "mandate ... successfully executed", "processed payment ... as per standing instruction". */
    private val MANDATE_CHARGED = rx("""\b(?:successfully executed|has been executed|(?:successfully )?processed (?:the )?payment)\b""")
    /** "AutoPay for 149.00 towards Google Play": a mandate amount without Rs or INR. */
    private val MANDATE_AMOUNT = rx("""\b(?:for|of|amount)\s+(\d[\d,]*\.\d{1,2})\b""")
    private val AUTO_DEBIT = rx("""auto-?debit|auto-?pay|mandate|\bnach\b|\becs\b|standing instruction|\bsi\b|recurring""")
    private val CARD_PAYMENT = rx(
        """(?:payment|amount) (?:of .{0,25})?(?:received|credited) (?:towards|to|on|for) (?:your )?(?:\w+ )?(?:credit )?card""",
    )
    /** The issuer confirming a card bill payment: "payment of Rs X received towards your card", "thank you for your payment". */
    private val CARD_PAID = rx(
        """(?:payment|amount|remittance) (?:of .{0,30})?(?:has been |is |was )?(?:received|credited|realised|realized|successful)""" +
            """|thank you for (?:the |your )?payment|we have received (?:your |the )?payment|received (?:your |a )?payment""",
    )
    /** A bank fee taken without the word "debited": "annual fee of Rs 500 levied", "charges recovered". */
    private val FEE_TAKEN = rx(
        """(?:charges?|fees?|penalty)\b.{0,40}?\b(?:levied|imposed|recovered)\b|\b(?:levied|imposed|recovered)\b.{0,40}?\b(?:charges?|fees?|penalty)\b""",
    )
    /** A fee that was debited: "late payment fee of Rs 1,180.00 debited". Money out, not a missed payment. */
    private val FEE_DEBITED = rx("""(?:fees?|charges?|penalty)\b.{0,40}?\b(?:debited|charged|deducted)\b""")
    private val SELF_TRANSFER = rx("""\bto self\b|own account|self transfer""")
    private val BALANCE_PREFIX = rx("""(?:bal|balance|limit|avl|available|o/s|outstanding)[^\d]{0,14}$""")
    /**
     * Last digits of the *loan* account ("Loan A/c XX5678", "loan no ending with 48213"). Savings
     * and card numbers are ignored: they would make every loan paid from that account look alike.
     */
    private val LOAN_TAIL = rx(
        """\bloan\s*(?:a/?c|acct|account|no\.?|number)?(?:\s*(?:no\.?|number))?(?:\s*ending(?: with)?)?\s*[:\-]?\s*""" +
            """(?!(?:rs|inr)\b)(?:[a-z]{0,5}[x*•.]*\s*)?(\d{3,})""",
    )

    fun parse(sender: String, body: String, received: LocalDate): ParsedMessage? {
        val text = body.replace(SIGN_OFF, " ").replace(WHITESPACE, " ").trim()
        if (text.isEmpty() || OTP.containsMatchIn(text)) return null

        val promotional = sender.trim().uppercase().endsWith("-P")
        val loanish = LOAN.containsMatchIn(text)
        val lender = Lenders.fromSender(sender) ?: Lenders.fromText(text)
        val amount = mainAmount(text)
        val tail = LOAN_TAIL.find(text)?.groupValues?.get(1)?.takeLast(4)
        val balance = if (loanish) amountAfter(text, BALANCE_WORD) else null
        val autoDebit = AUTO_DEBIT.containsMatchIn(text)

        fun loan(kind: MessageKind, amt: Double? = amount, due: LocalDate? = null, rate: Double? = null) =
            ParsedMessage(kind, amt, lender, tail, due, balance, rate, autoDebit = autoDebit)

        if (promotional || OFFER.containsMatchIn(text)) {
            return if (loanish) ParsedMessage(MessageKind.LOAN_OFFER, amount, lender) else null
        }
        val bounced = MISSED_STRONG.containsMatchIn(text)
        // "Keep funds to avoid penal charges on overdue amount" is a reminder, not a missed EMI.
        val reminder = FUTURE.containsMatchIn(text) || DUE.containsMatchIn(text) && AVOID.containsMatchIn(text)
        val overdue = OVERDUE.containsMatchIn(text) && !reminder
        val missed = bounced || overdue || (MISSED_WEAK.containsMatchIn(text) && !AVOID.containsMatchIn(text))
        val card = CARD.containsMatchIn(text)

        return when {
            loanish && bounced -> loan(MessageKind.EMI_MISSED)
            loanish && CHARGE.containsMatchIn(text.replace(AVOID_CLAUSE, " ")) -> loan(MessageKind.LOAN_CHARGE)
            loanish && missed -> loan(MessageKind.EMI_MISSED)
            loanish && CLOSED.containsMatchIn(text) -> loan(MessageKind.LOAN_CLOSED)
            loanish && RATE.containsMatchIn(text) && RATE_CHANGE.containsMatchIn(text) && PERCENT.containsMatchIn(text) ->
                loan(MessageKind.RATE_CHANGE, rate = PERCENT.findAll(text).last().groupValues[1].toDouble())
            loanish && DISBURSED.containsMatchIn(text) -> loan(MessageKind.LOAN_DISBURSED)
            card && !loanish && !missed && cardPaid(text) && CardSms.minDue(text) == null ->
                ParsedMessage(MessageKind.CARD_PAYMENT, amount, lender)
            card && !loanish && CARD_DUE.containsMatchIn(text) && (DUE.containsMatchIn(text) || missed) ->
                ParsedMessage(
                    MessageKind.CARD_BILL, amountAfter(text, TOTAL_DUE) ?: amount, lender, tail,
                    dueDate = upcomingDate(text, received),
                )
            loanish && PAST_STRONG.containsMatchIn(text) -> loan(MessageKind.EMI_PAID)
            loanish && FUTURE.containsMatchIn(text) -> loan(MessageKind.EMI_DUE, due = upcomingDate(text, received))
            loanish && DEBITED.containsMatchIn(text) -> loan(MessageKind.EMI_PAID)
            loanish && DUE.containsMatchIn(text) -> loan(MessageKind.EMI_DUE, due = upcomingDate(text, received))
            loanish && balance != null -> loan(MessageKind.LOAN_BALANCE, amt = balance)
            // Credit lines and BNPL (Freo, Simpl, …) send "your bill of Rs X is due".
            !loanish && lender != null && BILL.containsMatchIn(text) && DUE.containsMatchIn(text) ->
                ParsedMessage(MessageKind.CARD_BILL, amountAfter(text, TOTAL_DUE) ?: amount, lender, tail, dueDate = upcomingDate(text, received))
            // An autopay that just took money: a spend, paid to the mandate's payee.
            !loanish && !missed && amount != null && MANDATE_WORD.containsMatchIn(text) && MANDATE_CHARGED.containsMatchIn(text) -> {
                val payee = mandatePayee(text)
                ParsedMessage(MessageKind.SPEND, amount, lender, tail, merchant = payee, category = Merchants.categorize(payee, text), autoDebit = true)
            }
            // Autopay set up or cancelled, or "Rs 649 will be debited on 12 Dec for your Netflix mandate".
            !loanish && !missed && (MANDATE_SET.containsMatchIn(text) && !isDebit(text) || MANDATE_WORD.containsMatchIn(text) && FUTURE.containsMatchIn(text)) ->
                ParsedMessage(
                    MessageKind.MANDATE, amount ?: MANDATE_AMOUNT.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull(),
                    lender, tail, dueDate = upcomingDate(text, received),
                    merchant = mandatePayee(text), autoDebit = true,
                )
            !loanish && amount != null && !isDebit(text) && FEE_TAKEN.containsMatchIn(text) && !FUTURE.containsMatchIn(text) && !AVOID.containsMatchIn(text) ->
                ParsedMessage(MessageKind.SPEND, amount, lender, tail, merchant = null, category = ExpenseCategory.OTHER)
            amount != null && isDebit(text) && (!missed || !loanish && !bounced && FEE_DEBITED.containsMatchIn(text)) &&
                !CARD_PAYMENT.containsMatchIn(text) && !SELF_TRANSFER.containsMatchIn(text) -> {
                val merchant = Merchants.extract(text)
                ParsedMessage(
                    MessageKind.SPEND, amount, lender, tail,
                    merchant = merchant,
                    category = Merchants.categorize(merchant, text),
                    autoDebit = autoDebit,
                )
            }
            // Salary in, a transfer between own accounts: no spend, but the balance keeps the bounce guard current.
            !loanish && !card -> BounceGuard.readBalance(sender, text)?.let { b ->
                // The amount is what came in ("Rs 90,000 credited"), not the balance after it.
                ParsedMessage(MessageKind.BALANCE, creditedAmount(text) ?: b.balance, lender, balance = b.balance)
            }
            else -> null
        }
    }

    /** Who an autopay pays: "mandate created for Netflix via HDFC", else the usual payee patterns. */
    fun mandatePayee(text: String): String? {
        val named = SUBSCRIPTION_NAME.find(text)?.let { Merchants.extract("to " + it.groupValues[1] + ".") }
        val payee = named?.takeUnless(::isGenericPayee)
            ?: MANDATE_PAYEE.findAll(text)
                .mapNotNull { m -> Merchants.extract("to " + m.groupValues[1] + ".") }
                .firstOrNull { !isGenericPayee(it) }
            ?: Merchants.extract(text)?.takeUnless(::isGenericPayee)
        return payee?.removePrefix("Merchant ")
    }

    /** Words banks put where a payee goes: "Standing Instruction", "Renewal", "UPI Mandate". */
    fun isGenericPayee(name: String): Boolean {
        val n = name.lowercase().trim()
        return n in MANDATE_NOT_PAYEE || n.startsWith("standing instruction") || n.startsWith("upi mandate")
    }
    private val MANDATE_NOT_PAYEE = setOf(
        "upi", "upi mandate", "mandate", "autopay", "auto pay", "e-mandate", "registration", "card", "credit card",
        "standing instruction", "standing instructions", "merchant", "renewal", "auto renewal", "auto-renewal",
        "subscription", "request", "your request", "payment",
    )
    /** "Your annual Perplexity subscription is due for renewal". */
    private val SUBSCRIPTION_NAME = rx("""\byour (?:annual |monthly |yearly |quarterly )?([a-z][a-z0-9 .&'+-]{1,25}?) (?:subscription|membership)\b""")

    /** The amount credited, when the message is about money coming in; never the balance. */
    fun creditedAmount(text: String): Double? {
        if (CREDITED.find(text) == null) return null
        return mainAmount(text)
    }

    /** A payment confirmation, not "payment received after the due date attracts a fee". */
    private fun cardPaid(text: String): Boolean {
        val m = CARD_PAID.find(text) ?: return false
        val before = text.substring(maxOf(0, m.range.first - 30), m.range.first)
        val after = text.substring(m.range.last + 1).take(25)
        return !CONDITIONAL.containsMatchIn(before) && !rx("""^\s*(?:after|before|by)\b""").containsMatchIn(after)
    }
    private val CONDITIONAL = rx("""\b(?:if|ignore|in case|unless|ensure|kindly make)\b[^.]{0,30}$""")

    /** A debit, unless the message is really about money coming in (the credit is mentioned first). */
    private fun isDebit(text: String): Boolean {
        val debit = DEBITED.find(text)?.range?.first ?: return false
        val credit = CREDITED.find(text)?.range?.first ?: return true
        return debit < credit
    }

    /** First amount that is not an available balance or limit. */
    private fun mainAmount(text: String): Double? = AMOUNT.findAll(text)
        .firstOrNull { m -> !BALANCE_PREFIX.containsMatchIn(text.substring(maxOf(0, m.range.first - 24), m.range.first)) }
        ?.let { toAmount(it.groupValues[1]) }

    private fun amountAfter(text: String, keyword: Regex): Double? {
        val k = keyword.find(text) ?: return null
        val m = AMOUNT.find(text, k.range.first) ?: return null
        return if (m.range.first - k.range.last <= 60) toAmount(m.groupValues[1]) else null
    }

    private fun toAmount(raw: String): Double? = raw.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 }

    // --- Dates -------------------------------------------------------------------------------

    private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val DATE_NUMERIC = rx("""\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})\b""")
    private val DATE_ISO = rx("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
    private val DATE_DAY_MONTH = rx("""\b(\d{1,2})(?:st|nd|rd|th)?[-/ ]?($MONTHS)[a-z]*\.?(?:[-/ ,']+(\d{4}|\d{2}))?\b""")
    private val DATE_MONTH_DAY = rx("""\b($MONTHS)[a-z]*\.? (\d{1,2})(?:st|nd|rd|th)?,? (\d{4})\b""")

    internal fun dates(text: String, received: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        DATE_ISO.findAll(text).forEach { m ->
            date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let(out::add)
        }
        DATE_NUMERIC.findAll(text).forEach { m ->
            date(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let(out::add)
        }
        DATE_DAY_MONTH.findAll(text).forEach { m ->
            val month = monthOf(m.groupValues[2])
            val day = m.groupValues[1].toInt()
            val y = m.groupValues[3]
            (if (y.isNotEmpty()) date(year(y), month, day) else nearestYear(month, day, received))?.let(out::add)
        }
        DATE_MONTH_DAY.findAll(text).forEach { m ->
            date(m.groupValues[3].toInt(), monthOf(m.groupValues[1]), m.groupValues[2].toInt())?.let(out::add)
        }
        return out
    }

    /** The earliest date in the message that is not well in the past: a due date. */
    private fun upcomingDate(text: String, received: LocalDate): LocalDate? =
        dates(text, received).filter { !it.isBefore(received.minusDays(3)) }.minOrNull()

    private fun monthOf(name: String) = MONTHS.split('|').indexOf(name.take(3).lowercase()) + 1
    private fun year(raw: String) = if (raw.length == 2) 2000 + raw.toInt() else raw.toInt()

    private fun date(y: Int, m: Int, d: Int): LocalDate? =
        if (y in 2000..2100) runCatching { LocalDate.of(y, m, d) }.getOrNull() else null

    private fun nearestYear(month: Int, day: Int, received: LocalDate): LocalDate? =
        listOf(received.year - 1, received.year, received.year + 1)
            .mapNotNull { date(it, month, day) }
            .minByOrNull { abs(ChronoUnit.DAYS.between(received, it)) }
}
