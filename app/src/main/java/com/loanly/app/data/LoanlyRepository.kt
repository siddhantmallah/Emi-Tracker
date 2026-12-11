package com.loanly.app.data

import androidx.room.withTransaction
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.LoanStatus
import com.loanly.app.domain.assumedPayments
import com.loanly.app.domain.status
import com.loanly.app.scan.LoanAction
import com.loanly.app.scan.MessageMatcher
import com.loanly.app.scan.MessageParser
import com.loanly.app.scan.SensitiveText
import com.loanly.app.scan.parsed
import com.loanly.app.scan.receivedOn
import com.loanly.app.scan.toRow
import com.loanly.app.scan.withoutCardData
import com.loanly.app.util.Fmt
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** A raw SMS or email handed to [LoanlyRepository.ingest]. */
data class IncomingMessage(val source: MessageSource, val sender: String, val body: String, val receivedAt: Long)

/** Everything the user tracks, as synced to the cloud. Detected messages stay on the device. */
data class Snapshot(
    val loans: List<Loan>,
    val expenses: List<Expense>,
    val incomes: List<Income>,
    val payments: List<LoanPayment>,
    val cards: List<CreditCard> = emptyList(),
    val cardBills: List<CardBill> = emptyList(),
    val cardPayments: List<CardPayment> = emptyList(),
    val lent: List<LentMoney> = emptyList(),
) {
    val size: Int get() = loans.size + expenses.size + incomes.size + payments.size + cards.size + cardBills.size + cardPayments.size + lent.size
    val isEmpty: Boolean get() = loans.isEmpty() && expenses.isEmpty() && incomes.isEmpty() && cards.isEmpty() && lent.isEmpty()
}

class LoanlyRepository(private val db: LoanlyDatabase) {
    private val loanDao = db.loanDao()
    private val expenseDao = db.expenseDao()
    private val incomeDao = db.incomeDao()
    private val paymentDao = db.paymentDao()
    private val messageDao = db.messageDao()
    private val cardDao = db.cardDao()
    private val lentDao = db.lentDao()

    val loans: Flow<List<Loan>> = loanDao.observeAll()
    val expenses: Flow<List<Expense>> = expenseDao.observeAll()
    val incomes: Flow<List<Income>> = incomeDao.observeAll()
    val payments: Flow<List<LoanPayment>> = paymentDao.observeAll()
    val messages: Flow<List<DetectedMessage>> = messageDao.observeVisible()
    val offerCount: Flow<Int> = messageDao.observeOfferCount()
    val cards: Flow<List<CreditCard>> = cardDao.observeCards()
    val cardBills: Flow<List<CardBill>> = cardDao.observeBills()
    val cardPayments: Flow<List<CardPayment>> = cardDao.observePayments()
    val lent: Flow<List<LentMoney>> = lentDao.observe()

    /**
     * Saves [loan]. A new loan has its past-due EMIs ticked, since most borrowers add a loan they
     * have been paying. Changing the schedule (start date, due day) rebuilds those assumed ticks.
     * A [targetOutstanding] is recorded as a balance correction so later ticks keep reducing it.
     */
    suspend fun saveLoan(loan: Loan, targetOutstanding: Double? = null, today: LocalDate = LocalDate.now()): Long =
        db.withTransaction {
            val old = if (loan.id == 0L) null else loanDao.get(loan.id)
            val rowId = loanDao.upsert(loan)
            val id = if (loan.id == 0L) rowId else loan.id
            val saved = loan.copy(id = id)
            when {
                old == null -> paymentDao.insertAll(saved.assumedPayments(today))
                old.startDate != saved.startDate || old.dueDay != saved.dueDay -> {
                    paymentDao.deleteAssumedTicks(id)
                    val kept = paymentDao.forLoan(id).mapNotNull { it.instalment }.toSet()
                    paymentDao.insertAll(saved.assumedPayments(today).filter { it.instalment !in kept })
                }
            }
            paymentDao.deleteTicksAfter(id, saved.tenureMonths)
            targetOutstanding?.let { target ->
                val delta = saved.status(today, paymentDao.forLoan(id)).outstanding - target
                if (abs(delta) >= 1) {
                    paymentDao.insert(
                        LoanPayment(
                            loanId = id, kind = PaymentKind.CORRECTION, paidOn = today, amount = delta,
                            note = "Balance set to ${Fmt.money(target)}",
                        ),
                    )
                }
            }
            id
        }

