package com.loanly.app.domain

import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.Merchants
import com.loanly.app.scan.MessageParser
import com.loanly.app.scan.receivedOn
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** How an autopay is set up, which decides where it can be cancelled. */
enum class PayRail(val label: String) {
    UPI("UPI autopay"),
    CARD("Card standing instruction"),
    NACH("Bank e-mandate (NACH)"),
    UNKNOWN("Recurring charge"),
}

enum class SubFlag { PRICE_UP, TRIAL, IDLE }

/** Something that charges the user again and again. */
data class Subscription(
    val name: String,
    val rail: PayRail,
    /** The usual charge; for a mandate with no charge yet, its limit. */
    val amount: Double,
    /** Months between charges: 1, 3, 6 or 12. */
    val everyMonths: Int?,
    val lastCharged: LocalDate?,
    val nextCharge: LocalDate?,
    val charges: Int,
    /** When the autopay was set up, if Budgee saw the message. */
    val setUpOn: LocalDate?,
    /** The charge before the latest one, when the price went up. */
    val previousAmount: Double?,
    val flags: Set<SubFlag>,
    val bank: String?,
    /** Tells apart two subscriptions from one payee, such as two Google Play plans. */
    val variant: String = "",
) {
    val key: String get() = Subscriptions.keyOf(name) + variant
    val monthly: Double get() = everyMonths?.let { amount / it } ?: 0.0
    val yearly: Double get() = monthly * 12
}

data class SubscriptionReport(val subs: List<Subscription>) {
    val monthly: Double get() = subs.sumOf { it.monthly }
    val flagged: List<Subscription> get() = subs.filter { it.flags.isNotEmpty() }
    val isEmpty: Boolean get() = subs.isEmpty()
}

/**
 * Finds subscriptions and autopays: UPI and card mandates from the bank's set-up messages, and
 * payees charged on a steady monthly or yearly rhythm. It flags price rises, trials about to turn
 * paid, and mandates that sit unused but can still take money, and says how to cancel each one.
 */
object Subscriptions {
    const val HISTORY_DAYS = 400L
    /** A price rise worth pointing out. */
    const val RISE = 0.04
    /** A mandate set up this recently with nothing charged yet may be a trial. */
    const val TRIAL_DAYS = 35L
    /** A mandate unused this long can be cancelled. */
    const val IDLE_DAYS = 100L
    private const val TRIAL_MAX = 10.0

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val UPI = rx("""\bupi\b|autopay|auto pay|\bvpa\b|@""")
    private val CARD_SI = rx("""card|standing instruction|\bsi\b|e-?mandate on""")
    private val NACH = rx("""\bnach\b|\becs\b|e-?nach""")
    private val CANCELLED = rx("""revoked|cancell?ed|paused|deactivated""")
    private val TRIAL = rx("""\btrial\b|\bfree for\b""")
    private val RECURRING = rx("""mandate|auto-?pay|auto-?debit|standing instruction|\bsi\b|recurring|subscription|\bnach\b|\becs\b""")
    private val KNOWN = rx(
        """netflix|spotify|youtube|google ?one|google play|prime video|amazon prime|hotstar|jiocinema|jio ?hotstar|sonyliv|zee5|""" +
            """apple|icloud|chatgpt|openai|claude|anthropic|microsoft|office 365|adobe|canva|linkedin|zomato gold|swiggy one|""" +
            """cult|gym|times prime|audible|kindle|notion|dropbox|github|figma|duolingo|tinder|bumble|airtel xstream|jiosaavn|gaana|""" +
            """mubi|discovery|aha|hoichoi|sun nxt|alt ?balaji|eros""",
    )

    /** Words after a payee's name that don't change who it is: "Airtel Postpaid", "Hostinger Pt", "Spotify India LLP". */
    private val SUFFIX = Regex("""\b(?:postpaid|prepaid|broadband|pt|pvt|private|ltd|limited|llp|india|inc|services)\b""", RegexOption.IGNORE_CASE)
    private val SET_UP = rx("""created|registered|set ?up|activated|approved""")

    fun keyOf(name: String): String =
        name.replace(SUFFIX, " ").lowercase().replace(Regex("""[^a-z0-9]"""), "").ifEmpty { name.lowercase() }.take(10)

    private class Charge(val on: LocalDate, val amount: Double, val name: String, val body: String, val bank: String?)

