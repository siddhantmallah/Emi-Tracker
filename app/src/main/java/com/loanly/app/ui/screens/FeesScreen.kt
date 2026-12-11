package com.loanly.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.domain.Fee
import com.loanly.app.domain.FeeFinder
import com.loanly.app.domain.FeeReport
import com.loanly.app.domain.Waiver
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
import com.loanly.app.ui.components.shareText
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

/** The fees, charges and penalties banks took in the last year, and a request to reverse each one. */
@Composable
fun FeesScreen(report: FeeReport?, onBack: () -> Unit) {
    LoanlyScaffold(title = "Fees you paid", onBack = onBack) { padding ->
        when {
            report == null -> LoadingBox(padding)
            report.isEmpty -> Column(Modifier.padding(padding).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                EmptyState(
                    Lucide.ShieldCheck, "No bank fees found",
                    "Budgee looked through a year of bank messages for late fees, bounce and minimum-balance charges, card fees and markups. None turned up.",
                )
            }
            else -> FeeList(report, padding)
        }
    }
}

@Composable
private fun FeeList(report: FeeReport, padding: PaddingValues) {
    LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("hero") { FeesHero(report, Modifier.popIn(0)) }
        item("how") {
            Text(
                "Banks often reverse a late fee, bounce charge or annual fee once if you ask politely. Tap a fee to send the request from your own email or the bank's chat.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item("list-title") { SectionTitle("Every fee") }
        items(report.fees, key = { it.messageId }) { f -> FeeRow(f) }
    }
}

@Composable
private fun FeesHero(r: FeeReport, modifier: Modifier) {
    BentoTile(modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
        Text("Bank fees since ${Fmt.date(r.since)}", style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.7f))
        CountUpText(r.total, Fmt::money, MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold), color = Bento.Coral)
        val ask = r.askable
        if (ask.isNotEmpty()) {
            Text(
                "${Fmt.money(ask.sumOf { it.amount })} of it is worth asking back",
                style = MaterialTheme.typography.bodyMedium, color = Bento.Lime,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            r.byType.forEach { (type, total) ->
                Row(
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(type.label, style = MaterialTheme.typography.labelMedium, color = Bento.Bone.copy(alpha = 0.8f))
                    Spacer(Modifier.width(6.dp))
                    Text(Fmt.compact(total), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Bento.Bone)
                }
            }
        }
    }
}

@Composable
private fun FeeRow(f: Fee) {
    val context = LocalContext.current
    val askable = f.type.waiver == Waiver.OFTEN || f.type.waiver == Waiver.SOMETIMES
    BentoTile(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandOrIcon(listOfNotNull(f.bank), Lucide.ReceiptText, Pastel.forKey(f.type.name), size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(f.bank, f.tail?.let { "•••• $it" }, Fmt.date(f.on)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(Fmt.money(f.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (f.type.waiver == Waiver.NOT_A_FEE) "A yearly government insurance premium. Keep it, or stop it at your branch." else f.type.waiver.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (askable) Semantic.Good else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (askable) {
                TextButton(onClick = {
                    val (subject, body) = FeeFinder.waiverRequest(f, Fmt::money, Fmt::date)
                    shareText(context, subject, body)
                }) {
                    Icon(Lucide.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ask for it back", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