    /**
     * A real change in rate or EMI from the lender: it applies from now on. Past ticks keep the
     * old EMI and a correction keeps today's balance where it is, so the past isn't rewritten.
     */
    private suspend fun changeTerms(loan: Loan, rate: Double = loan.annualRate, emi: Double = loan.emi, today: LocalDate) {
        val before = loan.status(today, paymentDao.forLoan(loan.id)).outstanding
        paymentDao.freezeTickAmounts(loan.id, loan.emi)
        val updated = loan.copy(annualRate = rate, emi = emi)
        loanDao.upsert(updated)
        val after = updated.status(today, paymentDao.forLoan(loan.id)).outstanding
        if (abs(after - before) >= 1) {
            paymentDao.insert(
                LoanPayment(
                    loanId = loan.id, kind = PaymentKind.CORRECTION, paidOn = today, amount = after - before,
                    note = "Kept the balance when the terms changed",
                ),
            )
        }
    }

    suspend fun deleteLoan(loan: Loan) = db.withTransaction {
        paymentDao.deleteForLoan(loan.id)
        messageDao.unlinkLoan(loan.id)
        loanDao.delete(loan)
    }

    suspend fun setEmiPaid(loanId: Long, instalment: Int, paid: Boolean, today: LocalDate = LocalDate.now()) = db.withTransaction {
        paymentDao.deleteTick(loanId, instalment)
        if (paid) paymentDao.insert(LoanPayment(loanId = loanId, instalment = instalment, paidOn = today))
    }

    suspend fun markOverduePaid(loanId: Long, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val status = loanStatus(loanId, today) ?: return@withTransaction
        paymentDao.insertAll(
            status.overdue.map { LoanPayment(loanId = loanId, instalment = it, paidOn = status.dueDate(it)) },
        )
    }

    suspend fun addPayment(payment: LoanPayment) = paymentDao.insert(payment)
    suspend fun deletePayment(payment: LoanPayment) = paymentDao.delete(payment.id)

    suspend fun saveExpense(expense: Expense) = expenseDao.upsert(expense)
    suspend fun deleteExpense(expense: Expense) = expenseDao.delete(expense)

    suspend fun saveIncome(income: Income) = incomeDao.upsert(income)
    suspend fun deleteIncome(income: Income) = incomeDao.delete(income)

    suspend fun summary(today: LocalDate): FinanceSummary =
        FinanceSummary.build(today, incomeDao.getAll(), loanDao.getAll(), expenseDao.getAll(), paymentDao.getAll())

    suspend fun snapshot(): Snapshot = Snapshot(
        loanDao.getAll(), expenseDao.getAll(), incomeDao.getAll(), paymentDao.getAll(),
        cardDao.getCards(), cardDao.getBills(), cardDao.getPayments(), lentDao.getAll(),
    )

    // --- Credit cards ------------------------------------------------------------------------

    suspend fun saveCard(card: CreditCard): Long = cardDao.upsert(card.withoutCardData())

    suspend fun deleteCard(cardId: Long) = db.withTransaction {
        cardDao.deleteBillsFor(cardId)
        cardDao.deletePaymentsFor(cardId)
        cardDao.deleteCard(cardId)
    }

    suspend fun saveCardBill(bill: CardBill): Long = cardDao.upsertBill(bill)
    suspend fun deleteCardBill(id: Long) = cardDao.deleteBill(id)
    suspend fun addCardPayment(payment: CardPayment): Long = cardDao.insertPayment(payment)
    suspend fun deleteCardPayment(id: Long) = cardDao.deletePayment(id)

    // --- Money lent --------------------------------------------------------------------------

    suspend fun saveLent(lent: LentMoney): Long = lentDao.upsert(lent.copy(person = lent.person.trim().take(80), note = SensitiveText.scrub(lent.note).take(500)))
    suspend fun deleteLent(id: Long) = lentDao.delete(id)

