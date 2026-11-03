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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val offerCount: StateFlow<Int> = repo.offerCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val scanState = scanner.state

    fun saveLoan(loan: Loan, targetOutstanding: Double?) = write { repo.saveLoan(loan, targetOutstanding) }
    fun deleteLoan(loan: Loan) = write { repo.deleteLoan(loan) }
    fun setEmiPaid(loanId: Long, instalment: Int, paid: Boolean) = write { repo.setEmiPaid(loanId, instalment, paid) }
    fun markOverduePaid(loanId: Long) = write { repo.markOverduePaid(loanId) }
    fun addPayment(payment: LoanPayment) = write { repo.addPayment(payment) }
    fun deletePayment(payment: LoanPayment) = write { repo.deletePayment(payment) }
    fun saveExpense(expense: Expense) = write { repo.saveExpense(expense) }
    fun deleteExpense(expense: Expense) = write { repo.deleteExpense(expense) }
    fun saveIncome(income: Income) = write { repo.saveIncome(income) }
    fun deleteIncome(income: Income) = write { repo.deleteIncome(income) }
    fun loadSampleData() = write { repo.addSampleData() }

    /** Clears everything with no scan in flight, then reads SMS from scratch next time. */
    fun clearAll() = write { scanner.exclusive(resetPosition = true) { repo.clearAll() } }

    fun scanMessages() = write { scanner.scan() }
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
