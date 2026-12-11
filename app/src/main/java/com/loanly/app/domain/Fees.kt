package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.Lenders
import com.loanly.app.scan.receivedOn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** How likely a bank is to hand a fee back when asked. */
enum class Waiver(val label: String) {
    OFTEN("Often reversed if you ask"),
    SOMETIMES("Sometimes reversed if you ask"),
    RARELY("Rarely reversed"),
    NOT_A_FEE("Not a fee"),
}

enum class FeeType(val label: String, val waiver: Waiver, words: String) {
    // Checked in this order: the first match names the fee.
    BOUNCE("Bounce charges", Waiver.OFTEN, """bounce|dishono(?:u)?r|cheque return|(?:ecs|nach|mandate|si) (?:return|reject)|return charges|insufficient (?:funds|balance) charges"""),
    LATE_PAYMENT("Late payment fee", Waiver.OFTEN, """late (?:payment )?(?:fee|charge)|overdue (?:fee|charge)|penal(?:ty)? (?:fee|charge|interest)|penalty"""),
    ANNUAL_FEE("Card annual fee", Waiver.OFTEN, """annual (?:membership )?fee|renewal fee|membership fee|joining fee"""),
    MIN_BALANCE("Minimum balance charge", Waiver.SOMETIMES, """min(?:imum)?\.? (?:avg\.? |average |monthly |quarterly )?bal(?:ance)?|non[- ]?maintenance|\bm?amb\b"""),
    FOREX("Foreign currency markup", Waiver.RARELY, """forex|cross[- ]currency|currency conversion|foreign (?:currency|transaction)|markup"""),
    CASH_ADVANCE("Cash withdrawal fee", Waiver.RARELY, """cash (?:advance|withdrawal) (?:fee|charge)"""),
    CARD_FEE("Debit card fee", Waiver.SOMETIMES, """debit card (?:annual |issuance |maintenance |replacement )?(?:fee|charge)|atm card (?:annual )?fee"""),
    ATM("ATM charges", Waiver.RARELY, """atm (?:withdrawal |transaction |usage )?(?:fee|charge)"""),
    SMS("SMS alert charges", Waiver.RARELY, """sms (?:alert |banking )?(?:fee|charge)"""),
    INSURANCE("Insurance auto-debit", Waiver.NOT_A_FEE, """pmsby|pmjjby|suraksha bima|jeevan jyoti"""),
    OTHER("Other bank charges", Waiver.SOMETIMES, """service charge|processing (?:fee|charge)|convenience fee|surcharge|(?:fee|charges?) (?:of|levied|debited|charged|applied|recovered)|gst on"""),
    ;

    val regex = Regex(words, RegexOption.IGNORE_CASE)
}

/** One fee taken from the user's account or card. */
data class Fee(
    val type: FeeType,
    val amount: Double,
    val on: LocalDate,
    val bank: String?,
    /** Last digits of the card or account, as the message showed them. */
    val tail: String?,
    /** Taken on a card rather than a bank account. */
    val onCard: Boolean,
    val messageId: Long,
)

data class FeeReport(val fees: List<Fee>, val since: LocalDate) {
    val total: Double get() = fees.filter { it.type.waiver != Waiver.NOT_A_FEE }.sumOf { it.amount }
    /** Fees worth asking about: the ones banks often or sometimes hand back. */
    val askable: List<Fee> get() = fees.filter { it.type.waiver == Waiver.OFTEN || it.type.waiver == Waiver.SOMETIMES }
    val byType: List<Pair<FeeType, Double>>
        get() = fees.groupBy { it.type }.map { (t, l) -> t to l.sumOf { it.amount } }.sortedByDescending { it.second }
    val isEmpty: Boolean get() = fees.isEmpty()
}

/** Finds the fees, charges and penalties in the bank messages of the last year. */
object FeeFinder {
    private const val WINDOW_DAYS = 365L
    /** The same fee by SMS and by email, or two alerts for one charge. */
    private const val SAME_FEE_DAYS = 2L