    /**
     * Replaces everything with [snapshot] (a cloud restore). Detected messages refer to the old
     * loans, so they are dropped and the inbox is read again afterwards.
     */
    suspend fun replaceAll(snapshot: Snapshot) = db.withTransaction {
        clearAll()
        snapshot.loans.forEach { loanDao.upsert(it) }
        snapshot.expenses.forEach { expenseDao.upsert(it) }
        snapshot.incomes.forEach { incomeDao.upsert(it) }
        paymentDao.insertAll(snapshot.payments)
        snapshot.cards.forEach { cardDao.upsert(it.withoutCardData()) }
        snapshot.cardBills.forEach { cardDao.upsertBill(it) }
        snapshot.cardPayments.forEach { cardDao.insertPayment(it) }
        snapshot.lent.forEach { lentDao.upsert(it) }
    }

    suspend fun addSampleData() {
        val sample = SampleData.build(LocalDate.now())
        db.withTransaction {
            sample.incomes.forEach { incomeDao.upsert(it) }
            sample.loans.forEach { saveLoan(it) }
            sample.expenses.forEach { expenseDao.upsert(it) }
        }
    }

    suspend fun clearAll() {
        db.withTransaction {
            paymentDao.deleteAll()
            messageDao.deleteAll()
            loanDao.deleteAll()
            expenseDao.deleteAll()
            incomeDao.deleteAll()
            cardDao.deleteAllPayments()
            cardDao.deleteAllBills()
            cardDao.deleteAllCards()
            lentDao.deleteAll()
        }
    }

    // --- Messages ----------------------------------------------------------------------------

    /**
     * Parses, stores and acts on [messages]. Returns how many new financial messages were found.
     *
     * Parsing (the slow part) happens outside any transaction; matching and writing go in small
     * batches so a tick from the UI never waits for a whole inbox scan.
     */
    suspend fun ingest(
        messages: List<IncomingMessage>,
        today: LocalDate = LocalDate.now(),
        /** Collects each stored row, as it ended up after any change it made. */
        added: MutableList<DetectedMessage>? = null,
    ): Int {
        val zone = ZoneId.systemDefault()
        // Full card numbers are masked before anything reads, hashes or stores the text.
        val parsed = messages.map { it.copy(body = SensitiveText.mask(it.body)) }.sortedBy { it.receivedAt }.mapNotNull { m ->
            val date = Instant.ofEpochMilli(m.receivedAt).atZone(zone).toLocalDate()
            MessageParser.parse(m.sender, m.body, date)?.let { Triple(m, date, it) }
        }
        var count = 0
        parsed.chunked(BATCH).forEach { batch ->
            db.withTransaction {
                var loans = loanStatuses(today)
                for ((m, date, raw) in batch) {
                    // The receiver and a later inbox read can stamp the same SMS a day apart.
                    val prints = (-1L..1L).map { fingerprint(m, date.plusDays(it)) }
                    if (messageDao.anyExists(prints)) continue
                    val p = MessageMatcher.refine(raw, date, loans)
                    val decision = MessageMatcher.decide(p, m.body, date, today, loans)
                    val row = p.toRow(m, decision.state, decision.loanId, decision.note, fingerprint(m, date))
                    val id = messageDao.insert(row)
                    if (id == -1L) continue
                    count++
                    val action = decision.action
                    if (action == null) {
                        added?.add(row.copy(id = id))
                        continue
                    }
                    val done = execute(row.copy(id = id), action, today)
                    messageDao.update(done)
                    added?.add(done)
                    loans = loanStatuses(today)
                }
            }
        }
        return count
    }

    /**
     * Masks any full card number in messages stored before masking existed, and re-keys them the
     * way a fresh read of the same SMS would. Returns how many were changed.
     */
    suspend fun maskStoredMessages(zone: ZoneId = ZoneId.systemDefault()): Int = db.withTransaction {
        var changed = 0
        for (row in messageDao.allMessages()) {
            val masked = row.copy(
                body = SensitiveText.mask(row.body),
                merchant = row.merchant?.let(SensitiveText::mask),
                note = SensitiveText.mask(row.note),
            )
            if (masked == row) continue
            val day = Instant.ofEpochMilli(row.receivedAt).atZone(zone).toLocalDate()
            val print = fingerprint(IncomingMessage(row.source, row.sender, masked.body, row.receivedAt), day)
            // Another row already has that key: keep the text masked and the old key.
            if (runCatching { messageDao.update(masked.copy(fingerprint = print)) }.isFailure) messageDao.update(masked)
            changed++
        }
        changed
    }

