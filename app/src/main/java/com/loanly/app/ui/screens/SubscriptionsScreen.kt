package com.loanly.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.SubFlag
import com.loanly.app.domain.Subscription
import com.loanly.app.domain.SubscriptionReport
import com.loanly.app.domain.Subscriptions
import com.loanly.app.ui.components.BentoTile
import com.loanly.app.ui.components.BrandOrIcon
import com.loanly.app.ui.components.CountUpText
import com.loanly.app.ui.components.EmptyState
import com.loanly.app.ui.components.LoadingBox
import com.loanly.app.ui.components.LoanlyScaffold
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.components.SectionTitle
import com.loanly.app.ui.components.listPadding
import com.loanly.app.ui.components.popIn
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt

/** Every subscription and autopay Budgee found, what each costs, and how to stop it. */
@Composable
fun SubscriptionsScreen(report: SubscriptionReport?, autoTracking: Boolean, onBack: () -> Unit) {
    LoanlyScaffold(title = "Subscriptions & autopays", onBack = onBack) { padding ->
        when {
            report == null -> LoadingBox(padding)
            report.isEmpty -> Column(Modifier.padding(padding).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                EmptyState(
                    Lucide.Repeat, "No subscriptions found",
                    if (autoTracking) "Budgee looks for autopay set-up messages and payees that charge every month or year. None turned up in the last year."
                    else "Turn on auto-track and Budgee finds them in your bank messages: UPI autopays, card standing instructions and regular charges.",
                )
            }
            else -> SubList(report, padding)
        }
    }
}

@Composable
private fun SubList(r: SubscriptionReport, padding: PaddingValues) {
    LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("hero") {
            BentoTile(Modifier.fillMaxWidth().popIn(0), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
                Text("Recurring charges a month", style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.7f))
                CountUpText(r.monthly, Fmt::money, MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold), color = Bento.Lime)
                Text(
                    "${Fmt.money(r.monthly * 12)} a year across ${Fmt.plural(r.subs.count { it.everyMonths != null }, "subscription")}" +
                        if (r.flagged.isNotEmpty()) ". ${r.flagged.size} ${if (r.flagged.size == 1) "needs" else "need"} a look." else ".",
                    style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.85f),
                )
            }
        }
        if (r.flagged.isNotEmpty()) {
            item("flag-title") { SectionTitle("Worth a look") }
            items(r.flagged, key = { "f-" + it.key }) { SubRow(it) }
        }
        val rest = r.subs.filter { it.flags.isEmpty() }
        if (rest.isNotEmpty()) {
            item("all-title") { SectionTitle("Charging regularly") }
            items(rest, key = { "s-" + it.key }) { SubRow(it) }
        }
        item("note") {
            Text(
                "Found in your bank's SMS: autopay set-ups and payees charged on a steady monthly or yearly beat. Cancel in the service first, then remove the autopay so nothing more can be taken.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SubRow(s: Subscription) {
    var open by rememberSaveable(s.key) { mutableStateOf(false) }
    BentoTile(Modifier.fillMaxWidth().animateContentSize(), padding = 14.dp, onClick = { open = !open }, onClickLabel = "How to cancel") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOf(s.name), Lucide.Repeat, Pastel.forKey(s.key), size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (s.amount > 0) Fmt.money(s.amount) else "—", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                s.everyMonths?.let { Text(every(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        flagText(s)?.let { (text, hot) ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (hot) Bento.CoralDeep else Bento.AmberDeep))
                Spacer(Modifier.width(6.dp))
                Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (hot) Bento.CoralDeep else Bento.AmberDeep)
            }
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            Text("How to cancel", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Subscriptions.howToCancel(s).forEachIndexed { i, step ->
                Row(Modifier.padding(top = 4.dp)) {
                    Text("${i + 1}.", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(18.dp))
                    Text(step, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            Text("Tap for how to cancel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun every(months: Int) = when (months) {
    1 -> "a month"
    3 -> "a quarter"
    6 -> "every 6 months"
    else -> "a year"
}

private fun subtitle(s: Subscription): String = listOfNotNull(
    s.rail.label,
    s.nextCharge?.let { "next ${Fmt.date(it)}" } ?: s.lastCharged?.let { "last ${Fmt.date(it)}" },
).joinToString(" · ")

/** The flag in words, and whether it's urgent. */
private fun flagText(s: Subscription): Pair<String, Boolean>? = when {
    SubFlag.PRICE_UP in s.flags -> "Price up from ${Fmt.money(s.previousAmount!!)}" to true
    SubFlag.TRIAL in s.flags -> (s.nextCharge?.let { "Trial: first charge ${Fmt.date(it)}" } ?: "Autopay set up, not charged yet: often a trial") to true
    SubFlag.IDLE in s.flags -> "Never charged since ${s.setUpOn?.let(Fmt::date) ?: "set up"}, but still live" to false
    else -> null
}
