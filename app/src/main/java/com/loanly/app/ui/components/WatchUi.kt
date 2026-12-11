package com.loanly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.FeeTerms
import com.loanly.app.domain.FeeWaiver
import com.loanly.app.domain.GoldCheck
import com.loanly.app.domain.GoldRisk
import com.loanly.app.domain.GoldWatch
import com.loanly.app.domain.PrepayOption
import com.loanly.app.domain.SalaryDelay
import com.loanly.app.domain.SalaryWatch
import com.loanly.app.domain.TaxPrepay
import com.loanly.app.domain.TaxProfile
import com.loanly.app.domain.TaxRegime
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt
import java.time.LocalDate
import kotlin.math.roundToInt

/** A thin bar filled to [fraction], with an optional tick at [mark]. */
@Composable
fun FillBar(fraction: Float, color: Color, modifier: Modifier = Modifier, mark: Float? = null, track: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Box(modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
        if (mark != null) {
            Box(Modifier.fillMaxWidth(mark.coerceIn(0f, 1f)).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface))
            }
        }
    }
}

private fun pct(v: Double) = "${(v * 100).roundToInt()}%"

/** The card's annual fee and how close this card year's spend is to waiving it. */
@Composable
fun FeeWaiverTile(waiver: FeeWaiver?, terms: FeeTerms, today: LocalDate, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    if (terms.free) return
    if (!terms.known) {
        // A card Budgee can't name: ask for its fee, as the limit tile asks for the limit.
        AppCard(modifier) {
            CardTitle("Annual fee", "Add the card's fee and the spend that waives it on the edit page, and Budgee tells you how close you are each year.")
            TextButton(onClick = onEdit) { Text("Add the fee", fontWeight = FontWeight.Bold) }
        }
        return
    }
    AppCard(modifier) {
        if (waiver == null) {
            CardTitle(
                "Annual fee ${Fmt.money(terms.fee!!)}",
                if (terms.waiverSpend == null) "No spend waiver on this card${if (terms.fromCatalog) ", usually" else ""}. If you rarely use it, ask the bank to make it lifetime free."
                else "Waived when you spend ${Fmt.compact(terms.waiverSpend)} in a card year. Set the month the fee is charged and Budgee tracks it.",
            )
            if (terms.waiverSpend != null) TextButton(onClick = onEdit) { Text("Set the fee month", fontWeight = FontWeight.Bold) }
            return@AppCard
        }
        val w = waiver
        CardTitle(
            if (w.reached) "This year's fee is waived" else "${Fmt.compact(w.left)} more waives the ${Fmt.money(w.fee)} fee",
            "Card year ends ${Fmt.date(w.feeDate)} · ${Fmt.compact(w.spent)} of ${Fmt.compact(w.target)} spent",
        )
        FillBar((w.spent / w.target).toFloat(), if (w.reached) Semantic.Good else if (w.outOfReach(today)) Bento.Coral else Bento.Amber)
        Text(
            when {
                w.reached -> "If the fee still shows on the statement, ask the bank to reverse it."
                w.outOfReach(today) -> "It needs about ${Fmt.compact(w.perMonthNeeded(today))} a month against your usual ${Fmt.compact(w.perMonthSoFar(today))}. Spending more to save ${Fmt.money(w.fee)} rarely pays: call the bank and ask for a waiver instead."
                w.onTrack(today) -> "At your pace (${Fmt.compact(w.perMonthSoFar(today))} a month) you'll get there."
                else -> "About ${Fmt.compact(w.perMonthNeeded(today))} a month from now. Put spends you'd make anyway on this card."
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Counts the card spends Budgee read from your bank's SMS. Banks leave out fuel, rent, wallet loads and EMIs${if (w.fromCatalog) "; the fee and waiver are the card's usual terms" else ""}.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A gold loan against today's gold price: how much headroom before a margin call. */
@Composable
fun GoldTile(c: GoldCheck?, missingWeight: Boolean, onEdit: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        when {
            missingWeight -> {
                CardTitle("Watch your gold", "Add the grams and purity you pledged. Budgee checks the gold price and warns before a fall puts the loan over the lender's limit.")
                TextButton(onClick = onEdit) { Text("Add gold details", fontWeight = FontWeight.Bold) }
            }
            c == null -> {
                CardTitle("Gold price unavailable", "Budgee couldn't reach the gold price feed. It tries again when you're online.")
                TextButton(onClick = onRetry) { Text("Try again", fontWeight = FontWeight.Bold) }
            }
            else -> {
                val color = when (c.risk) {
                    GoldRisk.SAFE -> Semantic.Good
                    GoldRisk.WATCH -> Bento.Amber
                    GoldRisk.MARGIN_CALL, GoldRisk.AUCTION -> Semantic.Bad
                }
                CardTitle(
                    when (c.risk) {
                        GoldRisk.SAFE -> "Your gold covers the loan"
                        GoldRisk.WATCH -> "Close to the gold limit"
                        GoldRisk.MARGIN_CALL -> "Over the lender's gold limit"
                        GoldRisk.AUCTION -> "Gold at risk of auction"
                    },
                    "${Fmt.plain(c.grams)} g of ${c.karat}K worth about ${Fmt.money(c.value)} · ${Fmt.money(c.quote.perGram24k)}/g (24K)",
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(pct(c.ltv), fontFamily = Grotesk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium, color = color)
                    Spacer(Modifier.width(8.dp))
                    Text("of the gold's value is owed · limit ${pct(c.cap)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
                FillBar(c.ltv.toFloat(), color, mark = c.cap.toFloat())
                Text(
                    when (c.risk) {
                        GoldRisk.SAFE, GoldRisk.WATCH -> "Gold can fall ${pct(c.dropToCap)} before the loan crosses the limit." +
                            if (c.risk == GoldRisk.WATCH) " Paying a little early now gives you room." else ""
                        GoldRisk.MARGIN_CALL -> "Pay ${Fmt.money(c.repayToCap)} or pledge more gold to get back under ${pct(c.cap)}. Lenders ask for this after a price fall."
                        GoldRisk.AUCTION -> "Pay ${Fmt.money(c.repayToCap)} or pledge more gold now. Reply to any notice: lenders must warn you before an auction, and you can redeem the gold until then."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "World gold price from gold-api.com, lifted ${pct(GoldWatch.INDIA_PREMIUM)} for the Indian rate. Your lender's own rate may differ a little.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The salary is late: what's due meanwhile, and whether the account can take it. */
@Composable
fun SalaryDelayCard(d: SalaryDelay, modifier: Modifier = Modifier) {
    BentoTile(modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.Hourglass, contentDescription = null, tint = Bento.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Salary ${Fmt.plural(d.daysLate, "day")} late", style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.75f))
        }
        Spacer(Modifier.height(6.dp))
        val lands = "It usually lands by ${Fmt.dayMonth(d.expectedOn)}; last time ${Fmt.money(d.lastPay.amount)} on ${Fmt.dayMonth(d.lastPay.on)}."
        if (d.dues.isEmpty()) {
            Text("Not in yet", fontFamily = Grotesk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displaySmall, color = Bento.Amber)
            Text("$lands Nothing is due in the next month, but check with HR or your bank.", style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.85f))
            return@BentoTile
        }
        Text(Fmt.money(d.total), fontFamily = Grotesk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displaySmall, color = Bento.Amber)
        Text(
            (if (d.soon) "due in the next ${SalaryWatch.LOOK_AHEAD_DAYS} days. " else "due next, from ${Fmt.dayMonth(d.dues.first().date)}. Nothing this week. ") + lands,
            style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.85f),
        )
        Spacer(Modifier.height(12.dp))
        d.dues.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.dayMonth(item.date), style = MaterialTheme.typography.labelMedium, color = Bento.Bone.copy(alpha = 0.6f), modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = Bento.Bone.copy(alpha = 0.6f))
                }
                Text(Fmt.money(item.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
        val short = d.shortBy
        Text(
            when {
                short == null -> "Keep enough in the account these debit from. If the salary won't come in time, ask the lender to present the EMI a few days later: a bounce costs more."
                short > 0 -> "${d.account!!.label} had ${Fmt.money(d.account.balance)} when last seen: ${Fmt.money(short)} short. Move money in before ${Fmt.dayMonth(d.dues.first().date)}${if (d.dues.any { it.isLoan }) ", or ask the lender to present the EMI later" else ""}."
                else -> "${d.account!!.label} had ${Fmt.money(d.account.balance)} when last seen, enough for these. Hold off on big spends until the salary lands."
            },
            style = MaterialTheme.typography.bodySmall, color = if (short != null && short > 0) Bento.Coral else Bento.Lime,
        )
    }
}

/** Which loan to prepay once tax is counted, with the user's regime and slab to pick. */
@Composable
fun TaxPrepayCard(options: List<PrepayOption>, tax: TaxProfile?, onTax: (TaxProfile) -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        CardTitle("Prepay with tax in mind", "A loan whose interest cuts your tax costs less than its rate. Pick your regime and slab.")
        val regime = tax?.regime
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaxRegime.entries.forEach { r ->
                FilterChip(selected = regime == r, onClick = { onTax(TaxProfile(r, tax?.slab ?: 30)) }, label = { Text(r.label) })
            }
        }
        if (tax == null) return@AppCard
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaxProfile.SLABS.forEach { s ->
                FilterChip(selected = tax.slab == s, onClick = { onTax(tax.copy(slab = s)) }, label = { Text("$s%") })
            }
        }
        Text("Your slab: the rate on your top rupee of income.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (options.isEmpty()) return@AppCard
        options.forEachIndexed { i, o ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(if (i == 0) Bento.Lime else MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (i == 0) Bento.Ink else MaterialTheme.colorScheme.onSurface) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(o.status.loan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (o.afterTax < o.rate - 0.05) {
                            Text(Fmt.rate(o.rate), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(Fmt.rate(o.afterTax), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(TaxPrepay.explain(o, tax), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val best = options.first()
        val fd = TaxPrepay.fdAfterTax(tax)
        Spacer(Modifier.height(4.dp))
        Text(
            if (best.afterTax > fd) "Prepay ${best.status.loan.name} first: each ${Fmt.compact(100_000.0)} there saves about ${Fmt.money(best.firstYearGain(100_000.0))} in the first year. A ${Fmt.rate(TaxPrepay.FD_RATE)} FD keeps only ${Fmt.rate(fd)} after tax."
            else "Even ${best.status.loan.name} costs only ${Fmt.rate(best.afterTax)} after tax, about what a ${Fmt.rate(TaxPrepay.FD_RATE)} FD keeps (${Fmt.rate(fd)}). Building savings first is just as good.",
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Uses 24(b) (₹2 lakh a year on a home you live in) and 80E (education, eight years), old regime only. Principal under 80C is left out: most people fill it with PF.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
