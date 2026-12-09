package com.loanly.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.LoanMath
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

private data class Offer(val emi: Double, val interest: Double, val fee: Double) {
    val totalCost: Double get() = interest + fee
}

private fun offer(amount: Double?, rate: Double?, months: Int?, feePct: Double?): Offer? {
    if (amount == null || amount <= 0 || rate == null || rate < 0 || months == null || months !in 1..LoanMath.MAX_MONTHS) return null
    val emi = LoanMath.emi(amount, rate, months)
    return Offer(emi, emi * months - amount, amount * (feePct ?: 0.0) / 100)
}

/** EMI calculator, plus a side-by-side check of two loan offers. */
@Composable
fun CalculatorScreen(onBack: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf("500000") }
    var rateA by rememberSaveable { mutableStateOf("10.5") }
    var yearsA by rememberSaveable { mutableStateOf("5") }
    var feeA by rememberSaveable { mutableStateOf("") }
    var compare by rememberSaveable { mutableStateOf(false) }
    var rateB by rememberSaveable { mutableStateOf("11") }
    var yearsB by rememberSaveable { mutableStateOf("4") }
    var feeB by rememberSaveable { mutableStateOf("") }

    val p = Fmt.parse(amount)
    val a = offer(p, Fmt.parse(rateA), Fmt.parse(yearsA)?.let { (it * 12).toInt() }, Fmt.parse(feeA))
    val b = if (compare) offer(p, Fmt.parse(rateB), Fmt.parse(yearsB)?.let { (it * 12).toInt() }, Fmt.parse(feeB)) else null

    LoanlyScaffold(title = "EMI calculator", onBack = onBack) { padding ->
        FormColumn(padding) {
            NumberInput(amount, { amount = it }, "Loan amount", prefix = Fmt.symbol + " ", supporting = p?.let(Fmt::compact))
            OfferInputs("Offer A", rateA, { rateA = it }, yearsA, { yearsA = it }, feeA, { feeA = it })
            if (a != null) Result("Offer A", a, p!!)
            SwitchRow("Compare with another offer", "e.g. a balance transfer or a different bank", compare) { compare = it }
            if (compare) {
                OfferInputs("Offer B", rateB, { rateB = it }, yearsB, { yearsB = it }, feeB, { feeB = it })
                if (b != null) Result("Offer B", b, p!!)
                if (a != null && b != null) Verdict(a, b)
            }
        }
    }
}

@Composable
private fun OfferInputs(
    title: String,
    rate: String, onRate: (String) -> Unit,
    years: String, onYears: (String) -> Unit,
    fee: String, onFee: (String) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberInput(rate, onRate, "Rate", Modifier.weight(1f), suffix = "% p.a.")
        NumberInput(years, onYears, "Tenure", Modifier.weight(1f), suffix = "years")
    }
    NumberInput(fee, onFee, "Processing fee (optional)", suffix = "%")
}

@Composable
private fun Result(title: String, o: Offer, principal: Double) {
    AppCard {
        CardTitle(title)
        Row(Modifier.fillMaxWidth()) {
            StatTile("Monthly EMI", Fmt.money(o.emi), Modifier.weight(1f))
            StatTile("Total interest", Fmt.compact(o.interest), Modifier.weight(1f), valueColor = Semantic.Bad)
            StatTile("You repay", Fmt.compact(principal + o.interest), Modifier.weight(1f))
        }
        val share = (principal / (principal + o.interest)).toFloat()
        ThinProgress(share, FlowColors.Needs)
        Text(
            "${Fmt.pct(share.toDouble())} of what you repay is the loan itself; the rest is interest" +
                if (o.fee > 0) ", plus a ${Fmt.money(o.fee)} fee." else ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Verdict(a: Offer, b: Offer) {
    val cheaper = if (a.totalCost <= b.totalCost) "Offer A" else "Offer B"
    val saving = kotlin.math.abs(a.totalCost - b.totalCost)
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Text("$cheaper is cheaper by ${Fmt.money(saving)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Counting interest and fees. The EMI differs by ${Fmt.money(kotlin.math.abs(a.emi - b.emi))} a month; " +
                "a lower EMI over a longer tenure usually costs more overall.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
