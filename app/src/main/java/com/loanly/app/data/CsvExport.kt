package com.loanly.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.loanly.app.domain.FinanceSummary
import java.io.File
import java.time.LocalDate

/** Writes loans, EMI payments, expenses and incomes as CSV files and opens the share sheet. */
object CsvExport {
    fun share(context: Context, summary: FinanceSummary) {
        val dir = File(context.cacheDir, "export").apply {
            deleteRecursively()
            mkdirs()
        }
        val stamp = LocalDate.now()
        val files = listOf(
            write(dir, "loans-$stamp.csv", loans(summary)),
            write(dir, "emi-payments-$stamp.csv", payments(summary)),
            write(dir, "expenses-$stamp.csv", expenses(summary)),
            write(dir, "incomes-$stamp.csv", incomes(summary)),
        )
        val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/csv"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "EMI Track export $stamp")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export data").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun write(dir: File, name: String, rows: List<List<Any?>>) =
        File(dir, name).apply { writeText(rows.joinToString("\n") { row -> row.joinToString(",", transform = ::cell) }) }

    private fun cell(value: Any?): String {
        val s = value?.toString().orEmpty()
        return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun loans(s: FinanceSummary) = listOf(
        listOf("Name", "Lender", "Type", "Principal", "Rate %", "EMI", "Tenure (months)", "Start date", "EMI day",
            "EMIs paid", "Overdue EMIs", "Outstanding", "Interest left", "Closes"),
    ) + s.loans.map { l ->
        listOf(l.loan.name, l.loan.lender, l.loan.type.label, l.loan.principal, l.loan.annualRate, l.loan.emi,
            l.loan.tenureMonths, l.loan.startDate, l.loan.dueDay, l.emisPaid, l.overdue.size, round(l.outstanding),
            round(l.remainingInterest), l.closureDate)
    }

    private fun payments(s: FinanceSummary) = listOf(
        listOf("Loan", "Kind", "EMI no.", "Due date", "Paid on", "Amount", "Source", "Note"),
    ) + s.loans.flatMap { l ->
        l.payments.sortedWith(compareBy({ it.paidOn }, { it.instalment ?: 0 })).map { p ->
            listOf(l.loan.name, p.kind.label, p.instalment, p.instalment?.let(l::dueDate), p.paidOn, round(l.amountOf(p)), p.source.label, p.note)
        }
    }

    private fun expenses(s: FinanceSummary) = listOf(
        listOf("Name", "Category", "Type", "Amount", "Frequency", "Due day", "Start date", "Tenure (months)", "Auto-debit", "Monthly equivalent"),
    ) + s.expenses.map { e ->
        listOf(e.expense.name, e.expense.category.label, e.expense.kind.label, e.expense.amount, e.expense.frequency.label,
            e.expense.dueDay, e.expense.startDate, e.expense.tenureMonths, e.expense.autoDebit, round(e.monthly))
    }

    private fun incomes(s: FinanceSummary) = listOf(listOf("Source", "Type", "Monthly amount", "Credit day")) +
        s.incomes.map { listOf(it.source, it.type.label, it.amount, it.creditDay) }

    private fun round(v: Double) = Math.round(v * 100) / 100.0
}
