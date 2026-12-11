package com.loanly.app.cloud

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.loanly.app.data.CardBill
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.data.Expense
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.Frequency
import com.loanly.app.data.Income
import com.loanly.app.data.IncomeType
import com.loanly.app.data.LentMoney
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.data.LoanType
import com.loanly.app.data.LoanlyRepository
import com.loanly.app.data.PaymentKind
import com.loanly.app.data.PaymentSource
import com.loanly.app.data.SettingsStore
import com.loanly.app.data.Snapshot
import com.loanly.app.scan.SensitiveText
import com.loanly.app.scan.withoutCardData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

data class SyncState(
    val syncing: Boolean = false,
    val error: String? = null,
    /** Both this phone and the account hold data; the user must pick which to keep. */
    val conflict: Boolean = false,
)

/**
 * Keeps the signed-in user's loans, EMI ticks, expenses and incomes in Firestore under
 * `users/{uid}`. One phone at a time is the model: the last change wins. SMS and email
 * text never leave the device; only what the user tracks is synced.
 */
@OptIn(FlowPreview::class)
class CloudSync(
    private val repo: LoanlyRepository,
    private val settings: SettingsStore,
    private val accounts: AccountManager,
    private val scope: CoroutineScope,
    /** Called after cloud data replaced the local copy, so SMS can be matched again. */
    private val onRestored: suspend () -> Unit,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /** Set while a download rewrites the database, so it doesn't bounce straight back up. */
    @Volatile private var restoring = false

    private val db: FirebaseFirestore? get() = if (accounts.available) FirebaseFirestore.getInstance() else null

    /** Uploads a few seconds after the user stops changing things. */
    fun startAutoSync() {
        scope.launch {
            combine(
                combine(repo.loans, repo.expenses, repo.incomes, repo.payments) { _, _, _, _ -> },
                combine(repo.cards, repo.cardBills, repo.cardPayments, repo.lent) { _, _, _, _ -> },
            ) { _, _ -> }
                .drop(1)
                .debounce(4_000)
                .collect {
                    val uid = accounts.currentUid() ?: return@collect
                    if (!restoring && !_state.value.conflict && settings.settings.first().autoSync) upload(uid)
                }
        }
    }

    /** First sync after signing in: decide which side's data to keep. */
    suspend fun onSignedIn(uid: String) {
        val remote = runCatching { userDoc(uid)?.get()?.await() }.getOrNull()
        val remoteHasData = remote?.exists() == true && (remote.getLong("count") ?: 0) > 0
        val localHasData = !repo.snapshot().isEmpty
        when {
            remoteHasData && localHasData -> _state.update { it.copy(conflict = true) }
            remoteHasData -> download(uid)
            localHasData -> upload(uid)
        }
    }

    /** Resolves a [SyncState.conflict]: keep this phone's data or the account's. */
    suspend fun resolveConflict(uid: String, keepCloud: Boolean) {
        _state.update { it.copy(conflict = false) }
        if (keepCloud) download(uid) else upload(uid)
    }

    suspend fun syncNow(uid: String) = upload(uid)

    /** On app start: take the account's data if another phone saved it after our last sync. */
    suspend fun pullIfNewer(uid: String) {
        if (_state.value.conflict) return
        val doc = runCatching { userDoc(uid)?.get()?.await() }.getOrNull() ?: return
        if (!doc.exists() || doc.getString("device") == settings.deviceId().clean(100)) return
        val savedAt = doc.getTimestamp("updatedAt")?.toDate()?.time ?: return
        if (savedAt > settings.settings.first().lastSyncAt) download(uid)
    }

    suspend fun upload(uid: String) = run {
        val root = userDoc(uid) ?: error("Cloud sync isn't set up in this build")
        val snap = repo.snapshot()
        replace(root.collection("loans"), snap.loans.associate { it.id.toString() to it.toMap() })
        replace(root.collection("expenses"), snap.expenses.associate { it.id.toString() to it.toMap() })
        replace(root.collection("incomes"), snap.incomes.associate { it.id.toString() to it.toMap() })
        replace(root.collection("payments"), snap.payments.associate { it.id.toString() to it.toMap() })
        replace(root.collection("cards"), snap.cards.associate { it.id.toString() to it.toMap() })
        replace(root.collection("cardBills"), snap.cardBills.associate { it.id.toString() to it.toMap() })
        replace(root.collection("cardPayments"), snap.cardPayments.associate { it.id.toString() to it.toMap() })
        replace(root.collection("lent"), snap.lent.associate { it.id.toString() to it.toMap() })
        root.set(
            mapOf(
                "updatedAt" to FieldValue.serverTimestamp(), "count" to snap.size, "schema" to SCHEMA,
                "device" to settings.deviceId().clean(100),
            ),
            SetOptions.merge(),
        ).await()
    }

    suspend fun download(uid: String) = run {
        val root = userDoc(uid) ?: error("Cloud sync isn't set up in this build")
        val snap = Snapshot(
            loans = root.collection("loans").get().await().documents.mapNotNull { it.toLoan() },
            expenses = root.collection("expenses").get().await().documents.mapNotNull { it.toExpense() },
            incomes = root.collection("incomes").get().await().documents.mapNotNull { it.toIncome() },
            payments = root.collection("payments").get().await().documents.mapNotNull { it.toPayment() },
            cards = root.collection("cards").get().await().documents.mapNotNull { it.toCard() },
            cardBills = root.collection("cardBills").get().await().documents.mapNotNull { it.toCardBill() },
            cardPayments = root.collection("cardPayments").get().await().documents.mapNotNull { it.toCardPayment() },
            lent = root.collection("lent").get().await().documents.mapNotNull { it.toLent() },
        )
        restoring = true
        try {
            repo.replaceAll(snap)
        } finally {
            restoring = false
        }
        onRestored()
    }

    /** Removes everything stored for [uid]; used before deleting the account. */
    suspend fun deleteRemote(uid: String) = run {
        val root = userDoc(uid) ?: return@run
        listOf("loans", "expenses", "incomes", "payments", "cards", "cardBills", "cardPayments", "lent").forEach { replace(root.collection(it), emptyMap()) }
        root.delete().await()
    }

    private suspend fun run(block: suspend () -> Unit) = mutex.withLock {
        _state.update { it.copy(syncing = true, error = null) }
        try {
            block()
            settings.setLastSyncAt(System.currentTimeMillis())
            _state.update { it.copy(syncing = false) }
        } catch (e: Exception) {
            _state.update { it.copy(syncing = false, error = e.message ?: "Sync failed") }
        }
    }

    private fun userDoc(uid: String) = db?.collection("users")?.document(uid)

    /** Makes [collection] hold exactly [docs], in batches under Firestore's 500-write limit. */
    private suspend fun replace(collection: CollectionReference, docs: Map<String, Map<String, Any?>>) {
        val firestore = collection.firestore
        val stale = collection.get().await().documents.map { it.id }.filter { it !in docs }
        val writes = docs.map { (id, data) -> { b: com.google.firebase.firestore.WriteBatch -> b.set(collection.document(id), data) } } +
            stale.map { id -> { b: com.google.firebase.firestore.WriteBatch -> b.delete(collection.document(id)) } }
        writes.chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { it(batch) }
            batch.commit().await()
        }
    }

    private companion object {
        const val SCHEMA = 1
    }
}