    private fun fingerprint(m: IncomingMessage, day: LocalDate) =
        "${m.source}|${m.sender.uppercase()}|${m.body.trim().hashCode()}|${day.toEpochDay()}"

    /** User accepted a review item: link it to [loanId] and apply what it implies. */
    suspend fun applyMessage(messageId: Long, loanId: Long, asPrepayment: Boolean = false, today: LocalDate = LocalDate.now()) =
        db.withTransaction {
            val row = messageDao.get(messageId) ?: return@withTransaction
            val status = loanStatus(loanId, today) ?: return@withTransaction
            val date = row.receivedOn()
            val action = if (asPrepayment && row.amount != null) {
                LoanAction.Prepay(loanId, row.amount, date)
            } else {
                MessageMatcher.actionFor(row.parsed(), date, status, today, forced = true)
            }
            val linked = row.copy(loanId = loanId)
            messageDao.update(
                if (action == null) linked.copy(state = ReviewState.INFO, note = "Nothing to change on ${status.loan.name}")
                else execute(linked, action, today),
            )
            // Learn the loan account number so the next message from this loan matches on its own.
            val tail = row.accountTail
            val loan = loanDao.get(loanId)
            if (loan != null && loan.accountTail.isBlank() && tail != null) {
                loanDao.upsert(loan.copy(accountTail = tail))
            }
        }

    /**
     * Undoes the SMS-driven tick changes and forgets those messages, so the inbox can be read
     * again with improved rules. Email rows, and anything the user applied or dismissed by
     * hand, are kept: email can't be re-read, and the kept rows stop duplicates on the re-read.
     */
    /**
     * Spends saved before the parser learned a bank's format have no shop name. Read the saved
     * text again with today's rules and fill in the name, and the category if it was Other.
     * Nothing else about the row changes.
     */
    suspend fun backfillMerchants(): Int = db.withTransaction {
        val zone = ZoneId.systemDefault()
        var filled = 0
        for (m in messageDao.spendsWithoutMerchant()) {
            val date = Instant.ofEpochMilli(m.receivedAt).atZone(zone).toLocalDate()
            val p = MessageParser.parse(m.sender, m.body, date) ?: continue
            val name = p.merchant ?: continue
            val category = if (m.category == null || m.category == ExpenseCategory.OTHER) p.category ?: m.category else m.category
            messageDao.update(m.copy(merchant = name, category = category))
            filled++
        }
        filled
    }

    suspend fun forgetSmsMessages(today: LocalDate = LocalDate.now()) = db.withTransaction {
        val rows = messageDao.forgettableSms()
        rows.filter { it.state == ReviewState.APPLIED }.forEach { undo(it, today) }
        messageDao.deleteIds(rows.map { it.id })
    }

    suspend fun dismissMessage(messageId: Long) {
        val row = messageDao.get(messageId) ?: return
        messageDao.update(row.copy(state = ReviewState.DISMISSED))
    }

    /** Reverses what applying a message did, and puts it back up for review. */
    suspend fun undoMessage(messageId: Long, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val row = messageDao.get(messageId) ?: return@withTransaction
        undo(row, today)
        messageDao.update(
            row.copy(state = ReviewState.NEW, paymentId = null, appliedAction = null, removedPayment = null, note = "Undone"),
        )
    }

    private suspend fun undo(row: DetectedMessage, today: LocalDate) {
        val paymentId = row.paymentId
        when (row.appliedAction) {
            AppliedAction.TICKED, AppliedAction.CORRECTED, AppliedAction.PREPAID -> paymentId?.let { paymentDao.delete(it) }
            AppliedAction.CONFIRMED -> {
                val payment = paymentId?.let { paymentDao.get(it) } ?: return
                val status = loanStatus(payment.loanId, today)
                val due = payment.instalment?.let { k -> status?.dueDate(k) } ?: payment.paidOn
                paymentDao.update(payment.copy(source = PaymentSource.AUTO, amount = null, paidOn = due, note = ""))
            }
            AppliedAction.UNTICKED -> {
                val removed = row.removedPayment?.let(::decodePayment) ?: return
                val ticked = paymentDao.forLoan(removed.loanId).any { it.instalment == removed.instalment && it.kind == PaymentKind.EMI }
                if (!ticked) paymentDao.insert(removed.copy(id = 0))
            }
            AppliedAction.LOAN_UPDATED, null -> Unit
        }
    }

