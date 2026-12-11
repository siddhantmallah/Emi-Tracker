package com.loanly.app.domain

import com.loanly.app.data.CardBill
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.MessageKind
import com.loanly.app.scan.CardCatalog
import com.loanly.app.scan.CardFacts
import com.loanly.app.scan.CardSms
import com.loanly.app.scan.Lenders
import com.loanly.app.scan.Merchants
import com.loanly.app.scan.receivedOn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max

enum class BillState(val label: String) {
    NO_BILL("No bill yet"),
    UNPAID("Unpaid"),
    PART_PAID("Part paid"),
    MIN_PAID("Minimum paid"),
    PAID("Paid"),
    OVERDUE("Overdue"),
}

/** A statement: from the issuer's SMS, or entered by the user ([billId] set). */
data class CardStatement(
    val dueDate: LocalDate,
    val totalDue: Double,
    val minDue: Double?,
    val statementDate: LocalDate?,
    val billId: Long? = null,
) {
    val fromSms: Boolean get() = billId == null
}

data class CardPaid(val on: LocalDate, val amount: Double, val paymentId: Long? = null) {
    val fromSms: Boolean get() = paymentId == null
}

data class CardSpend(val on: LocalDate, val amount: Double, val payee: String?, val messageId: Long)

/** Everything known about one card today. */
data class CardStatus(
    val card: CreditCard,
    val bill: CardStatement?,
    val paidTowardsBill: Double,
    val state: BillState,
    /** Days until the bill's due date; negative once it has passed. */
    val daysToDue: Long?,
    /** Newest first. */
    val payments: List<CardPaid>,
    /** Newest first. */
    val spends: List<CardSpend>,
    val statements: List<CardStatement>,
    /** Start of the cycle the next statement will cover. */
    val cycleStart: LocalDate,
    val unbilled: Double,
    val lastCycleSpend: Double?,
    val limit: Double?,
    val availableLimit: Double?,
    val network: CardNetwork,
    val nextStatement: LocalDate?,
) {
    val leftToPay: Double get() = max(0.0, (bill?.totalDue ?: 0.0) - paidTowardsBill)
    val isDue: Boolean get() = state == BillState.UNPAID || state == BillState.PART_PAID || state == BillState.OVERDUE || state == BillState.MIN_PAID
    /** What the card owes now: the available limit when the bank quoted it, else bill left plus new spends. */
    val owed: Double get() = availableLimit?.let { a -> limit?.let { max(0.0, it - a) } } ?: (leftToPay + unbilled)
    val utilization: Double? get() = limit?.takeIf { it > 0 }?.let { (owed / it).coerceIn(0.0, 1.5) }
}

/** A card seen in the messages but not tracked yet. */
data class FoundCard(
    val issuer: String,
    val last4: String?,
    val name: String?,
    val network: CardNetwork?,
    val limit: Double?,
    val dueDay: Int?,
    val statementDay: Int?,
    val design: String,
    val messages: Int,
) {
    fun toCard() = CreditCard(
        issuer = issuer, name = name.orEmpty(), last4 = last4.orEmpty(), network = network ?: CardNetwork.OTHER,
        creditLimit = limit, statementDay = statementDay, dueDay = dueDay, design = "",
    )
}

data class CardsOverview(
    val cards: List<CardStatus>,
    val found: List<FoundCard>,
) {
    val totalDue: Double get() = cards.sumOf { if (it.isDue) it.leftToPay else 0.0 }
    val minDue: Double get() = cards.sumOf { s -> if (s.isDue && s.state != BillState.MIN_PAID) (s.bill?.minDue ?: 0.0).coerceAtMost(s.leftToPay) else 0.0 }
    val next: CardStatus? get() = cards.filter { it.isDue && it.daysToDue != null }.minByOrNull { it.daysToDue!! }
    val totalLimit: Double get() = cards.sumOf { it.limit ?: 0.0 }
    val totalOwed: Double get() = cards.filter { it.limit != null }.sumOf { it.owed }
    val utilization: Double? get() = totalLimit.takeIf { it > 0 }?.let { totalOwed / it }
}