    fun report(messages: List<DetectedMessage>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): SubscriptionReport {
        val since = today.minusDays(HISTORY_DAYS)
        val recent = messages.filter { it.receivedOn(zone).isAfter(since) }

        // Spends that recur, and autopays set up or cancelled, by payee.
        val spends = recent.asSequence()
            .filter { it.kind == MessageKind.SPEND && (it.amount ?: 0.0) > 0 }
            .mapNotNull { m ->
                val name = m.merchant ?: Merchants.extract(m.body) ?: return@mapNotNull null
                Charge(m.receivedOn(zone), m.amount!!, name, m.body, m.lender)
            }
            .toList()
        val charges = spends.groupBy { keyOf(it.name) }
        // The latest mandate message per payee says whether it's live.
        val mandates = recent.filter { it.kind == MessageKind.MANDATE }
            .mapNotNull { m ->
                (m.merchant?.takeUnless(MessageParser::isGenericPayee) ?: MessageParser.mandatePayee(m.body))?.let { it to m }
            }
            .groupBy { keyOf(it.first) }

        val out = mutableListOf<Subscription>()
        for ((key, list) in charges) {
            val all = list.sortedBy { it.on }.distinctBy { it.on to it.amount }
            val mandate = mandates[key]?.maxBy { it.second.receivedAt }?.second
            if (mandate != null && CANCELLED.containsMatchIn(mandate.body)) continue
            val sure = mandate != null || all.any { RECURRING.containsMatchIn(it.body) }
            // One payee can bill two plans on the same days (two Google Play subscriptions): split them by price.
            val plans = if (rhythm(all.map { it.on }, sure) != null) listOf(all)
            else all.groupBy { it.amount }.values.filter { it.size >= 2 }
            for (sorted in plans) {
                val every = rhythm(sorted.map { it.on }, sure) ?: continue
                val known = sure || sorted.any { KNOWN.containsMatchIn(it.name) }
                val category = sorted.map { Merchants.categorize(it.name, it.body) }.firstOrNull()
                if (!known && category != ExpenseCategory.SUBSCRIPTIONS) continue
                val last = sorted.last()
                // A charge more than 2.5 rhythms ago: stopped.
                if (ChronoUnit.DAYS.between(last.on, today) > every * 30.44 * 2.5) continue
                val prev = sorted.getOrNull(sorted.size - 2)
                val rose = prev != null && last.amount > prev.amount * (1 + RISE) && last.amount - prev.amount >= 10
                out += Subscription(
                    name = last.name, rail = rail(mandate?.body ?: last.body), amount = last.amount, everyMonths = every,
                    lastCharged = last.on, nextCharge = last.on.plusMonths(every.toLong()), charges = sorted.size,
                    setUpOn = mandate?.receivedOn(zone),
                    previousAmount = if (rose) prev!!.amount else null,
                    flags = if (rose) setOf(SubFlag.PRICE_UP) else emptySet(), bank = last.bank,
                    variant = if (plans.size > 1) "-" + last.amount.toLong() else "",
                )
            }
        }

        // Mandates with no matching charges: a trial about to turn paid, or an unused autopay.
        for ((key, list) in mandates) {
            if (out.any { keyOf(it.name) == key }) continue
            // The name from the bank's own set-up message, when there is one ("Airtel", not "Airtel Postpaid").
            val latest = list.maxBy { it.second.receivedAt }
            val m = latest.second
            val name = list.minBy { it.first.length }.first
            if (CANCELLED.containsMatchIn(m.body)) continue
            // Set up again after a cancellation: count from the new set-up.
            val cancelledAt = list.filter { CANCELLED.containsMatchIn(it.second.body) }.maxOfOrNull { it.second.receivedAt } ?: Long.MIN_VALUE
            val live = list.filter { it.second.receivedAt > cancelledAt }
            val setUp = live.minOf { it.second.receivedOn(zone) }
            val upcoming = m.dueDate?.takeIf { !it.isBefore(today) }
            // Only a renewal notice, long gone, and never a set-up: nothing to show.
            if (live.none { SET_UP.containsMatchIn(it.second.body) } && upcoming == null) continue
            val age = ChronoUnit.DAYS.between(setUp, today)
            val limit = m.amount ?: live.mapNotNull { it.second.amount }.maxOrNull()
            val small = limit != null && limit <= TRIAL_MAX
            val charged = charges[key].orEmpty().filter { !it.on.isBefore(setUp) }.sortedBy { it.on }
            // Charging, but not often enough yet to show a beat: a live autopay all the same.
            if (charged.isNotEmpty()) {
                val last = charged.last()
                out += Subscription(
                    name = name, rail = rail(m.body), amount = last.amount, everyMonths = null, lastCharged = last.on,
                    nextCharge = upcoming, charges = charged.size, setUpOn = setUp, previousAmount = null, flags = emptySet(),
                    bank = last.bank ?: m.lender,
                )
                continue
            }
            // A new autopay for a real amount is just new; a token one (₹1, ₹2) usually means a free trial.
            val flag = when {
                TRIAL.containsMatchIn(m.body) || small && age <= TRIAL_DAYS -> SubFlag.TRIAL
                age >= IDLE_DAYS -> SubFlag.IDLE
                else -> null
            }
            out += Subscription(
                name = name, rail = rail(m.body),
                amount = limit ?: 0.0, everyMonths = null, lastCharged = null,
                nextCharge = upcoming, charges = 0, setUpOn = setUp, previousAmount = null,
                flags = setOfNotNull(flag), bank = m.lender,
            )
        }
        return SubscriptionReport(out.sortedWith(compareByDescending<Subscription> { it.flags.isNotEmpty() }.thenByDescending { it.monthly }))
    }

