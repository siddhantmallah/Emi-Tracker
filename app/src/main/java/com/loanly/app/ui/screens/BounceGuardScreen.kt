package com.loanly.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.domain.AccountPlan
import com.loanly.app.domain.BankAccount
import com.loanly.app.domain.BounceGuardReport
import com.loanly.app.domain.BounceRecord
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.GuardLevel
import com.loanly.app.domain.SalaryDelay
import com.loanly.app.ui.components.*
import com.loanly.app.ui.components.BrandOrIcon
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.HeroNumber
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val shortFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

private val GuardLevel.fill: Color
    get() = when (this) {
        GuardLevel.SHORT -> Bento.Coral
        GuardLevel.TIGHT -> Bento.Amber
        GuardLevel.UNKNOWN -> Pastel.Sand
        GuardLevel.COVERED -> Pastel.Mint
    }

private val GuardLevel.chip: String
    get() = when (this) {
        GuardLevel.SHORT -> "Will bounce"
        GuardLevel.TIGHT -> "Cutting it close"
        GuardLevel.UNKNOWN -> "Account unknown"
        GuardLevel.COVERED -> "Covered"
    }

private fun names(p: AccountPlan): String {
    val n = p.debits.map { it.title.removeSuffix(" EMI") }.distinct()
    return if (n.size <= 1) n.firstOrNull().orEmpty() else n.dropLast(1).joinToString(", ") + " and " + n.last()
}

private fun seen(a: BankAccount, today: LocalDate): String = when (val d = a.daysOld(today)) {
    0L -> "seen today"
    1L -> "seen yesterday"
    else -> "seen ${shortFmt.format(a.seenAt)}, $d days ago"
}

private fun headline(p: AccountPlan, today: LocalDate): String {
    val a = p.account
    return when {
        a == null -> "Which account pays ${names(p)}?"
        p.level == GuardLevel.SHORT -> {
            val by = p.moveBy
            "Move ${Fmt.money(p.shortfall)} into ${a.label} " + if (by == null || !by.isAfter(today)) "today" else "by ${dayFmt.format(by)}"
        }
        p.level == GuardLevel.TIGHT -> "${a.label} only just covers ${names(p)}"
        else -> "${a.label} covers ${names(p)}"
    }
}

// ---------------- Home ----------------

/** The guard on Home: the most pressing account, its balance against what's about to leave it. */
@Composable
fun GuardHomeTile(r: BounceGuardReport, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val p = r.worst ?: return
    val a = p.account
    val sub = buildString {
        when {
            a == null -> append("Pick the account it's debited from, and you'll be warned before it bounces.")
            p.level == GuardLevel.SHORT -> {
                val miss = p.firstMiss!!
                append("Last balance ${Fmt.money(a.balance)}, ${seen(a, r.today)}. ")
                append("${miss.title} takes ${Fmt.money(miss.amount)} on ${shortFmt.format(miss.date)}.")
            }
            p.level == GuardLevel.TIGHT -> append("${Fmt.money(a.balance - p.needed)} to spare after ${Fmt.money(p.needed)} goes out.")
            else -> append("${Fmt.plural(p.debits.size, "EMI")}, ${Fmt.money(p.needed)} in all, and the money is there.")
        }
        val bounced = p.debits.mapNotNull { d -> d.loanId?.let(r::recordFor) }.filter { it.count >= 2 }.maxByOrNull { it.count }
        if (bounced != null) append(" ${bounced.name} bounced ${bounced.count} times in 6 months.")
        val unknown = r.plans.filter { it.account == null && it !== p }
        if (unknown.isNotEmpty()) append(" Also pick the account for ${unknown.joinToString(", ") { names(it) }}.")
    }
    BentoTile(modifier.fillMaxWidth(), color = p.level.fill, contentColor = Bento.Ink, onClick = onOpen, onClickLabel = "Open bounce guard", padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(Bento.Ink, 8.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("BOUNCE GUARD", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp, modifier = Modifier.weight(1f))
                    p.moveBy?.let { by ->
                        val days = ChronoUnit.DAYS.between(r.today, by)
                        SmallChip(if (days <= 0) "Today" else "${Fmt.plural(days, "day")} left", Bento.Ink.copy(alpha = 0.12f), Bento.Ink)
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                        Icon(Lucide.ArrowUpRight, contentDescription = null, tint = Bento.Lime, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(headline(p, r.today), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, lineHeight = 28.sp)
                Spacer(Modifier.height(6.dp))
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = Bento.Ink.copy(alpha = 0.72f))
                if (a != null) {
                    Spacer(Modifier.height(16.dp))
                    CoverageBar(p, Bento.Ink, Bento.Ink, p.level.fill)
                }
            }
        }
    }
}

