package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Income
import com.loanly.app.data.Loan
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.Lenders
import com.loanly.app.scan.MessageParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A savings account, with the last balance a bank message showed for it. */
data class BankAccount(val bank: String, val tail: String, val balance: Double, val seenAt: LocalDateTime) {
    val label: String get() = "$bank ··$tail"

    /** Stable id for remembering a loan's account: "HSBC|4821". */
    val key: String get() = "$bank|$tail"

    fun daysOld(today: LocalDate): Long = ChronoUnit.DAYS.between(seenAt.toLocalDate(), today).coerceAtLeast(0)
}

/** Worst first. */
enum class GuardLevel { SHORT, TIGHT, UNKNOWN, COVERED }

/** An auto-debit coming up. [loanId] is null for loans only known from the lender's messages. */
data class GuardDebit(
    val title: String,
    val amount: Double,
    val date: LocalDate,
    val loanId: Long? = null,
    val overdue: Boolean = false,
    /** Projected from last month's debit; the lender hasn't sent this month's reminder yet. */
    val expected: Boolean = false,
)

/** Money expected in before a debit, from the user's income list. */
data class Incoming(val source: String, val amount: Double, val date: LocalDate)

/** The debits about to hit one account, against what's in it. [account] null = account not known. */
data class AccountPlan(
    val account: BankAccount?,
    val debits: List<GuardDebit>,
    val level: GuardLevel,
    /** How much more the account needs for every debit to clear. */
    val shortfall: Double,
    /** The first debit the balance can't cover. */
    val firstMiss: GuardDebit?,
    /** Last day to move money in. */
    val moveBy: LocalDate?,
    /** Pay that should land between the balance we saw and the first miss. */
    val incoming: Incoming?,
) {
    val needed: Double get() = debits.sumOf { it.amount }
    val firstDate: LocalDate get() = debits.first().date
}

/** Bounces and charges with one lender over the last six months. */
data class BounceRecord(
    val name: String,
    val loanId: Long?,
    val bounces: List<LocalDate>,
    val charges: Double,
) {
    val count: Int get() = bounces.size
}

data class BounceGuardReport(
    val today: LocalDate,
    val accounts: List<BankAccount>,
    /** Worst first, then soonest. */
    val plans: List<AccountPlan>,
    /** Most bounces first. */
    val records: List<BounceRecord>,
    /** The account each tracked loan pays from, when known. */
    val payFrom: Map<Long, BankAccount>,
    /** Loans whose account the user picked, rather than the app guessing. */
    val chosen: Set<Long> = emptySet(),
    /** Active loan id → name. */
    val loanNames: Map<Long, String> = emptyMap(),
) {
    val bounceCount: Int get() = records.sumOf { it.count }
    val charges: Double get() = records.sumOf { it.charges }
    val worst: AccountPlan? get() = plans.firstOrNull()
    val hasData: Boolean get() = plans.isNotEmpty() || records.isNotEmpty()

    fun recordFor(loanId: Long): BounceRecord? = records.firstOrNull { it.loanId == loanId }
    fun planFor(loanId: Long): AccountPlan? = plans.firstOrNull { p -> p.debits.any { it.loanId == loanId } }

    /** Short, and the first debit it can't cover is at most [days] away: worth a notification. */
    fun urgent(days: Long = 3): AccountPlan? = plans.firstOrNull {
        it.level == GuardLevel.SHORT && it.firstMiss != null && ChronoUnit.DAYS.between(today, it.firstMiss.date) <= days
    }
}

/**
 * Warns before an EMI bounces. Bank SMS carry the balance left after each debit ("Bal Rs 863.72"),
 * and the EMI debits themselves show which account each loan is collected from; together they say
 * whether the next round of auto-debits will clear.
 */
object BounceGuard {
    /** Look this far ahead for debits. */
    const val WINDOW_DAYS = 35L
    private const val HISTORY_DAYS = 183L

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val ACCOUNT = rx("""(?:a/c\.?|\bac\b|\bacct\.?|\baccount)(?:\s*no\.?)?(?:\s*(?:ending|ending with|ending in|ends with))?[\s:.\-]*([x*•\d][x*•\d\-]*\d{3,})""")
    private val BALANCE = rx("""(?:avl\.?\s*bal(?:ance)?|available\s+bal(?:ance)?|\bclr\s*bal|\bbal(?:ance)?)(?:\s*(?:is|of|:|-|=))*\s*(?:inr|rs\.?|₹)?\s*(-?\d[\d,]*(?:\.\d{1,2})?)""")
    private val NOT_SAVINGS = rx("""limit|outstanding|o/s|loan|wallet|credit card|reward|points""")
    private val AUTO = rx("""\bnach\b|\becs\b|\bach\b|mandate|auto.?debit|auto.?pay|standing instruction|as per your request|\bsi\b""")
    private val BOUNCE = rx("""bounce|dishono|return(?:ed)? unpaid|insufficient|not (?:been )?(?:processed|honou?red)|failed|rejected|overdue (?:emi|instal)|emi .{0,40}overdue""")
    private val LEVY = rx("""applied|levied|will be (?:debited|added|charged|levied)|has been (?:debited|charged|added|levied)|initiating""")
    private val CHARGE_OF = rx("""charges? of (?:rs\.?|inr|₹)\s*(\d[\d,]*(?:\.\d{1,2})?)""")

