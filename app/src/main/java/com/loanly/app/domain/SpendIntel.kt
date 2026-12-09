package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import com.loanly.app.util.Fmt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** How a debit reads to a person, finer than [ExpenseCategory] for everyday UPI spends. */
enum class SpendGroup(val label: String, val isTransfer: Boolean = false) {
    FOOD("Food & chai"),
    PAAN("Paan & smokes"),
    GROCERY("Groceries & stores"),
    HEALTH("Health & chemist"),
    TRANSPORT("Travel & fuel"),
    SHOPPING("Shopping"),
    BILLS("Bills & recharges"),
    SUBSCRIPTIONS("Subscriptions"),
    FUN("Fun & outings"),
    INVEST("Investments"),
    OTHER("Other"),
    PEOPLE("Sent to people", isTransfer = true),
    /** Paying a card bill or topping up a wallet moves money already counted when it was spent. */
    CARD_PAY("Cards, credit lines & wallets", isTransfer = true),
    TRANSFER("Bank transfers", isTransfer = true),
}

/** One debit, cleaned up: when, how much, a readable payee and what it was for. */
data class SpendTxn(
    val at: LocalDateTime,
    val amount: Double,
    /** Readable payee, merged across the bank's truncated spellings; null when the bank gave none. */
    val payee: String?,
    val group: SpendGroup,
) {
    val date: LocalDate get() = at.toLocalDate()
}

/** A payee you pay often and in small amounts: the stuff that quietly adds up. */
data class Habit(
    val payee: String,
    val group: SpendGroup,
    val visits: Int,
    val perWeek: Double,
    val avgTicket: Double,
    val perMonth: Double,
) {
    val perYear: Double get() = perMonth * 12
}

data class MonthTotal(val month: YearMonth, val spend: Double, val transfers: Double, val count: Int)

data class GroupTotal(val group: SpendGroup, val amount: Double, val lastMonth: Double, val count: Int)

data class PayeeTotal(val payee: String, val group: SpendGroup, val amount: Double, val count: Int)

/** Everything the history screen shows, worked out once from the stored messages. */
data class SpendReport(
    val today: LocalDate,
    val txns: List<SpendTxn>,
    val months: List<MonthTotal>,
    val thisMonth: Double,
    /** Spend by the same day of last month, to compare pace fairly. */
    val lastMonthSameDay: Double,
    val lastMonth: Double,
    val projected: Double,
    val dailyAvg: Double,
    val thisMonthTransfers: Double,
    val groups: List<GroupTotal>,
    val habits: List<Habit>,
    val topPayees: List<PayeeTotal>,
    val people: List<PayeeTotal>,
    val biggest: List<SpendTxn>,
    /** Last 35 days, oldest first. */
    val daily: List<Pair<LocalDate, Double>>,
    /** Average spend per weekday over the last 8 weeks, Monday first. */
    val weekday: List<Pair<DayOfWeek, Double>>,
    val smallCount: Int,
    val smallTotal: Double,
    val lateNightCount: Int,
    val lateNightTotal: Double,
    val nudges: List<Nudge>,
) {
    val hasData: Boolean get() = txns.isNotEmpty()
}

object SpendIntel {
    /** Payments under this count as "small" for the leak check. */
    const val SMALL = 200.0

