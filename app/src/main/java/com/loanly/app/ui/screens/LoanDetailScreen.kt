@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.data.LoanType
import com.loanly.app.data.PaymentKind
import com.loanly.app.data.PaymentSource
import com.loanly.app.domain.BounceGuardReport
import com.loanly.app.domain.ClosurePlan
import com.loanly.app.domain.ClosureStep
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.GoldCheck
import com.loanly.app.domain.LoanMath
import com.loanly.app.domain.LoanStatus
import com.loanly.app.domain.TenureCreep
import com.loanly.app.ui.components.*
import com.loanly.app.ui.components.BrandOrIcon
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun LoanDetailScreen(
    summary: FinanceSummary?,
    loanId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (Loan) -> Unit,
    onTick: (instalment: Int, paid: Boolean) -> Unit,
    onMarkOverduePaid: () -> Unit,
    onAddPayment: (LoanPayment) -> Unit,
    onDeletePayment: (LoanPayment) -> Unit,
    guard: BounceGuardReport? = null,
    onChooseAccount: (Long, String?) -> Unit = { _, _ -> },
    onOpenGuard: () -> Unit = {},
    creep: TenureCreep? = null,
    closure: ClosurePlan? = null,
    onClosureStep: (ClosureStep, Boolean) -> Unit = { _, _ -> },
    gold: GoldCheck? = null,
    onRetryGold: () -> Unit = {},
) {
    val status = summary?.loans?.firstOrNull { it.loan.id == loanId }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingPayment by remember { mutableStateOf(false) }

    LoanlyScaffold(
        title = status?.loan?.name ?: "Loan",
        onBack = onBack,
        actions = {
            if (status != null) {
                IconButton(onClick = onEdit) { Icon(Lucide.Pencil, contentDescription = "Edit loan") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete loan") }
            }
        },
    ) { padding ->
        when {
            summary == null -> LoadingBox(padding)
            status == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(Lucide.SearchX, "Loan not found", "It may have been deleted.")
            }
            else -> LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { LoanHeader(status) }
                // A closed loan's loose ends come first; a stretched tenure right after the totals.
                if (closure != null && closure.closed) item { ClosureChecklist(closure, summary.today, onClosureStep) }
                if (creep != null) item { TenureCreepTile(creep) }
                if (status.isActive && status.loan.type == LoanType.GOLD) {
                    item { GoldTile(gold, missingWeight = (status.loan.goldGrams ?: 0.0) <= 0, onEdit = onEdit, onRetry = onRetryGold) }
                }
                if (guard != null && status.isActive) item { PaysFromTile(guard, status.loan.id, onChooseAccount) }
                item { EmiTracker(status, summary.today, onTick, onMarkOverduePaid) }
                item { LoanFacts(status) }
                item { ExtraPayments(status, onAdd = { addingPayment = true }, onDelete = onDeletePayment) }
                if (closure != null && !closure.closed) item { ClosureChecklist(closure, summary.today, onClosureStep) }
                if (status.isActive && status.monthsToClose != null) {
                    item { QuickWins(status) }
                    item { PrepaymentSimulator(status) }
                    item { YearlySchedule(status) }
                }
            }
        }
    }

    if (addingPayment && status != null) {
        AddPaymentDialog(
            status,
            onDismiss = { addingPayment = false },
            onSave = {
                addingPayment = false
                onAddPayment(it)
            },
        )
    }

    if (confirmDelete && status != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${status.loan.name}?") },
            text = { Text("This loan and its details will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(status.loan)
                }) { Text("Delete", color = Semantic.Bad) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LoanHeader(s: LoanStatus) {
    val loan = s.loan
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        val onColor = MaterialTheme.colorScheme.onPrimaryContainer
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(loan.lender, loan.name), loan.type.icon, onColor.copy(alpha = 0.12f), size = 40.dp, tint = onColor)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(loan.type.label, style = MaterialTheme.typography.labelMedium, color = onColor)
                if (loan.lender.isNotBlank()) {
                    Text(loan.lender, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = onColor)
                }
            }
        }
        Text(if (s.isClosed) "Fully repaid" else "Outstanding", style = MaterialTheme.typography.labelMedium, color = onColor)
        Text(Fmt.money(s.outstanding), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = onColor)
        ThinProgress(s.repaidFraction, MaterialTheme.colorScheme.primary)
        Text(
            "${Fmt.pct(s.repaidFraction.toDouble())} of ${Fmt.compact(loan.principal)} principal repaid",
            style = MaterialTheme.typography.bodySmall,
            color = onColor,
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            StatTile("EMI", Fmt.money(loan.emi), Modifier.weight(1f))
            StatTile("Rate", Fmt.rate(loan.annualRate), Modifier.weight(1f))
            StatTile(
                "Closes",
                s.closureDate?.let(Fmt::monthYear) ?: "Never",
                Modifier.weight(1f),
                valueColor = if (s.closureDate == null) Semantic.Bad else Color.Unspecified,
            )
        }
    }
}