/**
 * The account as a bar: the dark part is the balance, each notch is a debit in date order,
 * and the striped stretch is what the balance can't reach.
 */
@Composable
private fun CoverageBar(p: AccountPlan, ink: Color, stripe: Color, gap: Color) {
    val a = p.account ?: return
    val total = maxOf(p.needed, a.balance, 1.0)
    val fillTo by animateFloatAsState((a.balance.coerceAtLeast(0.0) / total).toFloat(), tween(1000), label = "balance")
    val needEnd = (p.needed / total).toFloat()
    val bounds = p.debits.runningFold(0.0) { acc, d -> acc + d.amount }.drop(1).map { (it / total).toFloat() }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("In account ", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.65f))
            Text(Fmt.money(a.balance), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
            Spacer(Modifier.weight(1f))
            Text("Going out ", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.65f))
            Text(Fmt.money(p.needed), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val h = size.height
            val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, h, CornerRadius(h / 2))) }
            clipPath(clip) {
                drawRect(ink.copy(alpha = 0.1f))
                val x0 = fillTo * size.width
                val x1 = needEnd * size.width
                if (x1 > x0) {
                    clipRect(left = x0, right = x1) {
                        val step = 8.dp.toPx()
                        var x = x0 - h
                        while (x < x1) {
                            drawLine(stripe.copy(alpha = 0.55f), Offset(x, h), Offset(x + h, 0f), strokeWidth = 2.5.dp.toPx())
                            x += step
                        }
                    }
                }
                drawRect(ink, size = Size(x0, h))
                bounds.dropLast(if (needEnd >= 0.999f) 1 else 0).forEach { f ->
                    val x = f * size.width
                    drawLine(gap, Offset(x, 0f), Offset(x, h), strokeWidth = 3.dp.toPx())
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            p.debits.forEach { d ->
                Column(Modifier.weight((d.amount / total).toFloat().coerceAtLeast(0.01f)).padding(end = 4.dp)) {
                    Text(d.title.removeSuffix(" EMI"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (d.overdue) "overdue" else shortFmt.format(d.date) + if (d.expected) " · usual" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = ink.copy(alpha = 0.65f),
                        maxLines = 1,
                    )
                }
            }
            if (total > p.needed + 0.5) Spacer(Modifier.weight(((total - p.needed) / total).toFloat()))
        }
    }
}

// ---------------- Screen ----------------

/**
 * Every account an EMI is about to leave, what's in it, and the money to move before the
 * debit bounces. Also the bounce record and charges, and how to stop it happening again.
 */