    fun report(
        messages: List<DetectedMessage>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        learned: Map<String, SpendGroup> = emptyMap(),
    ): SpendReport {
        val txns = transactions(messages, zone, learned)
        val spends = txns.filter { !it.group.isTransfer }
        val month = YearMonth.from(today)
        val last = month.minusMonths(1)

        val months = (5 downTo 0).map { month.minusMonths(it.toLong()) }.map { m ->
            val inMonth = txns.filter { YearMonth.from(it.date) == m }
            MonthTotal(m, inMonth.filter { !it.group.isTransfer }.sumOf { it.amount }, inMonth.filter { it.group.isTransfer }.sumOf { it.amount }, inMonth.size)
        }
        val thisMonthTxns = spends.filter { YearMonth.from(it.date) == month }
        val lastMonthTxns = spends.filter { YearMonth.from(it.date) == last }
        val thisMonth = thisMonthTxns.sumOf { it.amount }
        val lastMonth = lastMonthTxns.sumOf { it.amount }
        val sameDay = minOf(today.dayOfMonth, last.lengthOfMonth())
        val lastMonthSameDay = lastMonthTxns.filter { it.date.dayOfMonth <= sameDay }.sumOf { it.amount }
        val dailyAvg = thisMonth / today.dayOfMonth
        val projected = dailyAvg * month.lengthOfMonth()

        val groups = SpendGroup.entries.mapNotNull { g ->
            val now = txns.filter { it.group == g && YearMonth.from(it.date) == month }
            val before = txns.filter { it.group == g && YearMonth.from(it.date) == last }.sumOf { it.amount }
            if (now.isEmpty() && before == 0.0) null else GroupTotal(g, now.sumOf { it.amount }, before, now.size)
        }.sortedByDescending { it.amount }

        val recent = spends.filter { !it.date.isBefore(today.minusDays(29)) }
        val habits = habits(spends, today)
        val topPayees = payeeTotals(recent.filter { it.payee != null }).take(6)
        val people = payeeTotals(txns.filter { it.group == SpendGroup.PEOPLE && !it.date.isBefore(today.minusDays(29)) }).take(5)
        val biggest = recent.sortedByDescending { it.amount }.take(5)

        val daily = (34 downTo 0).map { today.minusDays(it.toLong()) }.map { d -> d to spends.filter { it.date == d }.sumOf { it.amount } }
        val eightWeeks = spends.filter { !it.date.isBefore(today.minusDays(55)) }
        val weekday = DayOfWeek.entries.map { dow ->
            val days = (0 until 56).map { today.minusDays(it.toLong()) }.filter { it.dayOfWeek == dow }
            val totals = days.map { d -> eightWeeks.filter { it.date == d }.sumOf { it.amount } }.sorted()
            dow to (totals[totals.size / 2] + totals[(totals.size - 1) / 2]) / 2
        }

        val small = thisMonthTxns.filter { it.amount < SMALL }
        val late = recent.filter { it.at.hour >= 22 || it.at.hour < 4 }

        val report = SpendReport(
            today, txns, months, thisMonth, lastMonthSameDay, lastMonth, projected, dailyAvg,
            txns.filter { it.group.isTransfer && YearMonth.from(it.date) == month }.sumOf { it.amount },
            groups, habits, topPayees, people, biggest, daily, weekday,
            small.size, small.sumOf { it.amount }, late.size, late.sumOf { it.amount }, emptyList(),
        )
        return report.copy(nudges = nudges(report))
    }

    /** [learned]: lower-cased payee → group, from [com.loanly.app.ai.PatternLearner]; used where the rules say Other. */
    fun transactions(messages: List<DetectedMessage>, zone: ZoneId = ZoneId.systemDefault(), learned: Map<String, SpendGroup> = emptyMap()): List<SpendTxn> {
        val debits = dedupe(messages.filter { it.kind == MessageKind.SPEND && (it.amount ?: 0.0) > 0 })
        val names = canonicalNames(debits.mapNotNull { it.merchant ?: upiName(it.body) })
        return debits.map { m ->
            val payee = (m.merchant ?: upiName(m.body))?.let { names[key(it)] }
            SpendTxn(
                at = LocalDateTime.ofInstant(Instant.ofEpochMilli(m.receivedAt), zone),
                amount = m.amount!!,
                payee = payee,
                group = classify(payee, m.category, m.body).let { g ->
                    if (g == SpendGroup.OTHER && payee != null) learned[payee.lowercase()] ?: g else g
                },
            )
        }.sortedByDescending { it.at }
    }