    private suspend fun execute(row: DetectedMessage, action: LoanAction, today: LocalDate): DetectedMessage {
        val source = if (row.source == MessageSource.EMAIL) PaymentSource.EMAIL else PaymentSource.SMS
        val note = "From ${row.source.label.lowercase()} · ${row.sender}"
        val status = loanStatus(action.loanId, today)
        val applied = row.copy(
            loanId = action.loanId,
            state = ReviewState.APPLIED,
            note = status?.let { MessageMatcher.describe(action, it) } ?: row.note,
        )
        return when (action) {
            is LoanAction.Tick -> {
                paymentDao.deleteTick(action.loanId, action.instalment)
                val id = paymentDao.insert(
                    LoanPayment(
                        loanId = action.loanId, instalment = action.instalment, paidOn = action.date,
                        amount = action.amount, source = source, note = note,
                    ),
                )
                applied.copy(paymentId = id, instalment = action.instalment, appliedAction = AppliedAction.TICKED)
            }
            is LoanAction.Confirm -> {
                paymentDao.update(action.payment.copy(source = source, amount = action.amount, paidOn = action.date, note = note))
                applied.copy(paymentId = action.payment.id, instalment = action.payment.instalment, appliedAction = AppliedAction.CONFIRMED)
            }
            is LoanAction.Untick -> {
                paymentDao.delete(action.payment.id)
                applied.copy(
                    instalment = action.payment.instalment,
                    appliedAction = AppliedAction.UNTICKED,
                    removedPayment = encodePayment(action.payment),
                )
            }
            is LoanAction.Correct -> {
                val id = paymentDao.insert(
                    LoanPayment(
                        loanId = action.loanId, kind = PaymentKind.CORRECTION, paidOn = action.date,
                        amount = action.delta, source = source, note = "Lender quoted ${Fmt.money(action.target)}",
                    ),
                )
                applied.copy(paymentId = id, appliedAction = AppliedAction.CORRECTED)
            }
            is LoanAction.Prepay -> {
                val id = paymentDao.insert(
                    LoanPayment(
                        loanId = action.loanId, kind = PaymentKind.PREPAYMENT, paidOn = action.date,
                        amount = action.amount, source = source, note = note,
                    ),
                )
                applied.copy(paymentId = id, appliedAction = AppliedAction.PREPAID)
            }
            is LoanAction.UpdateRate -> {
                status?.let { changeTerms(it.loan, rate = action.rate, today = today) }
                applied.copy(appliedAction = AppliedAction.LOAN_UPDATED)
            }
        }
    }

    private suspend fun loanStatuses(today: LocalDate): List<LoanStatus> {
        val byLoan = paymentDao.getAll().groupBy { it.loanId }
        return loanDao.getAll().map { it.status(today, byLoan[it.id].orEmpty()) }
    }

    private suspend fun loanStatus(loanId: Long, today: LocalDate): LoanStatus? =
        loanDao.get(loanId)?.status(today, paymentDao.forLoan(loanId))

    private companion object {
        const val BATCH = 150
    }
}

// A removed tick is kept on the message row as "loanId;instalment;source;amount;paidOn;note".
private fun encodePayment(p: LoanPayment) =
    listOf(p.loanId, p.instalment ?: "", p.source.name, p.amount ?: "", p.paidOn.toEpochDay(), p.note.replace(";", ",")).joinToString(";")

private fun decodePayment(s: String): LoanPayment? = runCatching {
    val f = s.split(";", limit = 6)
    LoanPayment(
        loanId = f[0].toLong(), instalment = f[1].toIntOrNull(), source = PaymentSource.valueOf(f[2]),
        amount = f[3].toDoubleOrNull(), paidOn = LocalDate.ofEpochDay(f[4].toLong()), note = f[5],
    )
}.getOrNull()