    fun report(
        summary: FinanceSummary,
        messages: List<DetectedMessage>,
        today: LocalDate,
        chosen: Map<Long, String> = emptyMap(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): BounceGuardReport {
        val accounts = accounts(messages, zone)
        val horizon = today.plusDays(WINDOW_DAYS)
        val loans = summary.activeLoans.map { it.loan }

        val payFrom = mutableMapOf<Long, BankAccount>()
        val picked = mutableSetOf<Long>()
        val debits = mutableListOf<Pair<GuardDebit, BankAccount?>>()
        for (st in summary.activeLoans) {
            val loan = st.loan
            val mine = chosen[loan.id]?.let { k -> accounts.firstOrNull { it.key == k } }
            val acct = mine ?: payingAccount(loan, messages, accounts, today, zone)
            if (mine != null) picked += loan.id
            acct?.let { payFrom[loan.id] = it }
            if (st.overdue.isNotEmpty()) {
                debits += GuardDebit(loan.name, loan.emi * st.overdue.size, today, loan.id, overdue = true) to acct
            }
            val next = st.dueCount + 1
            if (next <= loan.tenureMonths && next !in st.ticks) {
                val d = st.dueDate(next)
                if (!d.isAfter(horizon)) debits += GuardDebit(loan.name, loan.emi, d, loan.id) to acct
            }
        }

        // Loans the app doesn't track yet, from the lender's "EMI of Rs X will be debited on …".
        // When this month's reminder hasn't come yet, last month's date and amount stand in for it.
        messages
            .filter { m -> m.loanId == null && (m.kind == MessageKind.EMI_DUE || m.kind == MessageKind.EMI_PAID) }
            .mapNotNull(::asReminder)
            .filter { m -> (m.amount ?: 0.0) > 0 && m.dueDate != null }
            .filter { m -> m.lender == null || loans.none { Lenders.matches(m.lender, "${it.lender} ${it.name}") } }
            .groupBy { it.lender ?: it.sender }
            .forEach { (lender, list) ->
                val latest = list.maxBy { it.dueDate!! }
                val acct = list.firstNotNullOfOrNull { m -> accountIn(m.sender, m.body) }
                    ?.let { (bank, tail) -> find(accounts, bank, tail) ?: find(accounts, null, tail) }
                val due = latest.dueDate!!
                val (date, expected) = when {
                    !due.isBefore(today) -> due to false
                    ChronoUnit.DAYS.between(due, today) <= 31 -> due.plusMonths(1) to true
                    else -> return@forEach
                }
                if (!date.isAfter(horizon)) debits += GuardDebit("$lender EMI", latest.amount!!, date, expected = expected) to acct
            }

        val plans = debits.groupBy { it.second?.key }
            .map { (_, list) -> plan(list.first().second, list.map { it.first }.sortedBy { it.date }, summary.incomes, today) }
            .sortedWith(compareBy<AccountPlan>({ it.level.ordinal }, { it.firstDate }))

        return BounceGuardReport(
            today, accounts, plans, records(messages, loans, today, zone), payFrom, picked,
            loans.associate { it.id to it.name },
        )
    }

    /**
     * The message as a due reminder, read again with today's parser: older versions took
     * "will be auto-debited" for a payment already made.
     */
    private fun asReminder(m: DetectedMessage): DetectedMessage? {
        if (m.kind == MessageKind.EMI_DUE && m.dueDate != null) return m
        val day = Instant.ofEpochMilli(m.receivedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val p = MessageParser.parse(m.sender, m.body, day) ?: return null
        if (p.kind != MessageKind.EMI_DUE || p.dueDate == null) return null
        return m.copy(kind = p.kind, dueDate = p.dueDate, amount = p.amount ?: m.amount, lender = p.lender ?: m.lender)
    }

    private fun plan(acct: BankAccount?, debits: List<GuardDebit>, incomes: List<Income>, today: LocalDate): AccountPlan {
        if (acct == null) return AccountPlan(null, debits, GuardLevel.UNKNOWN, 0.0, null, null, null)
        var running = 0.0
        var miss: GuardDebit? = null
        for (d in debits) {
            running += d.amount
            if (miss == null && running > acct.balance + 0.5) miss = d
        }
        val shortfall = (running - acct.balance).coerceAtLeast(0.0)
        val spare = acct.balance - running
        val level = when {
            shortfall > 0 -> GuardLevel.SHORT
            spare < maxOf(1_000.0, running * 0.1) -> GuardLevel.TIGHT
            else -> GuardLevel.COVERED
        }
        val moveBy = miss?.let { if (it.date.isAfter(today)) it.date.minusDays(1) else today }
        val incoming = miss?.let { m ->
            incomes.filter { it.amount > 0 }
                .map { Incoming(it.source, it.amount, nextCredit(it.creditDay, acct.seenAt.toLocalDate())) }
                .filter { !it.date.isAfter(m.date) }
                .minByOrNull { it.date }
        }
        return AccountPlan(acct, debits, level, shortfall, miss, moveBy, incoming)
    }

    /** The first [day] of a month strictly after [after]. */
    private fun nextCredit(day: Int, after: LocalDate): LocalDate {
        var m = after.withDayOfMonth(1)
        repeat(3) {
            val d = m.withDayOfMonth(day.coerceIn(1, m.lengthOfMonth()))
            if (d.isAfter(after)) return d
            m = m.plusMonths(1)
        }
        return after.plusMonths(1)
    }

    // --- Accounts and balances ---------------------------------------------------------------

    /** Every savings account seen in bank messages, with its latest balance; freshest first. */
    fun accounts(messages: List<DetectedMessage>, zone: ZoneId = ZoneId.systemDefault()): List<BankAccount> {
        val out = mutableListOf<BankAccount>()
        for (m in messages.sortedBy { it.receivedAt }) {
            val read = readBalance(m.sender, m.body) ?: continue
            val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(m.receivedAt), zone)
            val i = out.indexOfFirst { same(it.bank, it.tail, read.bank, read.tail) }
            if (i < 0) {
                out += BankAccount(read.bank, read.tail, read.balance, at)
            } else {
                val longer = if (read.tail.length > out[i].tail.length) read.tail else out[i].tail
                out[i] = BankAccount(out[i].bank, longer, read.balance, at)
            }
        }
        // HSBC writes 117-302***-821 next to the balance but XXXXXX4821 elsewhere: show the fuller one.
        for (m in messages) {
            val (bank, tail) = accountIn(m.sender, m.body) ?: continue
            val i = out.indexOfFirst { it.tail.length < tail.length && same(it.bank, it.tail, bank, tail) && bank != null }
            if (i >= 0) out[i] = out[i].copy(tail = tail)
        }
        return out.sortedByDescending { it.seenAt }
    }

    data class BalanceRead(val bank: String, val tail: String, val balance: Double)

    /** "Debited Rs 500 from a/c X7730 … Bal Rs 863.72 -Federal Bank" → Federal Bank, 7730, 863.72. */
    fun readBalance(sender: String, body: String): BalanceRead? {
        val b = BALANCE.findAll(body).firstOrNull { m ->
            !NOT_SAVINGS.containsMatchIn(body.substring(maxOf(0, m.range.first - 16), m.range.first + 12))
        } ?: return null
        val (bank, tail) = accountIn(sender, body) ?: return null
        val amount = b.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        return BalanceRead(bank ?: return null, tail, amount)
    }

    /** The bank (from the sender, else the text) and the last digits of a savings account named in [body]. */
    fun accountIn(sender: String, body: String): Pair<String?, String>? {
        val m = ACCOUNT.findAll(body).firstOrNull { m ->
            !body.substring(maxOf(0, m.range.first - 8), m.range.first).contains("loan", ignoreCase = true)
        } ?: return null
        val tail = m.groupValues[1].takeLastWhile { it.isDigit() }.takeLast(4)
        if (tail.length < 3) return null
        val bank = Lenders.fromSender(sender) ?: Lenders.fromText(body)
        return bank to tail
    }

    /** "821" (HSBC writes 117-302***-821) and "4821" are the same account. */
    fun same(bankA: String?, tailA: String, bankB: String?, tailB: String): Boolean {
        if (bankA != null && bankB != null && bankA != bankB) return false
        val (short, long) = if (tailA.length <= tailB.length) tailA to tailB else tailB to tailA
        return short.length >= 3 && long.endsWith(short)
    }

    private fun find(accounts: List<BankAccount>, bank: String?, tail: String): BankAccount? =
        accounts.firstOrNull { same(it.bank, it.tail, bank, tail) }

    // --- Which account pays a loan -------------------------------------------------------------

    /**
     * Scores every account a debit of this EMI came from. Auto-debits ("NACH", "as per your
     * request") and the lender's own "debited from your account ending 4821" count most; a UPI
     * payment to the lender counts a little, since that's the user paying by hand.
     */
    fun payingAccount(
        loan: Loan,
        messages: List<DetectedMessage>,
        accounts: List<BankAccount>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): BankAccount? {
        val since = today.minusDays(HISTORY_DAYS)
        val scores = mutableMapOf<String, Double>()
        for (m in messages) {
            if (m.kind !in setOf(MessageKind.EMI_PAID, MessageKind.SPEND, MessageKind.EMI_DUE, MessageKind.EMI_MISSED)) continue
            val day = Instant.ofEpochMilli(m.receivedAt).atZone(zone).toLocalDate()
            if (day.isBefore(since)) continue
            val (bank, tail) = accountIn(m.sender, m.body) ?: continue
            val acct = find(accounts, bank, tail) ?: find(accounts, null, tail) ?: continue
            val names = Lenders.fromText(m.body)?.let { Lenders.matches(it, "${loan.lender} ${loan.name}") } == true ||
                (loan.lender.length >= 3 && m.body.contains(loan.lender, ignoreCase = true))
            val fromLender = m.lender != null && Lenders.matches(m.lender, "${loan.lender} ${loan.name}") &&
                m.kind in setOf(MessageKind.EMI_DUE, MessageKind.EMI_MISSED)
            val sameAmount = m.amount != null && abs(m.amount - loan.emi) <= 1.0
            val auto = AUTO.containsMatchIn(m.body)
            val score = when {
                fromLender -> 3.0
                sameAmount && auto && (m.loanId == loan.id || names) -> 3.0
                sameAmount && names -> 1.0
                else -> 0.0
            }
            if (score > 0) scores.merge(acct.key, score, Double::plus)
        }
        scores.maxByOrNull { it.value }?.let { best -> return accounts.first { it.key == best.key } }
        // The account digits the user typed for the loan, when they match a bank account.
        return loan.accountTail.takeIf { it.length >= 3 }?.let { find(accounts, null, it) }
    }

    // --- History ----------------------------------------------------------------------------

    /** Bounces (several messages within ten days count once) and charges levied, per lender. */
    fun records(
        messages: List<DetectedMessage>,
        loans: List<Loan>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<BounceRecord> {
        val since = today.minusDays(HISTORY_DAYS)
        data class Hit(val key: String, val name: String, val loanId: Long?, val day: LocalDate, val bounce: Boolean, val charge: Double)

        val hits = messages.mapNotNull { m ->
            if (m.kind != MessageKind.EMI_MISSED && m.kind != MessageKind.LOAN_CHARGE) return@mapNotNull null
            val day = Instant.ofEpochMilli(m.receivedAt).atZone(zone).toLocalDate()
            if (day.isBefore(since) || day.isAfter(today)) return@mapNotNull null
            val loan = loans.firstOrNull { it.id == m.loanId }
                ?: m.lender?.let { l -> loans.firstOrNull { Lenders.matches(l, "${it.lender} ${it.name}") } }
            val name = loan?.name ?: m.lender ?: return@mapNotNull null
            val key = loan?.let { "#${it.id}" } ?: name
            val bounce = m.kind == MessageKind.EMI_MISSED && BOUNCE.containsMatchIn(m.body)
            val charge = when {
                !LEVY.containsMatchIn(m.body) -> 0.0
                m.kind == MessageKind.LOAN_CHARGE -> m.amount ?: 0.0
                else -> CHARGE_OF.find(m.body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            }
            if (!bounce && charge <= 0) null else Hit(key, name, loan?.id, day, bounce, charge)
        }

        return hits.groupBy { it.key }.map { (_, list) ->
            val events = mutableListOf<LocalDate>()
            list.filter { it.bounce }.map { it.day }.sorted().forEach { d ->
                if (events.isEmpty() || ChronoUnit.DAYS.between(events.last(), d) > 10) events += d
            }
            // Lenders repeat a charge notice; the same amount within a week is one charge.
            val charges = mutableListOf<Pair<LocalDate, Double>>()
            list.filter { it.charge > 0 }.sortedBy { it.day }.forEach { h ->
                if (charges.none { abs(it.second - h.charge) < 1 && ChronoUnit.DAYS.between(it.first, h.day) <= 7 }) charges += h.day to h.charge
            }
            BounceRecord(list.first().name, list.first().loanId, events, charges.sumOf { it.second })
        }
            .filter { it.count > 0 || it.charges > 0 }
            .sortedWith(compareByDescending<BounceRecord> { it.count }.thenByDescending { it.charges })
    }
}