/**
 * Builds each card's bill, payments and spends from the issuer's messages plus what the user
 * entered. Nothing from messages is written to the database, so a better reader fixes old cards too.
 */
object CardTracker {
    /** A message and the card facts read from its text. */
    private class Read(val m: DetectedMessage, val on: LocalDate, val issuer: String?, val facts: CardFacts)

    // Keyed by content, not row id: ids come round again after a restore.
    private val factCache = object : LinkedHashMap<String, CardFacts>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CardFacts>?) = size > 4_000
    }

    @Synchronized
    private fun facts(m: DetectedMessage, on: LocalDate): CardFacts =
        factCache.getOrPut("${m.fingerprint}|${m.body.hashCode()}|$on") { CardSms.read(m.body, on) }

    /** Lenders spell banks one way ("HDFC"); cards are entered another ("HDFC Bank"). */
    fun issuerKey(name: String?): String? = name?.takeIf { it.isNotBlank() }
        ?.let { Lenders.fromSender(it) ?: Lenders.fromText(it) ?: it }
        ?.lowercase()?.trim()

    private val CARD_KINDS = setOf(MessageKind.CARD_BILL, MessageKind.CARD_PAYMENT, MessageKind.SPEND)

    fun overview(
        cards: List<CreditCard>,
        bills: List<CardBill>,
        payments: List<CardPayment>,
        messages: List<DetectedMessage>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): CardsOverview {
        val reads = messages.asSequence()
            .filter { it.kind in CARD_KINDS }
            .map { m ->
                val on = m.receivedOn(zone)
                Read(m, on, issuerKey(m.lender ?: m.sender), facts(m, on))
            }
            // Spends count only when the text says which card, or that it was a credit card.
            .filter { it.m.kind != MessageKind.SPEND || it.facts.last4 != null && it.facts.credit }
            .toList()

        val statuses = cards.map { card ->
            val mine = reads.filter { belongs(it, card, cards) }
            status(card, bills.filter { it.cardId == card.id }, payments.filter { it.cardId == card.id }, mine, today)
        }
        val claimed = cards.map { issuerKey(it.issuer) to it.last4 }.toSet()
        val found = reads
            .filter { it.issuer != null && it.facts.credit && it.facts.last4 != null && (it.issuer to it.facts.last4) !in claimed }
            // Without a tail of its own, a card bill for a tracked issuer is already covered.
            .groupBy { it.issuer!! to it.facts.last4!! }
            .map { (key, list) -> foundCard(key.first, key.second, list, messages) }
            .filter { it.messages >= 1 }
            .sortedByDescending { it.messages }
        return CardsOverview(statuses, found)
    }

    private fun belongs(r: Read, card: CreditCard, all: List<CreditCard>): Boolean {
        val issuer = issuerKey(card.issuer)
        val tail = r.facts.last4
        if (tail != null && card.last4.isNotBlank()) return tail == card.last4 && (r.issuer == null || r.issuer == issuer)
        if (r.issuer == null || r.issuer != issuer) return false
        // No tail on one side: only safe when this is the user's single card from that bank.
        if (r.m.kind == MessageKind.SPEND) return false
        return all.count { issuerKey(it.issuer) == issuer } == 1
    }

    private fun status(
        card: CreditCard,
        bills: List<CardBill>,
        entered: List<CardPayment>,
        reads: List<Read>,
        today: LocalDate,
    ): CardStatus {
        val smsBills = reads.filter { it.m.kind == MessageKind.CARD_BILL && (it.m.dueDate != null) && (it.facts.totalDue ?: it.m.amount) != null }
            // Issuers remind several times per bill: the latest message for a due date wins.
            .groupBy { it.m.dueDate!! }
            .map { (due, list) ->
                val r = list.maxBy { it.m.receivedAt }
                CardStatement(due, r.facts.totalDue ?: r.m.amount!!, r.facts.minDue ?: list.firstNotNullOfOrNull { it.facts.minDue }, r.facts.statementDate ?: list.firstNotNullOfOrNull { it.facts.statementDate })
            }
        val manual = bills.map { CardStatement(it.dueDate, it.totalDue, it.minDue, it.statementDate, it.id) }
        // A bill the user typed in replaces the SMS one for the same month.
        val statements = (manual + smsBills.filter { s -> manual.none { ChronoUnit.DAYS.between(it.dueDate, s.dueDate).let { d -> d in -10..10 } } })
            .sortedByDescending { it.dueDate }

        val paid = (entered.map { CardPaid(it.paidOn, it.amount, it.id) } +
            reads.filter { it.m.kind == MessageKind.CARD_PAYMENT && it.m.amount != null }.map { CardPaid(it.on, it.m.amount!!) })
            .sortedByDescending { it.on }

        val spends = reads.filter { it.m.kind == MessageKind.SPEND && it.m.amount != null }
            .map { CardSpend(it.on, it.m.amount!!, it.m.merchant ?: Merchants.extract(it.m.body), it.m.id) }
            .sortedByDescending { it.on }

        // The bill that matters: the latest one whose statement has come out.
        val bill = statements.firstOrNull { !it.dueDate.isAfter(today.plusDays(60)) }
        val previous = bill?.let { b -> statements.firstOrNull { it.dueDate.isBefore(b.dueDate.minusDays(10)) } }
        val billStart = bill?.let { it.statementDate ?: it.dueDate.minusDays(20) }
        val paidTowards = if (bill == null) 0.0 else paid.filter { p ->
            !p.on.isBefore(billStart!!.minusDays(2)) && (previous == null || p.on.isAfter(previous.dueDate) || !p.on.isBefore(billStart))
        }.sumOf { it.amount }
        val days = bill?.let { ChronoUnit.DAYS.between(today, it.dueDate) }
        val state = when {
            bill == null -> BillState.NO_BILL
            paidTowards >= bill.totalDue - 1 -> BillState.PAID
            days!! < 0 && (bill.minDue == null || paidTowards < bill.minDue) -> BillState.OVERDUE
            bill.minDue != null && paidTowards >= bill.minDue -> BillState.MIN_PAID
            paidTowards > 0 -> BillState.PART_PAID
            days < 0 -> BillState.OVERDUE
            else -> BillState.UNPAID
        }

        val statementDay = card.statementDay ?: bill?.statementDate?.dayOfMonth
        val cycleStart = bill?.statementDate?.plusDays(1)
            ?: statementDay?.let { lastOn(it, today).plusDays(1) }
            ?: bill?.dueDate?.minusDays(19)
            ?: today.withDayOfMonth(1)
        val nextStatement = statementDay?.let { lastOn(it, today).plusMonths(1).let { d -> d.withDayOfMonth(minOf(statementDay, d.lengthOfMonth())) } }
        val unbilled = spends.filter { it.on >= cycleStart }.sumOf { it.amount }
        val lastCycleSpend = bill?.statementDate?.let { end ->
            spends.filter { it.on <= end && it.on > end.minusMonths(1) }.sumOf { it.amount }.takeIf { it > 0 }
        }
        val latestFacts = reads.sortedByDescending { it.m.receivedAt }
        val available = latestFacts.firstNotNullOfOrNull { r -> r.facts.availableLimit?.takeIf { r.m.kind == MessageKind.SPEND || r.m.kind == MessageKind.CARD_BILL } }
        val limit = card.creditLimit ?: latestFacts.firstNotNullOfOrNull { it.facts.creditLimit }
        val network = card.network.takeIf { it != CardNetwork.OTHER } ?: latestFacts.firstNotNullOfOrNull { it.facts.network } ?: CardNetwork.OTHER

        return CardStatus(
            card = card, bill = bill, paidTowardsBill = paidTowards, state = state, daysToDue = days,
            payments = paid, spends = spends, statements = statements, cycleStart = cycleStart, unbilled = unbilled,
            lastCycleSpend = lastCycleSpend, limit = limit, availableLimit = available, network = network,
            nextStatement = nextStatement,
        )
    }

    /** The most recent [day] of a month on or before [today]. */
    private fun lastOn(day: Int, today: LocalDate): LocalDate {
        val thisMonth = today.withDayOfMonth(minOf(day, today.lengthOfMonth()))
        if (!thisMonth.isAfter(today)) return thisMonth
        val prev = today.minusMonths(1)
        return prev.withDayOfMonth(minOf(day, prev.lengthOfMonth()))
    }

    private fun foundCard(issuer: String, last4: String, list: List<Read>, all: List<DetectedMessage>): FoundCard {
        val latest = list.sortedByDescending { it.m.receivedAt }
        val name = latest.firstNotNullOfOrNull { it.facts.cardName }
        val model = name?.let { n -> CardCatalog.models.firstOrNull { it.name == n && issuerKey(it.issuer) == issuer } }
        val bill = latest.firstOrNull { it.m.kind == MessageKind.CARD_BILL && it.m.dueDate != null }
        val display = Lenders.displayName(issuer)
        return FoundCard(
            issuer = display,
            last4 = last4,
            name = model?.name ?: name,
            network = latest.firstNotNullOfOrNull { it.facts.network } ?: model?.network,
            limit = latest.firstNotNullOfOrNull { it.facts.creditLimit },
            dueDay = bill?.m?.dueDate?.dayOfMonth,
            statementDay = bill?.facts?.statementDate?.dayOfMonth,
            design = model?.design.orEmpty(),
            messages = list.size,
        )
    }

    // --- Urgency ------------------------------------------------------------------------------

    /** 0 = relaxed, 1 = due now: drives the colour of due chips and card glows. */
    fun urgency(s: CardStatus): Float = when (s.state) {
        BillState.PAID, BillState.NO_BILL -> 0f
        BillState.OVERDUE -> 1.2f
        else -> {
            val d = s.daysToDue ?: return 0f
            val base = when {
                d <= 0 -> 1f
                d >= 15 -> 0.05f
                else -> (1f - d / 15f).coerceIn(0.05f, 1f)
            }
            if (s.state == BillState.MIN_PAID) base * 0.6f else base
        }
    }

    fun dueLabel(s: CardStatus): String = when (s.state) {
        BillState.NO_BILL -> s.nextStatement?.let { "Statement ${com.loanly.app.util.Fmt.date(it)}" } ?: "No bill yet"
        BillState.PAID -> "Paid"
        BillState.OVERDUE -> s.daysToDue?.let { if (it == 0L) "Due today" else "Overdue ${-it}d" } ?: "Overdue"
        else -> when (val d = s.daysToDue ?: 0) {
            0L -> "Due today"
            1L -> "Due tomorrow"
            in 2..10 -> "Due in $d days"
            else -> "Due ${com.loanly.app.util.Fmt.date(s.bill!!.dueDate)}"
        }
    }

    /** Card bills as due items, for Home and the morning reminders. */
    fun dues(o: CardsOverview, today: LocalDate): List<DueItem> = o.cards.filter { it.isDue && it.bill != null && it.state != BillState.MIN_PAID }.map { s ->
        DueItem(
            title = cardTitle(s.card),
            subtitle = "Card bill" + (s.bill!!.minDue?.let { " · min ${com.loanly.app.util.Fmt.money(it)}" } ?: ""),
            amount = s.leftToPay,
            date = s.bill.dueDate,
            daysAway = ChronoUnit.DAYS.between(today, s.bill.dueDate),
            isLoan = false,
            refId = s.card.id,
            cardId = s.card.id,
        )
    }

    fun cardTitle(c: CreditCard): String {
        val bank = Lenders.displayName(c.issuer)
        return when {
            c.name.isNotBlank() -> "$bank ${c.name}"
            c.last4.isNotBlank() -> "$bank ··${c.last4}"
            else -> "$bank card"
        }
    }
}