@Composable
private fun LoanFacts(s: LoanStatus) {
    val loan = s.loan
    AppCard {
        CardTitle("Loan details")
        LabelValue("Loan amount", Fmt.money(loan.principal))
        LabelValue("Start date", Fmt.date(loan.startDate))
        LabelValue("First EMI", Fmt.date(s.firstEmiDate))
        LabelValue("EMI due on", "${Fmt.ordinal(loan.dueDay)} of every month")
        s.nextDueDate?.let { LabelValue("Next EMI", Fmt.date(it), MaterialTheme.colorScheme.primary) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        LabelValue("Tenure", "${loan.tenureMonths} months (${Fmt.duration(loan.tenureMonths)})")
        LabelValue("EMIs paid", "${s.emisPaid}")
        LabelValue("Remaining tenure", "${s.remainingTenure} months (${Fmt.duration(s.remainingTenure)})")
        s.monthsToClose?.let { months ->
            if (months != s.remainingTenure && s.isActive) {
                LabelValue("Closes at current pace in", Fmt.duration(months), MaterialTheme.colorScheme.primary)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        LabelValue("Interest paid so far (est.)", Fmt.money(s.interestPaid))
        LabelValue("Interest still to pay", Fmt.money(s.remainingInterest), Semantic.Bad)
        LabelValue("Total interest over loan life", Fmt.money(s.lifetimeInterest))
        LabelValue("Total cost (principal + interest)", Fmt.money(loan.principal + s.lifetimeInterest), emphasize = true)
        if (s.isActive) {
            LabelValue("Interest this month", Fmt.money(s.monthlyInterestNow))
            val principalShare = ((loan.emi - s.monthlyInterestNow) / loan.emi).coerceIn(0.0, 1.0)
            Text(
                "Of this month's EMI, ${Fmt.pct(principalShare)} reduces your principal and ${Fmt.pct(1 - principalShare)} is interest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (s.payments.any { it.kind == PaymentKind.CORRECTION }) {
            Text(
                "Outstanding includes balance corrections from you or your lender's messages.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loan.notes.isNotBlank()) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(loan.notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Tick list of EMIs. By default it shows overdue EMIs and the ones around today. */
@Composable
private fun EmiTracker(s: LoanStatus, today: LocalDate, onTick: (Int, Boolean) -> Unit, onMarkOverduePaid: () -> Unit) {
    val tenure = s.loan.tenureMonths
    var showAll by rememberSaveable { mutableStateOf(false) }
    // EMIs can be ticked up to the next one falling due; later ones are not payable yet.
    val lastTickable = maxOf(s.dueCount + 1, s.ticks.keys.maxOrNull() ?: 0).coerceAtMost(tenure)
    val rows = if (showAll) {
        (1..tenure).toList()
    } else {
        (s.overdue + ((s.dueCount - 2).coerceAtLeast(1)..(s.dueCount + 3).coerceAtMost(tenure))).distinct().sorted()
    }

    AppCard {
        CardTitle("EMI payments", "${s.emisPaid} of $tenure paid · tick each EMI when it's paid")
        if (s.overdue.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(14.dp), color = Semantic.Bad.copy(alpha = 0.1f)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Lucide.TriangleAlert, contentDescription = null, tint = Semantic.Bad, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    val n = s.overdue.size
                    Text(
                        Fmt.overdueEmis(n, s.loan.emi),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Semantic.Bad,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onMarkOverduePaid) { Text("Mark paid") }
                }
            }
        }
        rows.forEach { k ->
            InstalmentRow(s, k, today, enabled = k <= lastTickable || k in s.ticks) { onTick(k, it) }
        }
        if (tenure > rows.size || showAll) {
            TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show fewer" else "Show all $tenure EMIs") }
        }
    }
}

@Composable
private fun InstalmentRow(s: LoanStatus, k: Int, today: LocalDate, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val tick = s.ticks[k]
    val due = s.dueDate(k)
    val days = ChronoUnit.DAYS.between(today, due)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (caption, color) = when {
        tick != null -> {
            val amount = tick.amount?.takeIf { abs(it - s.loan.emi) >= 1 }?.let { " · ${Fmt.money(it)}" }.orEmpty()
            val paid = if (tick.source == PaymentSource.AUTO) "" else " on ${Fmt.dayMonth(tick.paidOn)}"
            "${tick.source.label}$paid$amount" to if (tick.source == PaymentSource.AUTO) muted else Semantic.Good
        }
        days < 0 -> "Overdue by ${Fmt.plural(-days, "day")}" to Semantic.Bad
        else -> "Due ${Fmt.dueIn(days).lowercase()}" to if (days <= 2) Semantic.Warn else muted
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = tick != null, onCheckedChange = onCheckedChange, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text("EMI $k · ${Fmt.date(due)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = color)
        }
        Text(Fmt.money(tick?.let(s::amountOf) ?: s.loan.emi), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExtraPayments(s: LoanStatus, onAdd: () -> Unit, onDelete: (LoanPayment) -> Unit) {
    if (s.extraPayments.isEmpty() && s.isClosed) return
    AppCard {
        CardTitle("Prepayments & corrections", "Part-payments cut your balance straight away")
        s.extraPayments.sortedByDescending { it.paidOn }.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${p.kind.label} · ${Fmt.date(p.paidOn)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    if (p.note.isNotBlank()) {
                        Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val amount = p.amount ?: 0.0
                Text(
                    (if (amount >= 0) "−" else "+") + Fmt.money(abs(amount)),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (amount >= 0) Semantic.Good else Semantic.Bad,
                )
                IconButton(onClick = { onDelete(p) }) { Icon(Lucide.X, contentDescription = "Remove") }
            }
        }
        if (s.isActive) {
            OutlinedButton(onClick = onAdd) {
                Icon(Lucide.Plus, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Log a prepayment")
            }
        }
    }
}

@Composable
private fun AddPaymentDialog(s: LoanStatus, onDismiss: () -> Unit, onSave: (LoanPayment) -> Unit) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var note by rememberSaveable { mutableStateOf("") }
    val amount = Fmt.parse(amountText)
    val error = when {
        amountText.isBlank() -> null
        amount == null || amount <= 0 -> "Enter an amount"
        amount > s.outstanding + s.monthlyInterestNow + 1 -> "More than the ${Fmt.money(s.outstanding)} outstanding"
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log a prepayment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(amountText, { amountText = it }, "Amount paid", prefix = Fmt.symbol + " ", error = error)
                DateInput("Paid on", date, { date = it })
                TextInput(note, { note = it }, "Note (optional)")
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount != null && amount > 0 && error == null,
                onClick = {
                    onSave(
                        LoanPayment(
                            loanId = s.loan.id, kind = PaymentKind.PREPAYMENT, paidOn = date,
                            amount = amount, source = PaymentSource.MANUAL, note = note.trim(),
                        ),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun roundUp(value: Double, step: Double) = ceil(value / step) * step

@Composable
private fun QuickWins(s: LoanStatus) {
    val loan = s.loan
    val scenarios = remember(s) {
        val base = LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi)
        val extraMonthly = roundUp(loan.emi * 0.1, 500.0)
        val lump = roundUp(s.outstanding * 0.1, 1000.0)
        listOf(
            "Pay 1 extra EMI every year" to LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi, extraEmiEveryYear = true),
            "Increase EMI by 5% every year" to LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi, annualStepUpPct = 5.0),
            "Pay ${Fmt.money(extraMonthly)} extra each month" to LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi, extraMonthly = extraMonthly),
            "Prepay ${Fmt.compact(lump)} now (10% of balance)" to LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi, lumpSum = lump),
        ).map { (label, result) -> Triple(label, base.months - result.months, base.totalInterest - result.totalInterest) }
            .filter { it.second > 0 || it.third > 0 }
    }
    if (scenarios.isEmpty()) return
    AppCard {
        CardTitle("Close it faster", "Simple moves and what they save")
        scenarios.forEach { (label, months, interest) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${Fmt.duration(months)} sooner", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Semantic.Good)
                    Text("save ${Fmt.compact(interest)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PrepaymentSimulator(s: LoanStatus) {
    val loan = s.loan
    var lumpText by rememberSaveable { mutableStateOf("") }
    var extraText by rememberSaveable { mutableStateOf("") }
    var stepUp by rememberSaveable { mutableFloatStateOf(0f) }
    var extraEmiYearly by rememberSaveable { mutableStateOf(false) }

    val lump = Fmt.parse(lumpText) ?: 0.0
    val extra = Fmt.parse(extraText) ?: 0.0
    val base = remember(s) { LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi) }
    val sim = remember(s, lump, extra, stepUp, extraEmiYearly) {
        LoanMath.simulate(s.outstanding, loan.annualRate, loan.emi, lump, extra, stepUp.toDouble(), extraEmiYearly)
    }
    val monthsSaved = base.months - sim.months
    val interestSaved = base.totalInterest - sim.totalInterest
    // Shift the header's closure date, so both agree when nothing is entered (even with overdue EMIs).
    val newClosure = s.closureDate?.minusMonths(monthsSaved.coerceAtLeast(0).toLong())

    AppCard {
        CardTitle("Prepayment simulator", "Try your own combination")
        NumberInput(lumpText, { lumpText = it }, "One-time prepayment now", prefix = Fmt.symbol + " ")
        NumberInput(extraText, { extraText = it }, "Extra every month", prefix = Fmt.symbol + " ")
        Text("Increase EMI every year: ${stepUp.roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
        Slider(value = stepUp, onValueChange = { stepUp = it.roundToInt().toFloat() }, valueRange = 0f..20f, steps = 19)
        SwitchRow("Pay 1 extra EMI every year", "e.g. from your annual bonus", extraEmiYearly) { extraEmiYearly = it }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        if (sim.months == 0) {
            Text("This clears the loan right away.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Semantic.Good)
        } else {
            Row(Modifier.fillMaxWidth()) {
                StatTile("New closure", newClosure?.let(Fmt::monthYear) ?: "—", Modifier.weight(1f))
                StatTile("Time saved", Fmt.duration(monthsSaved.coerceAtLeast(0)), Modifier.weight(1f), valueColor = Semantic.Good)
                StatTile("Interest saved", Fmt.compact(interestSaved.coerceAtLeast(0.0)), Modifier.weight(1f), valueColor = Semantic.Good)
            }
        }
        Text(
            "Interest at current EMI: ${Fmt.money(base.totalInterest)} → with this plan: ${Fmt.money(sim.totalInterest)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Tip: ask your lender to apply prepayments to reduce tenure, not EMI. It saves more interest. " +
                "Floating-rate loans to individuals usually carry no prepayment penalty; check yours.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun YearlySchedule(s: LoanStatus) {
    val first = s.nextDueDate ?: return
    val rows = remember(s) { LoanMath.yearlySchedule(s.outstanding, s.loan.annualRate, s.loan.emi, YearMonth.from(first)) }
    if (rows.isEmpty()) return
    AppCard {
        CardTitle("Year-wise repayment", "How each year's EMIs split between principal and interest")
        Row(Modifier.fillMaxWidth()) {
            HeaderCell("Year", Modifier.weight(0.8f), TextAlign.Start)
            HeaderCell("Principal", Modifier.weight(1f))
            HeaderCell("Interest", Modifier.weight(1f))
            HeaderCell("Balance", Modifier.weight(1f))
        }
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth()) {
                BodyCell(r.year.toString(), Modifier.weight(0.8f), TextAlign.Start)
                BodyCell(Fmt.compact(r.principal), Modifier.weight(1f))
                BodyCell(Fmt.compact(r.interest), Modifier.weight(1f), color = Semantic.Bad)
                BodyCell(Fmt.compact(r.closingBalance), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier, align: TextAlign = TextAlign.End) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
    )
}

@Composable
private fun BodyCell(text: String, modifier: Modifier, align: TextAlign = TextAlign.End, color: Color = Color.Unspecified) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, textAlign = align, color = color)
}
