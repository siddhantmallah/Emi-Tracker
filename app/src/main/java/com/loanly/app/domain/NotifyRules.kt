package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.data.ReviewState
import com.loanly.app.scan.MessageParser
import com.loanly.app.scan.receivedOn
import com.loanly.app.util.Fmt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The kinds of notification, each its own system channel and its own switch in Settings. */
enum class AlertType(val channel: String, val label: String, val blurb: String, val high: Boolean = false) {
    DUES("payment_reminders", "Payment reminders", "EMIs and bills: two days before, on the day, and if one is missed"),
    BOUNCE("bounce_guard", "Bounce warnings", "When an account won't cover an EMI about to be auto-debited", high = true),
    LOAN_EVENTS("loan_events", "EMIs and loan changes", "As the bank's message lands: EMI paid or bounced, charges, rate changes"),
    BUDGETS("budget_alerts", "Budget alerts", "When a monthly budget is heading over, 80% gone or used up"),
    SPENDING("spending", "Unusual spends", "A spend far bigger than usual, a new subscription, or a price rise"),
    INCOME("income", "Money in", "When your salary lands, with what's already spoken for this month"),
    DIGEST("digest", "Weekly and monthly recap", "Mondays: last week's spending. The 1st: the month ahead"),
}

/**
 * One notification to post. [key] is stable for the same news, so it is sent once; [route]
 * is the screen it opens; [brand] picks the logo shown beside it.
 */
data class Alert(
    val type: AlertType,
    val key: String,
    val title: String,
    val body: String,
    val route: String? = null,
    val brand: String? = null,
    val urgent: Boolean = false,
    /** Loan id and instalment, for a "Mark paid" button. */
    val markPaid: Pair<Long, Int>? = null,
    val lines: List<String> = emptyList(),
)

/**
 * Decides what is worth a notification. Kept free of Android so it can be tested: the rule
 * throughout is to say something only when it's new, and to say what to do about it.
 */
object NotifyRules {
    /** A spend this many times the usual one is worth a mention. */
    private const val UNUSUAL_FACTOR = 3.0
    private val salaryWords = Regex("""\b(salary|sal cr|payroll)\b""", RegexOption.IGNORE_CASE)