    /** Stored learned names ("payee" → group name) as groups; unknown names are dropped. */
    fun parseLearned(raw: Map<String, String>): Map<String, SpendGroup> =
        raw.mapNotNull { (k, v) -> runCatching { SpendGroup.valueOf(v) }.getOrNull()?.let { k to it } }.toMap()

    /** Could this payee be a person rather than a business? Such names are never sent off the phone. */
    fun mayBePerson(payee: String): Boolean {
        val words = payee.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        return words.size <= 3 && words.all { w -> w.all(Char::isLetter) } && words.none { it in businessHints }
    }

    // ---------- Classification ----------

    private val keywords: List<Pair<SpendGroup, List<String>>> = listOf(
        SpendGroup.PAAN to listOf("pan", "paan", "bidi", "beedi", "tobacco", "cigarette", "gutka"),
        SpendGroup.FOOD to listOf(
            "tea", "chai", "cafe", "coffee", "bakery", "bakers", "lunch", "hotel", "restaurant", "dhaba", "food", "foods",
            "swiggy", "zomato", "biryani", "kitchen", "canteen", "juice", "snacks", "sweets", "mithai", "vada", "pizza",
            "burger", "hospitality", "kfc", "mcdonald", "domino", "dosa", "bhel", "chinese", "wala", "wale", "eatery",
        ),
        SpendGroup.HEALTH to listOf("chemist", "chemis", "medical", "medicos", "pharma", "pharmacy", "clinic", "hospital", "diagnostic", "lab", "apollo", "netmeds", "dental"),
        SpendGroup.GROCERY to listOf(
            "store", "stores", "super", "supermarket", "mart", "kirana", "provision", "general", "dairy", "milk", "vegetable",
            "fruits", "bazaar", "bazar", "dmart", "blinkit", "zepto", "bigbasket", "grocery", "traders", "enterprises",
        ),
        SpendGroup.TRANSPORT to listOf("petrol", "fuel", "pump", "uber", "ola", "rapido", "metro", "irctc", "railway", "fastag", "parking", "auto", "travels", "redbus", "indigo"),
        SpendGroup.SHOPPING to listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "fashion", "garment", "garments", "footwear", "mall", "collection", "nykaa", "electronics", "mobile"),
        SpendGroup.BILLS to listOf("recharge", "communication", "jio", "airtel", "vodafone", "vi", "bsnl", "electricity", "power", "broadband", "gas", "water", "bill", "billdesk"),
        SpendGroup.SUBSCRIPTIONS to listOf("google", "netflix", "spotify", "prime", "hotstar", "youtube", "apple", "sonyliv", "zee5", "openai", "claude", "hostinger", "godaddy", "microsoft", "adobe", "playstore"),
        SpendGroup.FUN to listOf("pvr", "inox", "cinema", "bookmyshow", "bigtree", "game", "gaming", "club", "bar", "pub", "salon", "spa", "gym", "beer", "wine", "wines", "liquor", "spirits", "fireworks"),
        SpendGroup.INVEST to listOf("zerodha", "groww", "upstox", "mutual", "sip", "lic", "insurance", "nps"),
    )

    private val businessHints = keywords.flatMap { it.second }.toSet() + setOf("shop", "ltd", "pvt", "limited", "india", "services", "co", "and", "&")

    fun classify(payee: String?, stored: ExpenseCategory?, body: String): SpendGroup {
        val b = body.uppercase()
        if (cardPay.containsMatchIn(b)) return SpendGroup.CARD_PAY
        val pw = payee?.lowercase()?.split(Regex("[^a-z0-9]+"))?.filter { it.isNotBlank() }.orEmpty()
        if (pw.any { w -> lenders.any { matches(w, it) } }) return SpendGroup.CARD_PAY
        if (payee == null) {
            val moved = listOf("IMPS", "NEFT", "RTGS", "TRANSFER", "AS PER YOUR REQUEST", "STANDING INSTRUCTION").any { it in b }
            return if (moved || ownTransfer.containsMatchIn(b)) SpendGroup.TRANSFER else fromCategory(stored)
        }
        val words = payee.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        for ((group, keys) in keywords) {
            if (words.any { w -> keys.any { k -> matches(w, k) } }) return group
        }
        if (stored != null && stored != ExpenseCategory.OTHER) return fromCategory(stored)
        if (looksLikePerson(words) || (words.size == 1 && words[0] !in businessHints && personalVpa.containsMatchIn(body))) return SpendGroup.PEOPLE
        return SpendGroup.OTHER
    }

    private val cardPay = Regex("""CRED WALLET|\bON CRED\b|CREDIT CARD (BILL|PAYMENT)|CARD BILL PAYMENT|PAYMENT (RECEIVED )?TOWARDS (YOUR )?CARD|WALLET (TOP.?UP|LOAD)""")

    /** Banks, card issuers and credit lines: paying them settles money already spent. */
    private val lenders = setOf(
        "cred", "bank", "finance", "fincorp", "financial", "capital", "credit", "card", "cards", "loan", "loans",
        "freo", "freopay", "slice", "lazypay", "simpl", "kreditbee", "moneyview", "navi", "bajaj", "fibe", "kissht", "postpaid", "snapmint",
    )

    /** "a/c X2650 debited ... and a/c X730 credited": money moved between accounts. */
    private val ownTransfer = Regex("""DEBITED.{0,80}A/C\s*\S+\s*CREDITED""")

    /** HSBC and others: "paid from HSBC account XX to SNAPMINT FINANCIAL ... on 02-Nov-26". */
    private val paidTo = Regex("""paid from .{0,40}? to (.+?) on \d""", RegexOption.IGNORE_CASE)

    private val upiPayee = Regex("""UPI/(?:DR|P2A|P2M|CR)?/?\d{6,}/([A-Za-z][A-Za-z .]{2,40}?)(?:\s+(?:Bal|Avl|Ref)|/|\.|$)""", RegexOption.IGNORE_CASE)

    /** The payee some banks put only inside the text, as in "UPI/DR/123456/NEHA SURESH KULK Bal ...". */
    fun upiName(body: String): String? =
        (upiPayee.find(body) ?: paidTo.find(body))?.groupValues?.get(1)?.trim()?.substringBefore('@')?.takeIf { it.length >= 3 }

    /**
     * The same debit often arrives twice: an SMS and an email, or two SMS from one bank. Same
     * amount from different senders within 20 minutes counts once.
     */
    private fun dedupe(debits: List<DetectedMessage>): List<DetectedMessage> {
        val kept = mutableListOf<DetectedMessage>()
        for (m in debits.sortedBy { it.receivedAt }) {
            val twin = kept.any { k ->
                k.amount == m.amount && k.sender != m.sender && abs(k.receivedAt - m.receivedAt) <= 20 * 60_000L
            }
            if (!twin) kept += m
        }
        return kept
    }

    /**
     * [word] is [key], a bank's truncation of it ("chemis" for "chemist"), or it with a short
     * ending ("stores", "medicals"). Short keys must match exactly, so "mall" never catches "Mallik".
     */
    private fun matches(word: String, key: String): Boolean =
        word == key ||
            (word.length >= 5 && key.startsWith(word)) ||
            (key.length >= 5 && word.startsWith(key) && word.length - key.length <= 2)

    /** "rahul nishad", "nehakulkarni7", "rohanverma143-5": a name or a personal UPI handle, nothing shop-like. */
    private fun looksLikePerson(words: List<String>): Boolean {
        if (words.isEmpty() || words.any { w -> w in businessHints || businessHints.any { k -> k.length >= 4 && matches(w, k) } }) return false
        if (words.any { w -> w.any { it.isDigit() } && w.any { it.isLetter() } }) return true
        if (words.size == 1) return false
        return words.size <= 4 && words.all { w -> w.all { it.isLetter() } }
    }

    /** A personal UPI address in the text, like "name@okicici" or "98xxxx@ybl". */
    private val personalVpa = Regex("""[a-z0-9.\-_]+@(ok[a-z]+|ybl|ibl|axl|apl|paytm|upi)\b""", RegexOption.IGNORE_CASE)

    /** The spending group a planned expense's category belongs to. */
    fun groupFor(c: ExpenseCategory?): SpendGroup = fromCategory(c)

    private fun fromCategory(c: ExpenseCategory?): SpendGroup = when (c) {
        ExpenseCategory.DINING -> SpendGroup.FOOD
        ExpenseCategory.GROCERIES, ExpenseCategory.HOUSEHOLD -> SpendGroup.GROCERY
        ExpenseCategory.HEALTH -> SpendGroup.HEALTH
        ExpenseCategory.TRANSPORT, ExpenseCategory.TRAVEL -> SpendGroup.TRANSPORT
        ExpenseCategory.SHOPPING -> SpendGroup.SHOPPING
        ExpenseCategory.UTILITIES, ExpenseCategory.MOBILE_INTERNET, ExpenseCategory.RENT, ExpenseCategory.INSURANCE, ExpenseCategory.EDUCATION -> SpendGroup.BILLS
        ExpenseCategory.SUBSCRIPTIONS -> SpendGroup.SUBSCRIPTIONS
        ExpenseCategory.ENTERTAINMENT, ExpenseCategory.PERSONAL_CARE -> SpendGroup.FUN
        ExpenseCategory.INVESTMENT -> SpendGroup.INVEST
        ExpenseCategory.FAMILY -> SpendGroup.PEOPLE
        ExpenseCategory.OTHER, null -> SpendGroup.OTHER
    }

    // ---------- Payee names ----------

    /** Banks cut payee names at 12 characters, so "gupta pan bi" and "gupta pan bidi shop" are one shop. */
    private fun key(merchant: String) = merchant.lowercase().replace(Regex("\\s+"), " ").trim().take(12).trim()

    private fun canonicalNames(merchants: List<String>): Map<String, String> =
        merchants.groupBy { key(it) }.mapValues { (_, list) -> titleCase(list.maxBy { it.trim().length }.trim()) }

    private fun titleCase(s: String): String = s.lowercase().split(' ').filter { it.isNotBlank() }
        .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    // ---------- Patterns ----------

    /** Payees seen 6+ times in 60 days at a usual ticket under ₹1,000. */
    fun habits(spends: List<SpendTxn>, today: LocalDate): List<Habit> {
        val since = today.minusDays(59)
        return spends.filter { it.payee != null && !it.date.isBefore(since) }
            .groupBy { it.payee!! }
            .mapNotNull { (payee, list) ->
                if (list.size < 6) return@mapNotNull null
                val median = list.map { it.amount }.sorted()[list.size / 2]
                if (median >= 1000) return@mapNotNull null
                val first = list.minOf { it.date }
                val days = (ChronoUnit.DAYS.between(first, today) + 1).coerceIn(14, 60).toDouble()
                val total = list.sumOf { it.amount }
                Habit(
                    payee = payee,
                    group = list.groupingBy { it.group }.eachCount().maxBy { it.value }.key,
                    visits = list.size,
                    perWeek = list.size / days * 7,
                    avgTicket = total / list.size,
                    perMonth = total / days * 30,
                )
            }
            .sortedByDescending { it.perMonth }
            .take(6)
    }

    private fun payeeTotals(list: List<SpendTxn>): List<PayeeTotal> = list.filter { it.payee != null }
        .groupBy { it.payee!! }
        .map { (p, l) -> PayeeTotal(p, l.first().group, l.sumOf { it.amount }, l.size) }
        .sortedByDescending { it.amount }

    // ---------- What to say about it ----------

    private fun nudges(r: SpendReport): List<Nudge> {
        val out = mutableListOf<Nudge>()
        if (r.lastMonthSameDay > 0 && r.thisMonth > 0) {
            val change = (r.thisMonth - r.lastMonthSameDay) / r.lastMonthSameDay
            if (change >= 0.15) out += Nudge(
                "pace", "Spending ${Fmt.pct(change)} faster than last month",
                "${Fmt.compact(r.thisMonth)} by the ${ordinal(r.today.dayOfMonth)}, against ${Fmt.compact(r.lastMonthSameDay)} at this point last month. At this pace the month ends near ${Fmt.compact(r.projected)}.",
                Tone.HEADS_UP, "+${Fmt.pct(change)}",
            ) else if (change <= -0.15) out += Nudge(
                "pace", "${Fmt.pct(-change)} lighter than last month",
                "${Fmt.compact(r.thisMonth)} so far, against ${Fmt.compact(r.lastMonthSameDay)} by this day last month. Keep it up.",
                Tone.WIN, "−${Fmt.pct(-change)}",
            )
        }
        r.habits.firstOrNull()?.let { h ->
            out += Nudge(
                "habit", "${h.payee} is a habit",
                "About ${one(h.perWeek)} visits a week at ${Fmt.compact(h.avgTicket)} each: ${Fmt.compact(h.perMonth)} a month, ${Fmt.compact(h.perYear)} a year.",
                Tone.TIP, "${Fmt.compact(h.perYear)}/yr",
            )
        }
        if (r.smallCount >= 15) out += Nudge(
            "small", "${r.smallCount} small payments added up",
            "Payments under ${Fmt.compact(SMALL)} came to ${Fmt.compact(r.smallTotal)} this month. Small ones are the easiest to miss.",
            Tone.HEADS_UP, Fmt.compact(r.smallTotal),
        )
        val weekdayAvg = r.weekday.filter { it.first.value <= 5 }.map { it.second }.average()
        val weekendAvg = r.weekday.filter { it.first.value > 5 }.map { it.second }.average()
        if (weekdayAvg > 0 && weekendAvg / weekdayAvg >= 1.4) out += Nudge(
            "weekend", "Weekends cost ${one(weekendAvg / weekdayAvg)}× a weekday",
            "You spend about ${Fmt.compact(weekendAvg)} on a Saturday or Sunday, against ${Fmt.compact(weekdayAvg)} on a weekday.",
            Tone.TIP, "${one(weekendAvg / weekdayAvg)}×",
        )
        r.groups.firstOrNull { !it.group.isTransfer && it.lastMonth > 0 && it.amount > it.lastMonth * 1.3 && it.amount - it.lastMonth > 1000 }?.let { g ->
            out += Nudge(
                "group", "${g.group.label} is up ${Fmt.pct((g.amount - g.lastMonth) / g.lastMonth)}",
                "${Fmt.compact(g.amount)} this month against ${Fmt.compact(g.lastMonth)} all of last month.",
                Tone.ALERT, "+${Fmt.compact(g.amount - g.lastMonth)}",
            )
        }
        if (r.lateNightCount >= 5) out += Nudge(
            "late", "${r.lateNightCount} late-night payments",
            "After 10 pm in the last 30 days, worth ${Fmt.compact(r.lateNightTotal)}. Late spends are often the ones we regret.",
            Tone.TIP, Fmt.compact(r.lateNightTotal),
        )
        if (r.thisMonthTransfers > r.thisMonth && r.thisMonthTransfers > 0) out += Nudge(
            "transfers", "Most money left as transfers",
            "${Fmt.compact(r.thisMonthTransfers)} went to people and other accounts this month, more than you spent in shops.",
            Tone.TIP, Fmt.compact(r.thisMonthTransfers),
        )
        return out
    }

    private fun one(x: Double) = String.format(java.util.Locale.ENGLISH, "%.1f", x)

    private fun ordinal(d: Int): String = d.toString() + when {
        d in 11..13 -> "th"
        d % 10 == 1 -> "st"
        d % 10 == 2 -> "nd"
        d % 10 == 3 -> "rd"
        else -> "th"
    }

    /** Rough share of [part] in [whole] as a whole percent, safe for zeros. */
    fun share(part: Double, whole: Double): Int = if (whole <= 0) 0 else (part / whole * 100).roundToInt()
}