    private val FEE_WORD = Regex("""charge|\bfee|penal|\bgst\b|markup|premium|pmsby|pmjjby""", RegexOption.IGNORE_CASE)
    /** A warning about a fee, not a fee that was taken. */
    private val WARNING = Regex(
        """will be (?:levied|charged|debited|applied)|shall be|may be (?:levied|charged)|would be|to avoid|avoid (?:any |the )?(?:late|penal|charges)|if (?:not|unpaid)|in case of|is due""",
        RegexOption.IGNORE_CASE,
    )
    private val CARD = Regex("""\bcard\b""", RegexOption.IGNORE_CASE)
    private val CHARGE_OF = Regex("""(?:charges?|fee|penalty) (?:of )?(?:rs\.?|inr|₹)\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val TAKEN = Regex("""applied|levied|has been (?:debited|charged|added)|have been (?:debited|charged|added|levied)""", RegexOption.IGNORE_CASE)
    private val REVERSAL = Regex("""revers|refund|waived|credited""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""(?:a/?c|acct|account|card)[^\d]{0,24}?(?:x+|\*+|•+|ending(?: with)?\s*|no\.?\s*)(\d{3,6})\b""", RegexOption.IGNORE_CASE)

    fun report(messages: List<DetectedMessage>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): FeeReport {
        val since = today.minusDays(WINDOW_DAYS)
        val fees = messages.asSequence()
            .filter { it.kind == MessageKind.SPEND || it.kind == MessageKind.LOAN_CHARGE || it.kind == MessageKind.EMI_MISSED }
            .mapNotNull { m -> read(m, zone)?.takeIf { !it.on.isBefore(since) && !it.on.isAfter(today) } }
            .sortedByDescending { it.on }
            .toList()
        val kept = mutableListOf<Fee>()
        fees.forEach { f ->
            val dup = kept.any { k -> k.type == f.type && abs(k.amount - f.amount) < 1 && abs(ChronoUnit.DAYS.between(k.on, f.on)) <= SAME_FEE_DAYS }
            if (!dup) kept += f
        }
        return FeeReport(kept, since)
    }

    /** The fee in one message, or null when the message isn't a fee that was taken. */
    fun read(m: DetectedMessage, zone: ZoneId = ZoneId.systemDefault()): Fee? {
        val text = m.body
        // "EMI of Rs 38,091 bounced; charges of Rs 500 levied": the fee is the charge, not the EMI.
        val amount = if (m.kind == MessageKind.EMI_MISSED) {
            if (!TAKEN.containsMatchIn(text)) return null
            CHARGE_OF.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: return null
        } else m.amount ?: return null
        if (!FEE_WORD.containsMatchIn(text) || WARNING.containsMatchIn(text) || REVERSAL.containsMatchIn(text)) return null
        // Banks take fees; a shop's "membership fee" or "convenience fee" is just a purchase.
        val bank = (m.lender ?: Lenders.fromSender(m.sender))?.let(Lenders::displayName) ?: return null
        val type = FeeType.entries.firstOrNull { it.regex.containsMatchIn(text) && (it != FeeType.ANNUAL_FEE || CARD.containsMatchIn(text)) } ?: return null
        return Fee(
            type = type, amount = amount, on = m.receivedOn(zone),
            bank = bank,
            tail = m.accountTail ?: TAIL.find(text)?.groupValues?.get(1)?.takeLast(4),
            onCard = CARD.containsMatchIn(text),
            messageId = m.id,
        )
    }

    /** A polite request to reverse [f], ready to email or paste into the bank's chat. */
    fun waiverRequest(f: Fee, money: (Double) -> String, date: (LocalDate) -> String): Pair<String, String> {
        val what = if (f.onCard) "card" else "account"
        val where = f.tail?.let { "my $what ending $it" } ?: "my $what"
        val reason = when (f.type) {
            FeeType.LATE_PAYMENT -> "This was a one-off delay; my payments are otherwise always on time."
            FeeType.BOUNCE -> "The payment failed once, and I have since made sure the account has enough balance."
            FeeType.ANNUAL_FEE -> "I use this card regularly. If a spend-based waiver applies, please let me know how much I need to spend."
            FeeType.MIN_BALANCE -> "I will keep the required balance from now on."
            FeeType.CARD_FEE, FeeType.SMS, FeeType.ATM -> "Please check whether my account type is meant to carry this charge."
            FeeType.FOREX, FeeType.CASH_ADVANCE -> "Please confirm the rate applied, and reverse it if my card has a waiver."
            FeeType.INSURANCE -> "I would like to know which policy this premium is for."
            FeeType.OTHER -> "Please let me know what this charge is for."
        }
        val subject = "Request to reverse a ${f.type.label.lowercase()} of ${money(f.amount)}"
        val body = buildString {
            appendLine("Dear ${f.bank ?: "Sir/Madam"} team,")
            appendLine()
            appendLine("A ${f.type.label.lowercase()} of ${money(f.amount)} was charged to $where on ${date(f.on)}.")
            appendLine(reason)
            appendLine()
            appendLine("I have been a customer for a while and request you to reverse this charge as a one-time goodwill gesture.")
            appendLine()
            append("Thank you.")
        }
        return subject to body
    }
}