    /** What a newly arrived bank message is worth saying, if anything. */
    fun forMessage(
        m: DetectedMessage,
        history: List<DetectedMessage>,
        s: FinanceSummary,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Alert? {
        val loan = m.loanId?.let { id -> s.loans.firstOrNull { it.loan.id == id } }
        val name = loan?.loan?.name ?: m.lender ?: "your loan"
        val amt = m.amount?.let(Fmt::money)
        val key = "msg|${m.id}"
        val loanRoute = loan?.let { "loan/${it.loan.id}" } ?: "messages"
        val brand = loan?.loan?.lender?.ifBlank { null } ?: m.lender
        return when (m.kind) {
            MessageKind.EMI_PAID -> {
                if (m.state != ReviewState.APPLIED || loan == null) return needsLook(m)
                val left = loan.remainingTenure
                val total = loan.emisPaid + left
                val milestone = when {
                    loan.isClosed || left == 0 -> "That was the last one: ${loan.loan.name} is paid off."
                    left == 1 -> "One EMI to go."
                    left <= 3 -> "$left EMIs to go."
                    total > 0 && loan.emisPaid * 2 >= total && (loan.emisPaid - 1) * 2 < total -> "You're past halfway."
                    else -> "${Fmt.plural(left, "EMI")} left."
                }
                Alert(AlertType.LOAN_EVENTS, key, "EMI paid · $name", listOfNotNull(amt?.let { "$it ticked off." }, milestone).joinToString(" "), loanRoute, brand)
            }
            MessageKind.EMI_MISSED -> Alert(
                AlertType.LOAN_EVENTS, key, "EMI bounced · $name",
                "${amt ?: "The EMI"} didn't go through. Pay ${m.lender ?: "the lender"} today: bounce charges and late fees grow each day.",
                loanRoute, brand, urgent = true,
            )
            MessageKind.LOAN_CHARGE -> Alert(
                AlertType.LOAN_EVENTS, key, "Charge on $name",
                "${m.lender ?: "The lender"} added ${amt ?: "a charge"}. If you weren't expecting it, ask them what it's for.",
                loanRoute, brand,
            )
            MessageKind.RATE_CHANGE -> Alert(
                AlertType.LOAN_EVENTS, key, "Rate changed on $name",
                m.rate?.let { "Now ${Fmt.rate(it)}. Your EMI or tenure may change; check the loan's numbers." } ?: "Check the loan's numbers.",
                loanRoute, brand,
            )
            MessageKind.LOAN_CLOSED -> Alert(AlertType.LOAN_EVENTS, key, "$name is closed", "Ask for the no-dues certificate and keep it safe.", loanRoute, brand)
            MessageKind.LOAN_DISBURSED -> Alert(
                AlertType.LOAN_EVENTS, key, "New loan from ${m.lender ?: "a lender"}",
                "${amt ?: "A loan"} was paid out. Add it so its EMIs are tracked.", "messages", m.lender,
            )
            MessageKind.CARD_BILL -> {
                val due = m.dueDate ?: return null
                Alert(
                    AlertType.DUES, key, "${m.lender ?: "Card"} bill · ${amt ?: "due"}",
                    "Due ${Fmt.date(due)}. Paying in full avoids interest of around 3-4% a month.", "dashboard", m.lender,
                )
            }
            MessageKind.CARD_PAYMENT -> Alert(
                AlertType.DUES, key, "${m.lender?.let(com.loanly.app.scan.Lenders::displayName) ?: "Your card"} got your ${amt ?: "payment"}",
                "Budgee has put it against the card's bill. Open Cards to see what's left.", "cards", m.lender,
            )
            MessageKind.SPEND -> spend(m, history, zone)
            MessageKind.BALANCE -> salary(m, s)
            else -> needsLook(m)
        }
    }

    private fun needsLook(m: DetectedMessage): Alert? =
        if (m.state != ReviewState.NEW) null
        else Alert(AlertType.LOAN_EVENTS, "msg|${m.id}", "A bank message needs a look", "${m.kind.label} from ${m.lender ?: m.sender}: tell us which loan it's for.", "messages", m.lender)

    private fun spend(m: DetectedMessage, history: List<DetectedMessage>, zone: ZoneId): Alert? {
        val amount = m.amount ?: return null
        val txns = SpendIntel.transactions(history + m, zone)
        val me = txns.lastOrNull { it.amount == amount && it.at.toLocalDate() == m.receivedOn(zone) } ?: return null
        val payee = me.payee
        val earlier = txns.filter { it !== me && it.at <= me.at }
        if (me.group == SpendGroup.SUBSCRIPTIONS && payee != null) {
            val before = earlier.lastOrNull { it.payee == payee }
            if (before == null) {
                return Alert(
                    AlertType.SPENDING, "sub|new|${payee.lowercase()}", "New subscription · $payee",
                    "${Fmt.money(amount)} went to $payee for the first time. If you didn't mean to sign up, cancel before it renews.",
                    "spending", payee,
                )
            }
            if (amount > before.amount * 1.01 && amount - before.amount >= 1) {
                return Alert(
                    AlertType.SPENDING, "sub|up|${payee.lowercase()}|${amount.toLong()}", "$payee went up",
                    "${Fmt.money(before.amount)} → ${Fmt.money(amount)}. That's ${Fmt.money((amount - before.amount) * 12)} more a year.",
                    "spending", payee,
                )
            }
            return null
        }
        // Unusual: well above what this person normally spends, judged on the last 90 days.
        val since = me.at.minusDays(90)
        val recent = earlier.filter { it.at >= since }.map { it.amount }.sorted()
        if (recent.size < 10) return null
        val median = recent[recent.size / 2]
        val p95 = recent[(recent.size * 95 / 100).coerceAtMost(recent.lastIndex)]
        if (amount < median * UNUSUAL_FACTOR || amount < p95) return null
        val times = (amount / median).toInt()
        return Alert(
            AlertType.SPENDING, "big|${m.id}", "Big spend · ${Fmt.money(amount)}${payee?.let { " at $it" } ?: ""}",
            "About ${times}× what you usually spend at once. If it wasn't you, call your bank now.",
            "spending", payee ?: m.lender,
        )
    }

    private fun salary(m: DetectedMessage, s: FinanceSummary): Alert? {
        // What came in, not the balance after it (older rows stored the balance as the amount).
        val amount = MessageParser.creditedAmount(m.body) ?: return null
        val income = s.monthlyIncome
        val looksLikePay = salaryWords.containsMatchIn(m.body) ||
            (income > 0 && amount in income * 0.85..income * 1.15)
        if (!looksLikePay) return null
        val month = m.receivedOn().let { "${it.year}-${it.monthValue}" }
        val spoken = s.totalOutflow
        return Alert(
            AlertType.INCOME, "pay|$month", "Your pay is in · ${Fmt.money(amount)}",
            if (spoken > 0) "${Fmt.money(s.totalEmi)} of EMIs and ${Fmt.money(s.totalExpenses)} of bills come out this month. ${if (amount - spoken >= 0) "About ${Fmt.money(amount - spoken)} is yours to spend." else "That's ${Fmt.money(spoken - amount)} more than came in."}"
            else "Set your EMIs and bills so we can say what's left.",
            "cashflow", m.lender,
        )
    }

    /** Reminders for what's due, each sent once per stage: two days out, on the day, overdue. */
    fun dues(dues: List<DueItem>, sent: Set<String>): List<Alert> = dues.mapNotNull { d ->
        val stage = when {
            d.daysAway < 0 -> "late"
            d.daysAway == 0L -> "today"
            d.daysAway <= 2 -> "soon"
            else -> return@mapNotNull null
        }
        val key = "due|${if (d.isLoan) "L" else if (d.cardId != null) "C" else "E"}${d.refId}|${d.date}|$stage"
        if (key in sent) return@mapNotNull null
        val title = when (stage) {
            "late" -> "${d.title} is overdue"
            "today" -> "${d.title} is due today"
            else -> "${d.title} due ${Fmt.dueIn(d.daysAway).lowercase()}"
        }
        val body = when (stage) {
            "late" -> "${Fmt.money(d.amount)} was due ${Fmt.date(d.date)}. Paying today keeps late fees and the hit to your credit score down."
            "today" -> "${Fmt.money(d.amount)} · ${d.subtitle}." + if (d.isLoan && d.instalment != null) " Already paid? Tap Mark paid." else ""
            else -> "${Fmt.money(d.amount)} on ${Fmt.date(d.date)} · ${d.subtitle}"
        }
        Alert(
            AlertType.DUES, key, title, body,
            route = if (d.isLoan) "loan/${d.refId}" else if (d.cardId != null) "card/${d.cardId}" else "cashflow",
            brand = d.title,
            urgent = stage == "late",
            markPaid = if (d.isLoan && d.instalment != null) d.refId to d.instalment else null,
        )
    }

    /** Monday morning: last week's spending against the week before, and what's due this week. */
    fun weekly(today: LocalDate, txns: List<SpendTxn>, s: FinanceSummary, sent: Set<String>): Alert? {
        if (today.dayOfWeek != DayOfWeek.MONDAY) return null
        val key = "week|$today"
        if (key in sent) return null
        val lastStart = today.minusDays(7)
        val last = txns.filter { it.at.toLocalDate() >= lastStart && it.at.toLocalDate() < today }
        val prev = txns.filter { it.at.toLocalDate() >= lastStart.minusDays(7) && it.at.toLocalDate() < lastStart }
        if (last.isEmpty()) return null
        val total = last.sumOf { it.amount }
        val prevTotal = prev.sumOf { it.amount }
        val top = last.groupBy { it.group }.maxByOrNull { (_, v) -> v.sumOf { it.amount } }
        val change = when {
            prevTotal <= 0 -> ""
            total > prevTotal * 1.1 -> " · ${Fmt.pct(total / prevTotal - 1)} more than the week before"
            total < prevTotal * 0.9 -> " · ${Fmt.pct(1 - total / prevTotal)} less than the week before"
            else -> " · about the same as the week before"
        }
        val week = s.upcomingDues(withinDays = 7).filter { it.daysAway >= 0 }
        val ahead = if (week.isEmpty()) "Nothing due this week." else "This week: ${Fmt.plural(week.size, "payment")}, ${Fmt.money(week.sumOf { it.amount })}."
        return Alert(
            AlertType.DIGEST, key, "Last week: ${Fmt.money(total)} spent$change",
            listOfNotNull(top?.let { "Most went on ${it.key.label.lowercase()} (${Fmt.money(it.value.sumOf { t -> t.amount })})." }, ahead).joinToString(" "),
            "spending",
        )
    }

    /** The 1st: what the month holds. */
    fun monthly(today: LocalDate, s: FinanceSummary, sent: Set<String>): Alert? {
        if (today.dayOfMonth != 1 || s.activeLoans.isEmpty() && s.totalExpenses <= 0) return null
        val key = "month|${today.year}-${today.monthValue}"
        if (key in sent) return null
        val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val free = s.freeCash
        return Alert(
            AlertType.DIGEST, key, "$month: ${Fmt.money(s.totalOutflow)} going out",
            "${Fmt.plural(s.activeLoans.size, "EMI")} (${Fmt.money(s.totalEmi)}) and ${Fmt.money(s.totalExpenses)} of bills. " +
                if (free >= 0) "${Fmt.money(free)} of your income is free." else "That's ${Fmt.money(-free)} more than you earn: look at the plan.",
            if (free >= 0) "cashflow" else "plan",
        )
    }
}