@Composable
fun BounceGuardScreen(
    report: BounceGuardReport?,
    summary: FinanceSummary?,
    onBack: () -> Unit,
    onOpenLoan: (Long) -> Unit,
    onChoose: (loanId: Long, accountKey: String?) -> Unit,
    salary: SalaryDelay? = null,
) {
    LoanlyScaffold(title = "Bounce guard", onBack = onBack) { pad ->
        val r = report
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A late salary comes first: it's why the debits below may not clear.
            if (salary != null) item { SalaryDelayCard(salary, Modifier.popIn(0)) }
            if (r == null || !r.hasData) {
                item {
                    EmptyTile(
                        Lucide.ShieldCheck,
                        "Nothing to guard yet",
                        "Add your loans and turn on auto-track. Budgee reads the balance in your bank's debit alerts and warns you before an auto-debit would bounce.",
                        "Back",
                        onBack,
                    )
                }
                return@LazyColumn
            }
            item { GuardHero(r, Modifier.popIn(0)) }
            r.plans.forEachIndexed { i, p -> item { PlanCard(p, r, onOpenLoan, onChoose, Modifier.popIn(i + 1)) } }
            if (r.records.isNotEmpty()) {
                item { SectionHeader("Your bounce record", "6 months") }
                item { RecordList(r, Modifier.popIn(4)) }
            }
            val tips = tips(r, summary)
            if (tips.isNotEmpty()) item { TipsTile(tips, Modifier.popIn(5)) }
            if (r.accounts.isNotEmpty()) {
                item { SectionHeader("Accounts we can see", "${r.accounts.size}") }
                item { AccountList(r) }
            }
            item {
                Text(
                    "Balances come from your bank's SMS after each debit, so money that arrived since may not show yet. Nothing leaves your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun GuardHero(r: BounceGuardReport, modifier: Modifier) {
    val glass = LocalGlass.current
    val short = r.plans.filter { it.level == GuardLevel.SHORT }
    val tight = r.plans.any { it.level == GuardLevel.TIGHT }
    val debits = r.plans.sumOf { it.debits.size }
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                when {
                    short.isNotEmpty() -> {
                        Text("Short for your next EMIs", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                        CountUpText(short.sumOf { it.shortfall }, { Fmt.money(it) }, HeroNumber, color = Bento.Coral)
                        val by = short.mapNotNull { it.moveBy }.minOrNull()
                        Text(
                            "Move it in" + (by?.let { if (it.isAfter(r.today)) " by ${dayFmt.format(it)}" else " today" } ?: "") + " and nothing bounces.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.heroMuted,
                        )
                    }
                    tight -> {
                        Text("Your next EMIs", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                        Text("Cutting it close", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Bento.Amber)
                        Text("The money is there, with little to spare.", style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
                    }
                    else -> {
                        Text("Your next ${Fmt.plural(debits, "EMI")}", style = MaterialTheme.typography.titleSmall, color = glass.heroMuted)
                        Text("All covered", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Bento.Lime)
                        Text("Every account we can see has enough for what's due.", style = MaterialTheme.typography.bodyMedium, color = glass.heroMuted)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Last 6 months, and the next 5 weeks", style = MaterialTheme.typography.labelMedium, color = glass.heroMuted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GuardStat("${r.bounceCount}", "bounces", Modifier.weight(1f), if (r.bounceCount > 0) Bento.Coral else Bento.Bone)
                    GuardStat(Fmt.compact(r.charges), "in charges", Modifier.weight(1f))
                    GuardStat("$debits", "EMIs ahead", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GuardStat(value: String, label: String, modifier: Modifier, color: Color = Bento.Bone) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Bento.Bone.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGlass.current.heroMuted, maxLines = 1)
    }
}

@Composable
private fun PlanCard(p: AccountPlan, r: BounceGuardReport, onOpenLoan: (Long) -> Unit, onChoose: (Long, String?) -> Unit, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val a = p.account
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(a?.bank), Lucide.Landmark, p.level.fill, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a?.label ?: "Account not known", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    a?.let { "${Fmt.money(it.balance)} · ${seen(it, r.today)}" } ?: "We haven't seen these EMIs leave an account yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
            SmallChip(p.level.chip, p.level.fill, Bento.Ink)
        }
        Spacer(Modifier.height(14.dp))
        var left = a?.balance ?: 0.0
        p.debits.forEach { d ->
            left -= d.amount
            val after = left
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .then(if (d.loanId != null) Modifier.clickable { onOpenLoan(d.loanId) } else Modifier)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (d.overdue) Bento.Coral else MaterialTheme.colorScheme.surfaceContainerHighest),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("${d.date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, lineHeight = 18.sp)
                    Text(Fmt.monthShort(d.date), style = MaterialTheme.typography.labelSmall, lineHeight = 12.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            d.overdue -> "Overdue · the lender will try again"
                            d.expected -> "Usually debited around now"
                            else -> "Auto-debit"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("−${Fmt.money(d.amount)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
                    if (a != null) {
                        Text(
                            if (after < -0.5) "short ${Fmt.money(-after)}" else "leaves ${Fmt.money(after)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (after < -0.5) Bento.CoralDeep else muted,
                        )
                    }
                }
            }
        }
        when {
            a == null -> {
                Spacer(Modifier.height(8.dp))
                val loanIds = p.debits.mapNotNull { it.loanId }
                if (r.accounts.isEmpty() || loanIds.isEmpty()) {
                    Text("No bank balances read yet. They appear once your bank sends a debit alert.", style = MaterialTheme.typography.bodySmall, color = muted)
                } else {
                    Text("Which account are they debited from?", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.accounts.forEach { acct ->
                            Text(
                                acct.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .clickable { loanIds.forEach { onChoose(it, acct.key) } }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }
            p.level == GuardLevel.SHORT -> {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Bento.Coral).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Lucide.ArrowRight, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Move ${Fmt.money(p.shortfall)} in " + (p.moveBy?.takeIf { it.isAfter(r.today) }?.let { "by ${dayFmt.format(it)}" } ?: "today"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        color = Bento.Ink,
                    )
                }
                p.incoming?.let { inc ->
                    Spacer(Modifier.height(8.dp))
                    val covers = inc.amount >= p.shortfall
                    Text(
                        "${inc.source} (${Fmt.compact(inc.amount)}) is due on ${shortFmt.format(inc.date)}. " +
                            if (covers) "If it lands in this account first, you're covered." else "Even if it lands here, it covers only ${Fmt.money(inc.amount)} of this.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
            }
        }
        val picked = p.debits.mapNotNull { it.loanId }.filter { it in r.chosen }
        if (a != null && picked.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "You picked this account. Not right?",
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { picked.forEach { onChoose(it, null) } }.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RecordList(r: BounceGuardReport, modifier: Modifier) {
    val months = (5 downTo 0).map { YearMonth.from(r.today).minusMonths(it.toLong()) }
    BentoTile(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 18.dp) {
        r.records.forEachIndexed { i, rec ->
            if (i > 0) Spacer(Modifier.height(14.dp))
            RecordRow(rec, months)
        }
    }
}

@Composable
private fun RecordRow(rec: BounceRecord, months: List<YearMonth>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hit = rec.bounces.map(YearMonth::from).toSet()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rec.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    if (rec.count > 0) Fmt.plural(rec.count, "bounce") else "no bounces",
                    rec.charges.takeIf { it > 0 }?.let { "${Fmt.money(it)} in charges" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = if (rec.count > 0) Bento.CoralDeep else muted,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            months.forEach { m ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(16.dp).clip(CircleShape)
                            .background(if (m in hit) Bento.Coral else MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                    Text(Fmt.monthShort(m.atDay(1)).take(1), style = MaterialTheme.typography.labelSmall, color = muted, fontSize = 10.sp)
                }
            }
        }
    }
}

/** Advice drawn from the user's own pattern, most useful first. */
private fun tips(r: BounceGuardReport, s: FinanceSummary?): List<String> {
    val out = mutableListOf<String>()
    val worst = r.records.firstOrNull { it.count >= 2 && it.loanId != null }
    val loan = worst?.let { w -> s?.loans?.firstOrNull { it.loan.id == w.loanId }?.loan }
    val payday = s?.incomes?.filter { it.amount > 0 }?.maxByOrNull { it.amount }?.creditDay
    if (worst != null && loan != null) {
        out += if (payday != null && loan.dueDay < payday) {
            "${loan.name} is debited on the ${Fmt.ordinal(loan.dueDay)} but your pay arrives on the ${Fmt.ordinal(payday)}. Ask ${loan.lender.ifBlank { "the lender" }} to move the due date to the ${Fmt.ordinal(minOf(payday + 2, 28))}. Many lenders allow it."
        } else {
            "${worst.name} bounced ${worst.count} times. Ask the lender to move the due date to two or three days after your pay arrives. Many lenders allow it."
        }
    }
    r.plans.firstOrNull { it.level == GuardLevel.SHORT && it.account != null }?.let { p ->
        out += "Set a standing instruction in your salary account to send ${Fmt.money(p.needed)} to ${p.account!!.label} on payday. Then the EMIs find the money there."
    }
    if (r.charges > 0) {
        out += "Bounces have cost you ${Fmt.money(r.charges)} in charges in six months, on top of penal interest. Missed EMIs are also reported to the credit bureaus."
    }
    return out.take(3)
}

@Composable
private fun TipsTile(tips: List<String>, modifier: Modifier) {
    BentoTile(modifier.fillMaxWidth(), color = Pastel.Lavender, contentColor = Bento.Ink, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("STOP THE NEXT ONE", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
        }
        tips.forEachIndexed { i, t ->
            Spacer(Modifier.height(12.dp))
            Row {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = Bento.Lime, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(10.dp))
                Text(t, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AccountList(r: BounceGuardReport) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val loansByAccount = r.payFrom.entries.groupBy({ it.value.key }, { it.key })
    BentoTile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, padding = 16.dp) {
        r.accounts.forEachIndexed { i, a ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            val pays = loansByAccount[a.key].orEmpty().mapNotNull { r.loanNames[it] }
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandOrIcon(listOf(a.bank), Lucide.Landmark, Pastel.Sky, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                    Text(
                        seen(a, r.today).replaceFirstChar { it.uppercase() } + if (pays.isNotEmpty()) " · pays ${pays.joinToString(", ")}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        maxLines = 2,
                    )
                }
                Text(Fmt.money(a.balance), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
            }
        }
    }
}

// ---------------- Loan detail ----------------

/** "Pays from HSBC ··5006": which account this loan's EMI comes out of, and whether it will clear. */
@Composable
fun PaysFromTile(r: BounceGuardReport, loanId: Long, onChoose: (Long, String?) -> Unit, modifier: Modifier = Modifier) {
    val a = r.payFrom[loanId]
    val p = r.planFor(loanId)
    val rec = r.recordFor(loanId)
    if (r.accounts.isEmpty() && rec == null) return
    var menu by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val sub = when {
        a == null -> "Tap to choose the account this EMI is debited from"
        p?.level == GuardLevel.SHORT -> "${Fmt.money(a.balance)} there · short ${Fmt.money(p.shortfall)} by ${shortFmt.format(p.firstMiss!!.date)}"
        p?.level == GuardLevel.TIGHT -> "${Fmt.money(a.balance)} there · only just covers it"
        p != null -> "${Fmt.money(a.balance)} there · covers the EMI on ${shortFmt.format(p.debits.first { it.loanId == loanId }.date)}"
        else -> "${Fmt.money(a.balance)} · ${seen(a, r.today)}"
    } + if (loanId in r.chosen) " · picked by you" else ""
    Box(modifier.fillMaxWidth()) {
        BentoTile(Modifier.fillMaxWidth(), onClick = { menu = true }, onClickLabel = "Choose the account", padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandOrIcon(listOf(a?.bank), Lucide.Landmark, p?.level?.fill ?: Pastel.Sand, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pays from", style = MaterialTheme.typography.labelMedium, color = muted)
                    Text(a?.label ?: "Not known yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = muted)
                }
                Icon(Lucide.ChevronDown, contentDescription = null, tint = muted)
            }
            if (rec != null && (rec.count > 0 || rec.charges > 0)) {
                Spacer(Modifier.height(10.dp))
                Text(
                    listOfNotNull(
                        if (rec.count > 0) "Bounced ${Fmt.plural(rec.count, "time")} in 6 months" else null,
                        rec.charges.takeIf { it > 0 }?.let { "${Fmt.money(it)} in charges" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Bento.CoralDeep,
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            r.accounts.forEach { acct ->
                val current: (@Composable () -> Unit)? =
                    if (acct.key == a?.key) { { Icon(Lucide.Check, contentDescription = "Current") } } else null
                DropdownMenuItem(
                    text = { Text("${acct.label} · ${Fmt.compact(acct.balance)}") },
                    onClick = {
                        menu = false
                        onChoose(loanId, acct.key)
                    },
                    leadingIcon = current,
                )
            }
            DropdownMenuItem(
                text = { Text("Work it out from my messages") },
                onClick = {
                    menu = false
                    onChoose(loanId, null)
                },
            )
        }
    }
}

/** For the reminder worker: the notification text for an account about to fall short. */
object GuardText {
    fun title(p: AccountPlan, today: LocalDate): String = headline(p, today)

    fun body(p: AccountPlan, today: LocalDate): String {
        val a = p.account ?: return ""
        val miss = p.firstMiss ?: return ""
        return "${names(p)} ${if (p.debits.size > 1) "take" else "takes"} ${Fmt.money(p.needed)} from ${a.label}, from ${shortFmt.format(miss.date)}. " +
            "Last balance ${Fmt.money(a.balance)}, ${seen(a, today)}."
    }
}