// --- Mapping ---------------------------------------------------------------------------------
// Plain maps instead of reflection, so R8 can shrink the entities freely.

/*
 * Text is cleaned before upload, the same way firestore.rules checks it: no run of 13 or more
 * digits (a card number, or anything that looks like one) and no longer than the rules allow.
 * The copy on the phone keeps what the user typed.
 */
private fun String.clean(max: Int) = SensitiveText.scrub(this).take(max)

private fun Loan.toMap() = mapOf(
    "name" to name.clean(120), "lender" to lender.clean(120), "type" to type.name, "principal" to principal, "annualRate" to annualRate,
    "emi" to emi, "tenureMonths" to tenureMonths, "startDate" to startDate.toEpochDay(), "dueDay" to dueDay,
    "notes" to notes.clean(2000), "accountTail" to accountTail.clean(8), "goldGrams" to goldGrams, "goldKarat" to goldKarat,
)

private fun Expense.toMap() = mapOf(
    "name" to name.clean(120), "category" to category.name, "kind" to kind.name, "amount" to amount, "frequency" to frequency.name,
    "dueDay" to dueDay, "startDate" to startDate.toEpochDay(), "tenureMonths" to tenureMonths, "autoDebit" to autoDebit,
    "notes" to notes.clean(2000),
)

private fun Income.toMap() = mapOf(
    "source" to source.clean(120), "type" to type.name, "amount" to amount, "creditDay" to creditDay, "notes" to notes.clean(2000),
)

private fun LoanPayment.toMap() = mapOf(
    "loanId" to loanId, "kind" to kind.name, "instalment" to instalment, "paidOn" to paidOn.toEpochDay(),
    "amount" to amount, "source" to source.name, "note" to note.clean(500),
)

private fun DocumentSnapshot.id() = id.toLongOrNull()
private fun DocumentSnapshot.dbl(key: String) = (get(key) as? Number)?.toDouble()
private fun DocumentSnapshot.int(key: String) = (get(key) as? Number)?.toInt()
private fun DocumentSnapshot.date(key: String) = (get(key) as? Number)?.toLong()?.let(LocalDate::ofEpochDay)
private fun DocumentSnapshot.str(key: String) = getString(key).orEmpty()
private inline fun <reified E : Enum<E>> DocumentSnapshot.enum(key: String, fallback: E): E =
    getString(key)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: fallback

