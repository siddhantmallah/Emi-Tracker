@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Loan
import com.loanly.app.data.LoanPayment
import com.loanly.app.data.LoanType
import com.loanly.app.data.PaymentKind
import com.loanly.app.domain.LoanMath
import com.loanly.app.domain.LoanStatus
import com.loanly.app.domain.assumedPayments
import com.loanly.app.domain.status
import com.loanly.app.ui.components.*
import com.loanly.app.util.Fmt
import java.time.LocalDate
import kotlin.math.roundToLong

/** [onSave] gets the loan and, if the user entered one, the balance to correct it to. */
@Composable
fun LoanEditScreen(existingStatus: LoanStatus?, onSave: (Loan, Double?) -> Unit, onBack: () -> Unit) {
    val existing = existingStatus?.loan
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var lender by rememberSaveable { mutableStateOf(existing?.lender ?: "") }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: LoanType.HOME) }
    var principal by rememberSaveable { mutableStateOf(existing?.principal?.let(Fmt::plain) ?: "") }
    var rate by rememberSaveable { mutableStateOf(existing?.annualRate?.let(Fmt::plain) ?: "") }
    var tenure by rememberSaveable { mutableStateOf(existing?.tenureMonths?.toString() ?: "") }
    var emi by rememberSaveable { mutableStateOf(existing?.emi?.let(Fmt::plain) ?: "") }
    var startDate by rememberSaveable { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var dueDay by rememberSaveable { mutableStateOf((existing?.dueDay ?: LocalDate.now().dayOfMonth).toString()) }
    var outstanding by rememberSaveable { mutableStateOf("") }
    var accountTail by rememberSaveable { mutableStateOf(existing?.accountTail ?: "") }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var goldGrams by rememberSaveable { mutableStateOf(existing?.goldGrams?.let(Fmt::plain) ?: "") }
    var goldKarat by rememberSaveable { mutableStateOf(existing?.goldKarat ?: 22) }
    var showErrors by remember { mutableStateOf(false) }

    val p = Fmt.parse(principal)
    val r = Fmt.parse(rate)
    val n = tenure.trim().toIntOrNull()
    val d = dueDay.trim().toIntOrNull()
    val calculatedEmi = if (p != null && p > 0 && r != null && n != null && n > 0) LoanMath.emi(p, r, n) else null
    val emiValue = Fmt.parse(emi) ?: calculatedEmi?.roundToLong()?.toDouble()
    val outstandingValue = Fmt.parse(outstanding)

    val errors = buildMap<String, String> {
        if (name.isBlank()) put("name", "Give this loan a name")
        if (p == null || p <= 0) put("principal", "Enter the loan amount")
        if (r == null || r < 0 || r > 60) put("rate", "Enter a rate between 0 and 60%")
        if (n == null || n !in 1..LoanMath.MAX_MONTHS) put("tenure", "Tenure must be 1–${LoanMath.MAX_MONTHS} months")
        if (d == null || d !in 1..31) put("due", "Day between 1 and 31")
        if (emiValue == null || emiValue <= 0) {
            put("emi", "Enter the EMI, or fill amount, rate and tenure to calculate it")
        } else if (p != null && r != null) {
            val monthlyInterest = (outstandingValue ?: p) * LoanMath.monthlyRate(r)
            if (emiValue <= monthlyInterest) put("emi", "EMI must be more than the monthly interest (${Fmt.money(monthlyInterest)})")
        }
        if (outstandingValue != null && p != null && outstandingValue > p * 1.5) put("outstanding", "Looks too high for this loan amount")
    }
    fun err(key: String) = if (showErrors) errors[key] else null

    val preview = if (errors.isEmpty()) {
        val today = LocalDate.now()
        val loan = Loan(
            id = existing?.id ?: 0, name = name, principal = p!!, annualRate = r!!, emi = emiValue!!, tenureMonths = n!!,
            startDate = startDate, dueDay = d!!,
        )
        val payments = existingStatus?.payments ?: loan.assumedPayments(today)
        val base = loan.status(today, payments)
        if (outstandingValue == null) base else {
            val fix = LoanPayment(loanId = loan.id, kind = PaymentKind.CORRECTION, paidOn = today, amount = base.outstanding - outstandingValue)
            loan.status(today, payments + fix)
        }
    } else null

    LoanlyScaffold(title = if (existing == null) "Add loan" else "Edit loan", onBack = onBack) { padding ->
        FormColumn(padding) {
            TextInput(name, { name = it }, "Loan name", supporting = "e.g. Home loan, Car loan", error = err("name"))
            DropdownInput("Loan type", LoanType.entries, type, { it.label }, { type = it }, optionIcon = { it.icon })
            TextInput(lender, { lender = it }, "Bank / lender (optional)")
            if (type == LoanType.GOLD) {
                NumberInput(
                    goldGrams, { goldGrams = it }, "Gold pledged", suffix = "grams",
                    supporting = "Net weight on your pledge receipt. Budgee checks it against the gold price and warns before a fall puts you over the lender's limit.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24, 22, 18).forEach { k ->
                        FilterChip(selected = goldKarat == k, onClick = { goldKarat = k }, label = { Text("${k}K") })
                    }
                }
            }
            NumberInput(principal, { principal = it }, "Loan amount (principal)", prefix = Fmt.symbol + " ", error = err("principal"))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(rate, { rate = it }, "Interest rate", Modifier.weight(1f), suffix = "% p.a.", error = err("rate"))
                NumberInput(
                    tenure, { tenure = it }, "Tenure", Modifier.weight(1f),
                    suffix = "months", decimal = false, error = err("tenure"),
                    supporting = n?.takeIf { it > 0 }?.let(Fmt::duration),
                )
            }
            NumberInput(
                emi, { emi = it }, "Monthly EMI",
                prefix = Fmt.symbol + " ",
                error = err("emi"),
                supporting = calculatedEmi?.let { "Calculated EMI: ${Fmt.money(it)}. Leave blank to use it." },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateInput("Start date", startDate, { startDate = it }, Modifier.weight(1.4f), supporting = "Disbursal or first EMI")
                NumberInput(dueDay, { dueDay = it }, "EMI due day", Modifier.weight(1f), decimal = false, error = err("due"))
            }
            NumberInput(
                outstanding, { outstanding = it }, if (existing == null) "Current outstanding (optional)" else "Correct the outstanding (optional)",
                prefix = Fmt.symbol + " ",
                error = err("outstanding"),
                supporting = if (existingStatus == null) {
                    "Enter if you've prepaid or know the exact balance from your statement"
                } else {
                    "The app shows ${Fmt.money(existingStatus.outstanding)}. Enter your statement balance to fix it"
                },
            )
            NumberInput(
                accountTail, { accountTail = it.takeLast(4) }, "Loan account no., last 4 digits (optional)",
                decimal = false,
                supporting = "Helps match your lender's SMS to this loan",
            )
            TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)

            if (preview != null) {
                AppCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    LabelValue("EMIs paid so far", "${preview.emisPaid} of ${preview.loan.tenureMonths}")
                    if (existing == null && preview.emisPaid > 0) {
                        Text(
                            "EMIs already due are ticked as paid. Untick any you missed on the loan page.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    LabelValue("Remaining tenure", Fmt.duration(preview.remainingTenure))
                    LabelValue("Outstanding now", Fmt.money(preview.outstanding))
                    LabelValue("Interest still to pay", Fmt.money(preview.remainingInterest))
                    preview.closureDate?.let { LabelValue("Closes", Fmt.monthYear(it), emphasize = true) }
                }
            }

            Button(
                onClick = {
                    showErrors = true
                    if (errors.isEmpty()) {
                        onSave(
                            Loan(
                                id = existing?.id ?: 0,
                                name = name.trim(),
                                lender = lender.trim(),
                                type = type,
                                principal = p!!,
                                annualRate = r!!,
                                emi = emiValue!!,
                                tenureMonths = n!!,
                                startDate = startDate,
                                dueDay = d!!,
                                notes = notes.trim(),
                                accountTail = accountTail.trim(),
                                goldGrams = if (type == LoanType.GOLD) Fmt.parse(goldGrams)?.takeIf { it > 0 } else null,
                                goldKarat = if (type == LoanType.GOLD) goldKarat else null,
                            ),
                            outstandingValue,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (existing == null) "Save loan" else "Update loan") }
        }
    }
}
