package com.loanly.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.loanly.app.AppContainer
import com.loanly.app.LoanlyApp
import com.loanly.app.data.DetectedMessage
import com.loanly.app.data.Expense
import com.loanly.app.data.Income
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.CardTracker
import com.loanly.app.domain.CardsOverview
import com.loanly.app.data.CardBill
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.metrics.Metrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Loans, expenses, incomes and detected messages. */
class MainViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.repository
    private val scanner = c.scanner

    /** null while the database is loading. */
    val summary: StateFlow<FinanceSummary?> =
        combine(repo.loans, repo.expenses, repo.incomes, repo.payments) { loans, expenses, incomes, payments ->
            FinanceSummary.build(LocalDate.now(), incomes, loans, expenses, payments)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<DetectedMessage>> =
        repo.messages.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Each card's bill, payments and spends, from SMS and what the user entered. null while loading. */
    val cards: StateFlow<CardsOverview?> =
        combine(repo.cards, repo.cardBills, repo.cardPayments, repo.messages) { cards, bills, payments, messages ->
            CardTracker.overview(cards, bills, payments, messages, LocalDate.now())
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveCard(card: CreditCard, then: (Long) -> Unit = {}) = viewModelScope.launch {
        val id = repo.saveCard(card)
        then(if (card.id != 0L) card.id else id)
    }
    fun deleteCard(id: Long) = write { repo.deleteCard(id) }
    fun saveCardBill(bill: CardBill) = write { repo.saveCardBill(bill) }
    fun deleteCardBill(id: Long) = write { repo.deleteCardBill(id) }
    fun addCardPayment(payment: CardPayment) = write { repo.addCardPayment(payment) }
    fun deleteCardPayment(id: Long) = write { repo.deleteCardPayment(id) }

    val offerCount: StateFlow<Int> = repo.offerCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val scanState = scanner.state

    fun saveLoan(loan: Loan, targetOutstanding: Double?) = write {
        repo.saveLoan(loan, targetOutstanding)
        Metrics.event(Metrics.LOAN_SAVED) { putString("type", loan.type.name.lowercase()) }
    }
    fun deleteLoan(loan: Loan) = write { repo.deleteLoan(loan) }
    fun setEmiPaid(loanId: Long, instalment: Int, paid: Boolean) = write {
        repo.setEmiPaid(loanId, instalment, paid)
        if (paid) Metrics.event(Metrics.EMI_TICKED)
    }
    fun markOverduePaid(loanId: Long) = write { repo.markOverduePaid(loanId) }
    fun addPayment(payment: LoanPayment) = write { repo.addPayment(payment) }
    fun deletePayment(payment: LoanPayment) = write { repo.deletePayment(payment) }
    fun saveExpense(expense: Expense) = write {
        repo.saveExpense(expense)
        Metrics.event(Metrics.EXPENSE_SAVED)
    }
    fun deleteExpense(expense: Expense) = write { repo.deleteExpense(expense) }
    fun saveIncome(income: Income) = write {
        repo.saveIncome(income)
        Metrics.event(Metrics.INCOME_SAVED)
    }
    fun deleteIncome(income: Income) = write { repo.deleteIncome(income) }
    fun loadSampleData() = write {
        repo.addSampleData()
        Metrics.event(Metrics.SAMPLE_LOADED)
    }

    /** Clears everything with no scan in flight, then reads SMS from scratch next time. */
    fun clearAll() = write { scanner.exclusive(resetPosition = true) { repo.clearAll() } }

    fun scanMessages() = write {
        scanner.scan()
        // The app is on screen now, which Gemini Nano needs.
        runCatching { c.learner.learn(repo.messages.first()) }
    }
    fun rescanMessages() = write { scanner.rescan() }

    /** Permissions can change in system settings; scan as soon as SMS access appears. */
    fun refreshAccess() {
        if (scanner.refreshAccess()) scanMessages()
    }

    fun acceptTrackingDisclosure() = write { c.settings.acceptTrackingDisclosure() }
    fun applyMessage(id: Long, loanId: Long, asPrepayment: Boolean = false) = write { repo.applyMessage(id, loanId, asPrepayment) }
    fun dismissMessage(id: Long) = write { repo.dismissMessage(id) }
    fun undoMessage(id: Long) = write { repo.undoMessage(id) }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as LoanlyApp
                MainViewModel(app.container)
            }
        }
    }
}