private fun DocumentSnapshot.toLoan(): Loan? = runCatching {
    Loan(
        id = id()!!, name = str("name"), lender = str("lender"), type = enum("type", LoanType.OTHER),
        principal = dbl("principal")!!, annualRate = dbl("annualRate")!!, emi = dbl("emi")!!,
        tenureMonths = int("tenureMonths")!!, startDate = date("startDate")!!, dueDay = int("dueDay")!!,
        notes = str("notes"), accountTail = str("accountTail"), goldGrams = dbl("goldGrams"), goldKarat = int("goldKarat"),
    )
}.getOrNull()

private fun DocumentSnapshot.toExpense(): Expense? = runCatching {
    val category = enum("category", ExpenseCategory.OTHER)
    Expense(
        id = id()!!, name = str("name"), category = category, kind = enum("kind", category.defaultKind),
        amount = dbl("amount")!!, frequency = enum("frequency", Frequency.MONTHLY), dueDay = int("dueDay")!!,
        startDate = date("startDate")!!, tenureMonths = int("tenureMonths"), autoDebit = getBoolean("autoDebit") == true,
        notes = str("notes"),
    )
}.getOrNull()

private fun DocumentSnapshot.toIncome(): Income? = runCatching {
    Income(
        id = id()!!, source = str("source"), type = enum("type", IncomeType.OTHER), amount = dbl("amount")!!,
        creditDay = int("creditDay") ?: 1, notes = str("notes"),
    )
}.getOrNull()

private fun DocumentSnapshot.toPayment(): LoanPayment? = runCatching {
    LoanPayment(
        id = id()!!, loanId = (get("loanId") as Number).toLong(), kind = enum("kind", PaymentKind.EMI),
        instalment = int("instalment"), paidOn = date("paidOn")!!, amount = dbl("amount"),
        source = enum("source", PaymentSource.MANUAL), note = str("note"),
    )
}.getOrNull()

private fun CreditCard.toMap() = withoutCardData().run { mapOf(
    "issuer" to issuer, "name" to name, "last4" to last4, "network" to network.name, "creditLimit" to creditLimit,
    "statementDay" to statementDay, "dueDay" to dueDay, "design" to design, "notes" to notes,
    "annualFee" to annualFee, "feeWaiverSpend" to feeWaiverSpend, "feeMonth" to feeMonth,
) }

private fun CardBill.toMap() = mapOf(
    "cardId" to cardId, "dueDate" to dueDate.toEpochDay(), "totalDue" to totalDue, "minDue" to minDue,
    "statementDate" to statementDate?.toEpochDay(),
)

private fun CardPayment.toMap() = mapOf("cardId" to cardId, "paidOn" to paidOn.toEpochDay(), "amount" to amount, "note" to note.clean(500))

private fun DocumentSnapshot.toCard(): CreditCard? = runCatching {
    CreditCard(
        id = id()!!, issuer = str("issuer"), name = str("name"), last4 = str("last4"),
        network = enum("network", CardNetwork.OTHER), creditLimit = dbl("creditLimit"),
        statementDay = int("statementDay"), dueDay = int("dueDay"), design = str("design"), notes = str("notes"),
        annualFee = dbl("annualFee"), feeWaiverSpend = dbl("feeWaiverSpend"), feeMonth = int("feeMonth"),
    )
}.getOrNull()

private fun DocumentSnapshot.toCardBill(): CardBill? = runCatching {
    CardBill(
        id = id()!!, cardId = (get("cardId") as Number).toLong(), dueDate = date("dueDate")!!, totalDue = dbl("totalDue")!!,
        minDue = dbl("minDue"), statementDate = date("statementDate"),
    )
}.getOrNull()

private fun DocumentSnapshot.toCardPayment(): CardPayment? = runCatching {
    CardPayment(id = id()!!, cardId = (get("cardId") as Number).toLong(), paidOn = date("paidOn")!!, amount = dbl("amount")!!, note = str("note"))
}.getOrNull()

private fun LentMoney.toMap() = mapOf(
    "person" to person.clean(80), "amount" to amount, "lentOn" to lentOn.toEpochDay(), "dueOn" to dueOn?.toEpochDay(),
    "returned" to returned, "closedOn" to closedOn?.toEpochDay(), "note" to note.clean(500),
)

private fun DocumentSnapshot.toLent(): LentMoney? = runCatching {
    LentMoney(
        id = id()!!, person = str("person"), amount = dbl("amount")!!, lentOn = date("lentOn")!!, dueOn = date("dueOn"),
        returned = dbl("returned") ?: 0.0, closedOn = date("closedOn"), note = str("note"),
    )
}.getOrNull()