    /**
     * Months between charges, when the dates keep a steady monthly, quarterly, half-yearly or yearly beat.
     * A monthly beat needs three charges, or two when the bank says it's an autopay ([sure]).
     */
    internal fun rhythm(dates: List<LocalDate>, sure: Boolean = false): Int? {
        if (dates.size < 2) return null
        val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
        for (months in listOf(1, 3, 6, 12)) {
            val target = months * 30.44
            val slack = if (months == 1) 5.0 else months * 4.0
            if (gaps.all { abs(it - target) <= slack } && (months > 1 || dates.size >= 3 || sure)) return months
        }
        return null
    }

    private fun rail(body: String): PayRail = when {
        NACH.containsMatchIn(body) -> PayRail.NACH
        UPI.containsMatchIn(body) -> PayRail.UPI
        CARD_SI.containsMatchIn(body) -> PayRail.CARD
        else -> PayRail.UNKNOWN
    }

    /** Where to cancel: the service first, when Budgee knows it, then the payment rail. */
    fun howToCancel(s: Subscription): List<String> {
        val n = s.name.lowercase()
        val service = when {
            "netflix" in n -> "Netflix: Account → Membership → Cancel membership."
            "spotify" in n -> "Spotify: spotify.com/account → Manage your plan → Cancel."
            "youtube" in n -> "YouTube: your profile → Purchases and memberships → the membership → Cancel."
            "google" in n || "play" in n -> "Google Play: Play Store → your profile → Payments & subscriptions → Subscriptions → Cancel."
            "prime" in n || "amazon" in n -> "Amazon Prime: Your Account → Prime Membership → End membership."
            "hotstar" in n || "jio" in n -> "JioHotstar: My Space → Subscription → Cancel."
            "apple" in n || "icloud" in n -> "Apple: Settings → your name → Subscriptions → Cancel."
            "openai" in n || "chatgpt" in n -> "ChatGPT: Settings → Account → Manage subscription → Cancel."
            "microsoft" in n || "office" in n -> "Microsoft: account.microsoft.com → Services & subscriptions → Cancel."
            "adobe" in n -> "Adobe: account.adobe.com → Plans → Cancel plan (early cancellation can carry a fee)."
            "linkedin" in n -> "LinkedIn: Me → Premium features → Manage Premium account → Cancel."
            else -> null
        }
        val rail = when (s.rail) {
            PayRail.UPI -> "Then in the UPI app you approved it in (Google Pay, PhonePe, Paytm, BHIM or your bank's), open Autopay or Mandates and cancel it, so nothing more can be taken."
            PayRail.CARD -> "Then remove the standing instruction from your card in the bank's app or net banking (Cards → Standing instructions or e-mandates)."
            PayRail.NACH -> "Then cancel the e-NACH mandate in net banking (Mandates), or write to the bank to stop it."
            PayRail.UNKNOWN -> "If it's on a card or UPI autopay, cancel that too, in the bank or UPI app."
        }
        return listOfNotNull(service ?: "Cancel it in ${s.name}'s app or website first, so you don't lose what you've paid for.", rail)
    }

    fun nudges(r: SubscriptionReport, today: LocalDate): List<Nudge> = r.flagged.take(3).map { s ->
        val key = "sub-${s.key}-${s.flags.first()}-${s.lastCharged ?: s.setUpOn}"
        when {
            SubFlag.PRICE_UP in s.flags -> Nudge(
                key, "${s.name} now costs ${Fmt.money(s.amount)}",
                "Up from ${Fmt.money(s.previousAmount!!)}: ${Fmt.money((s.amount - s.previousAmount) * 12 / (s.everyMonths ?: 1))} more a year. Still worth it?",
                Tone.HEADS_UP, figure = "+" + Fmt.compact(s.amount - s.previousAmount), action = NudgeAction.OpenSubscriptions, actionLabel = "See subscriptions",
            )
            SubFlag.TRIAL in s.flags -> Nudge(
                key, "${s.name} trial will turn paid",
                "An autopay was set up ${s.setUpOn?.let { "on ${Fmt.date(it)}" } ?: "recently"}" +
                    (s.nextCharge?.let { ", first charge ${Fmt.date(it)}. Cancel before then if you don't want it." }
                        ?: ". Cancel it before the first charge if you don't want it."),
                Tone.HEADS_UP, figure = s.nextCharge?.let { "${ChronoUnit.DAYS.between(today, it)}d" },
                action = NudgeAction.OpenSubscriptions, actionLabel = "How to cancel",
            )
            else -> Nudge(
                key, "Unused autopay: ${s.name}",
                "Set up ${s.setUpOn?.let { Fmt.date(it) } ?: "a while ago"} and never charged, but it can still take ${if (s.amount > 0) "up to ${Fmt.money(s.amount)}" else "money"}. Cancel it if you've moved on.",
                Tone.TIP, action = NudgeAction.OpenSubscriptions, actionLabel = "How to cancel",
            )
        }
    }
}
