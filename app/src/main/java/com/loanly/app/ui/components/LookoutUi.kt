package com.loanly.app.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.loanly.app.data.Region
import com.loanly.app.domain.ClosureItem
import com.loanly.app.domain.ClosurePlan
import com.loanly.app.domain.ClosureStep
import com.loanly.app.domain.LoanClosure
import com.loanly.app.domain.RateEvidence
import com.loanly.app.domain.TenureCreep
import com.loanly.app.domain.TenureWatch
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Opens the share sheet with a message the user can send from their own email or chat app. */
fun shareText(context: Context, subject: String, body: String, title: String = "Send request") {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** A loan whose tenure grew: by how much, what it costs, and the EMI that keeps the old date. */
@Composable
fun TenureCreepTile(c: TenureCreep, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val loan = c.status.loan
    val accent = if (c.neverCloses) Bento.Coral else Bento.Amber
    BentoTile(modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.Hourglass, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (c.neverCloses) "The EMI no longer covers the interest" else "This loan got longer",
                style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.75f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (c.neverCloses) "Never closes" else "+${Fmt.duration(c.extraMonths!!)}",
            fontFamily = Grotesk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displaySmall, color = accent,
        )
        Text(
            "Was ending ${Fmt.monthYear(c.plannedEnd)}" + (c.projectedEnd?.let { ", now ${Fmt.monthYear(it)}" } ?: ", now it never ends"),
            style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.85f),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when (c.evidence) {
                RateEvidence.BANK_MESSAGE -> "${loan.lender.ifBlank { "Your lender" }} moved the rate to ${Fmt.rate(c.rate)} and kept your EMI at ${Fmt.money(loan.emi)}, so the extra interest is added as months at the end."
                RateEvidence.BALANCE_TREND -> "The balances ${loan.lender.ifBlank { "your lender" }} sends fall as if the rate is about ${Fmt.rate(c.rate)}, not the ${Fmt.rate(loan.annualRate)} in Budgee. Lenders often raise the rate and stretch the tenure without changing the EMI."
                RateEvidence.NONE -> "At ${Fmt.money(loan.emi)} a month and ${Fmt.rate(loan.annualRate)}, the loan runs past its ${Fmt.duration(loan.tenureMonths)} tenure. Check the EMI and rate match your lender's latest statement."
            },
            style = MaterialTheme.typography.bodySmall, color = Bento.Bone.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CreepStat("EMI to keep the date", Fmt.money(c.emiForPlannedEnd), "+${Fmt.money(c.emiRise)} a month", Modifier.weight(1f))
            c.interestSaved?.let { CreepStat("Interest it saves", Fmt.compact(it), "over the loan", Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                val (subject, body) = TenureWatch.request(c, Fmt::money, Fmt::date)
                shareText(context, subject, body)
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Bento.Lime, contentColor = Bento.Ink),
        ) {
            Icon(Lucide.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Ask ${loan.lender.ifBlank { "the lender" }} to raise the EMI", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CreepStat(label: String, value: String, note: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Bento.Bone.copy(alpha = 0.7f))
        Text(value, fontFamily = Grotesk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = Bento.Bone)
        Text(note, style = MaterialTheme.typography.labelSmall, color = Bento.Lime)
    }
}

/** The steps after a loan's last EMI, ticked off one by one. */
@Composable
fun ClosureChecklist(plan: ClosurePlan, today: LocalDate, onToggle: (ClosureStep, Boolean) -> Unit, modifier: Modifier = Modifier) {
    val late = plan.papersLate(today)
    AppCard(modifier) {
        CardTitle(
            if (plan.closed) "Loan closed: tie up the loose ends" else "After the last EMI",
            if (plan.closed) "${plan.items.count { it.done }} of ${plan.items.size} done · closed ${Fmt.date(plan.endsOn)}"
            else "The last EMI is due ${Fmt.date(plan.endsOn)}. Here's what to collect and cancel.",
        )
        if (late > 0 && Fmt.region == Region.INDIA) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Bento.Coral.copy(alpha = 0.14f)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.TriangleAlert, contentDescription = null, tint = Bento.CoralDeep, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "The papers are ${Fmt.plural(late, "day")} late. Under RBI rules the lender owes you ${Fmt.money(LoanClosure.LATE_PAPERS_PER_DAY)} a day: ${Fmt.money(late * LoanClosure.LATE_PAPERS_PER_DAY)} so far. Ask for it in writing.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        plan.items.forEach { item -> ClosureRow(item, today, onToggle) }
    }
}

@Composable
private fun ClosureRow(item: ClosureItem, today: LocalDate, onToggle: (ClosureStep, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Checkbox(checked = item.done, onCheckedChange = { onToggle(item.step, it) })
        Column(Modifier.weight(1f).padding(top = 10.dp)) {
            Text(
                item.step.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!item.done) {
                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                item.dueOn?.let { due ->
                    val days = ChronoUnit.DAYS.between(today, due)
                    val color = when {
                        days < 0 -> Bento.CoralDeep
                        days <= 7 -> Bento.AmberDeep
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(6.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                days < 0 -> "${Fmt.plural(-days, "day")} late"
                                days == 0L -> "Today"
                                else -> "By ${Fmt.date(due)}"
                            },
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color,
                        )
                    }
                }
            }
        }
    }
}
