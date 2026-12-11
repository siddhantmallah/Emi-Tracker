@file:OptIn(ExperimentalLayoutApi::class)

package com.loanly.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loanly.app.data.CardBill
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CardPayment
import com.loanly.app.data.CreditCard
import com.loanly.app.domain.BillState
import com.loanly.app.domain.CardFees
import com.loanly.app.domain.CardInsights
import com.loanly.app.domain.CardSpend
import com.loanly.app.domain.CardStatement
import com.loanly.app.domain.CardStatus
import com.loanly.app.domain.CardTracker
import com.loanly.app.domain.CardsOverview
import com.loanly.app.domain.FeeWaiver
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.FoundCard
import com.loanly.app.domain.NudgeAction
import com.loanly.app.scan.CardCatalog
import com.loanly.app.scan.Lenders
import com.loanly.app.scan.ScannedCard
import com.loanly.app.scan.SensitiveText
import com.loanly.app.ui.components.*
import com.loanly.app.ui.components.DropdownInput
import com.loanly.app.ui.components.FeeWaiverTile
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import com.loanly.app.ui.theme.Pastel
import com.loanly.app.util.Fmt
import com.loanly.app.util.MonthDays
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Cards tab
// ---------------------------------------------------------------------------------------------

@Composable
fun CardsScreen(
    overview: CardsOverview?,
    summary: FinanceSummary?,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onAddFound: (FoundCard) -> Unit,
    onNudge: (NudgeAction) -> Unit,
) {
    LoanlyScaffold(
        title = "Cards",
        actions = { HeaderAddButton(listOf(GooAction("Add card", Lucide.CreditCard, onAdd)), contentDescription = "Add card") },
    ) { padding ->
        when {
            overview == null -> LoadingBox(padding)
            overview.cards.isEmpty() && overview.found.isEmpty() -> CardsEmpty(padding, onAdd)
            else -> {
                val today = LocalDate.now()
                val nudges = remember(overview, summary, Fmt.region) { CardInsights.nudges(overview, summary, today) }
                LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (overview.cards.isNotEmpty()) item("hero") { DuesHero(overview, Modifier.popIn(0)) }
                    if (nudges.isNotEmpty()) item("nudges") { ContextRail(nudges, onNudge) }
                    if (overview.found.isNotEmpty()) item("found") { FoundCards(overview.found, onAddFound) }
                    items(overview.cards.sortedWith(cardOrder), key = { it.card.id }) { s ->
                        CardTile(s, onClick = { onOpen(s.card.id) }, modifier = Modifier.animateItem())
                    }
                }
            }
        }
    }
}

/** Overdue first, then by due date; paid and bill-less cards last. */
private val cardOrder = compareByDescending<CardStatus> { it.state == BillState.OVERDUE }
    .thenByDescending { it.isDue }
    .thenBy { it.daysToDue ?: Long.MAX_VALUE }

@Composable
private fun CardsEmpty(padding: PaddingValues, onAdd: () -> Unit) {
    Column(Modifier.padding(padding).fillMaxSize(), verticalArrangement = Arrangement.Center) {
        val preview = CreditCard(issuer = "HDFC Bank", name = "Your card", last4 = "4821", network = CardNetwork.VISA, design = "lime")
        Box(Modifier.padding(horizontal = 48.dp).graphicsLayer { rotationZ = -4f }) { CreditCardFace(preview, shine = true) }
        EmptyState(
            Lucide.CreditCard, "Track your credit cards",
            "Budgee reads your card bills, payments and spends from bank SMS, so you see every due date and never pay a late fee.",
        ) {
            InkButton("Add a card", onAdd, icon = Lucide.Plus)
        }
    }
}

@Composable
private fun DuesHero(o: CardsOverview, modifier: Modifier = Modifier) {
    val next = o.next
    val accent = urgencyColor(next?.let { CardTracker.urgency(it) } ?: 0f)
    BentoTile(modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (o.totalDue > 0) "Total due across ${Fmt.plural(o.cards.count { it.isDue }, "card")}" else "Card bills",
                style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.7f), modifier = Modifier.weight(1f),
            )
            if (next != null) DueChip(next)
        }
        Spacer(Modifier.height(4.dp))
        if (o.totalDue > 0) {
            CountUpText(o.totalDue, Fmt::money, MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold), color = Bento.Bone)
            if (o.minDue > 0) Text("Minimum to stay on time: ${Fmt.money(o.minDue)}", style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.7f))
        } else {
            // "All paid" only once a bill has come in and been cleared.
            val anyBill = o.cards.any { it.state != BillState.NO_BILL }
            Text(
                if (anyBill) "All paid" else "No bills yet",
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
                color = if (anyBill) urgencyColor(0f) else Bento.Bone,
            )
        }
        o.utilization?.let { u ->
            Spacer(Modifier.height(14.dp))
            Row {
                Text("Limit used", style = MaterialTheme.typography.labelMedium, color = Bento.Bone.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                Text("${(u * 100).roundToInt()}% of ${Fmt.compact(o.totalLimit)}", style = MaterialTheme.typography.labelMedium, color = Bento.Bone)
            }
            Spacer(Modifier.height(6.dp))
            UsageBar(u.toFloat(), Modifier.fillMaxWidth())
        }
        if (next != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Next: ${CardTracker.cardTitle(next.card)} · ${Fmt.money(next.leftToPay)} ${CardTracker.dueLabel(next).replaceFirstChar { it.lowercase() }}",
                style = MaterialTheme.typography.bodyMedium, color = accent, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** How much of a limit is used: green to 30%, amber to 60%, coral above. */
@Composable
private fun UsageBar(u: Float, modifier: Modifier = Modifier, track: Color = Color.White.copy(alpha = 0.12f)) {
    val anim by animateFloatAsState(u.coerceIn(0f, 1f), tween(900), label = "usage")
    val color = when {
        u <= 0.3f -> urgencyColor(0f)
        u <= 0.6f -> Bento.Amber
        else -> Bento.Coral
    }
    Box(modifier.height(8.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(anim).fillMaxHeight().clip(CircleShape).background(color))
        // The 30% mark lenders like to see.
        Box(Modifier.fillMaxWidth(0.3f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.5f)))
        }
    }
}

/** The due chip: its colour moves from green through lime, amber and coral to red as the day nears. */
@Composable
fun DueChip(s: CardStatus, modifier: Modifier = Modifier) {
    val u = CardTracker.urgency(s)
    val target = urgencyColor(u)
    val color by animateColorAsState(target, tween(600), label = "due")
    // Read inside the dot's layer, so the pulse doesn't recompose the chip.
    val pulse = if (s.state == BillState.OVERDUE || (s.isDue && (s.daysToDue ?: 9) <= 1)) {
        rememberInfiniteTransition(label = "pulse").animateFloat(1f, 0.55f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    } else null
    Row(
        modifier.clip(CircleShape).background(color.copy(alpha = 0.18f)).border(1.dp, color.copy(alpha = 0.5f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).graphicsLayer { alpha = pulse?.value ?: 1f }.clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(CardTracker.dueLabel(s), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun CardTile(s: CardStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val glow = if (s.isDue) urgencyColor(CardTracker.urgency(s)) else null
    BentoTile(modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Open ${CardTracker.cardTitle(s.card)}", padding = 14.dp) {
        CreditCardFace(s.card, network = s.network, glow = glow)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (s.state) {
                        BillState.NO_BILL -> "Spent this cycle"
                        BillState.PAID -> "Bill paid · spent since"
                        else -> "Left to pay"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    Fmt.money(if (s.isDue) s.leftToPay else s.unbilled),
                    style = MaterialTheme.typography.headlineSmall, fontFamily = Grotesk, fontWeight = FontWeight.Bold,
                )
            }
            DueChip(s)
        }
        val min = s.bill?.minDue
        if (s.isDue && min != null && s.state != BillState.MIN_PAID) {
            Text("Minimum ${Fmt.money(min.coerceAtMost(s.leftToPay))} · due ${Fmt.date(s.bill.dueDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        s.utilization?.let { u ->
            Spacer(Modifier.height(10.dp))
            UsageBar(u.toFloat(), Modifier.fillMaxWidth(), track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Spacer(Modifier.height(4.dp))
            Text("${(u * 100).roundToInt()}% of ${Fmt.money(s.limit!!)} limit used", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FoundCards(found: List<FoundCard>, onAdd: (FoundCard) -> Unit) {
    BentoTile(Modifier.fillMaxWidth(), color = Bento.Lavender, contentColor = Bento.Ink) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.Sparkles, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Found ${found.size} card${if (found.size == 1) "" else "s"} in your messages",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f),
            )
            if (found.size > 1) TextButton(onClick = { found.forEach(onAdd) }) { Text("Add all", color = Bento.Ink, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(6.dp))
        found.take(6).forEach { f ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandOrIcon(listOf(f.issuer), Lucide.CreditCard, Color.White, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(listOfNotNull(f.issuer, f.name).joinToString(" "), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(f.last4?.let { "•••• $it" }, f.network?.label, f.limit?.let { "limit ${Fmt.compact(it)}" }, "${f.messages} message${if (f.messages == 1) "" else "s"}").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Bento.Ink.copy(alpha = 0.7f),
                    )
                }
                Button(onClick = { onAdd(f) }, colors = ButtonDefaults.buttonColors(containerColor = Bento.Ink, contentColor = Bento.Lime)) { Text("Add") }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// One card
// ---------------------------------------------------------------------------------------------

@Composable
fun CardDetailScreen(
    status: CardStatus?,
    overview: CardsOverview?,
    summary: FinanceSummary?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onPay: (CardPayment) -> Unit,
    onDeletePayment: (Long) -> Unit,
    onSaveBill: (CardBill) -> Unit,
    onDeleteBill: (Long) -> Unit,
    onNudge: (NudgeAction) -> Unit,
    waiver: FeeWaiver? = null,
) {
    LoanlyScaffold(
        title = status?.let { CardTracker.cardTitle(it.card) } ?: "Card",
        onBack = onBack,
        actions = { IconButton(onClick = onEdit) { Icon(Lucide.Pencil, contentDescription = "Edit card") } },
    ) { padding ->
        if (status == null) {
            LoadingBox(padding)
            return@LoanlyScaffold
        }
        val s = status
        val today = LocalDate.now()
        var payPart by remember { mutableStateOf(false) }
        var editBill by remember { mutableStateOf(false) }
        val nudges = remember(overview, summary, Fmt.region) {
            overview?.let { o -> CardInsights.nudges(o, summary, today).filter { n -> n.action == NudgeAction.OpenCard(s.card.id) } }.orEmpty()
                .map { if (it.action == NudgeAction.OpenCard(s.card.id)) it.copy(action = null, actionLabel = null) else it }
        }
        val cycle = s.spends.filter { it.on >= s.cycleStart }

        LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item("face") {
                Box(Modifier.padding(horizontal = 8.dp).popIn(0)) {
                    CreditCardFace(s.card, network = s.network, glow = if (s.isDue) urgencyColor(CardTracker.urgency(s)) else null, shine = true)
                }
            }
            item("bill") { BillTile(s, onMarkPaid = { onPay(CardPayment(cardId = s.card.id, paidOn = today, amount = s.leftToPay, note = "Marked paid")) }, onPayPart = { payPart = true }, onEditBill = { editBill = true }) }
            if (nudges.isNotEmpty()) item("nudges") { ContextRail(nudges, onNudge, title = "About this card") }
            item("limit") { LimitTile(s) }
            item("fee") { FeeWaiverTile(waiver, remember(s.card) { CardFees.terms(s.card) }, today, onEdit) }
            item("spent-title") {
                SectionTitle("Spent this cycle · ${Fmt.money(cycle.sumOf { it.amount })}")
                Text(
                    "Since ${Fmt.date(s.cycleStart)}" + (s.nextStatement?.let { " · statement ${Fmt.date(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (cycle.isEmpty()) {
                item("spent-none") {
                    Text(
                        if (s.card.last4.isBlank()) "Add the card's last 4 digits so its spends can be matched from your SMS."
                        else "No spends on this card since the statement.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item("top-payees") { TopPayees(cycle) }
                items(cycle.take(40), key = { "spend-${it.messageId}" }) { t ->
                    SpendRow(t.payee, t.on, t.amount)
                }
            }
            if (s.payments.isNotEmpty()) {
                item("pay-title") { SectionTitle("Payments") }
                items(s.payments.take(12), key = { "pay-${it.key}" }) { p ->
                    PaymentRow(p.on, p.amount, p.fromSms, onDelete = p.paymentId?.let { id -> { onDeletePayment(id) } })
                }
            }
            if (s.statements.size > 1) {
                item("hist-title") { SectionTitle("Past bills") }
                items(s.statements.drop(1).take(6), key = { "bill-${it.dueDate}" }) { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Lucide.ReceiptText, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Due ${Fmt.date(b.dueDate)}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(Fmt.money(b.totalDue), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (payPart) {
            AmountDialog(
                title = "Record a payment",
                label = "Amount paid",
                initial = s.bill?.minDue?.coerceAtMost(s.leftToPay)?.takeIf { s.state == BillState.UNPAID || s.state == BillState.OVERDUE },
                onDismiss = { payPart = false },
                onSave = { amount, date -> onPay(CardPayment(cardId = s.card.id, paidOn = date, amount = amount)); payPart = false },
            )
        }
        if (editBill) {
            BillDialog(
                cardId = s.card.id, existing = s.bill?.takeIf { !it.fromSms }?.let { b ->
                    CardBill(id = b.billId!!, cardId = s.card.id, dueDate = b.dueDate, totalDue = b.totalDue, minDue = b.minDue, statementDate = b.statementDate)
                },
                fromSms = s.bill?.takeIf { it.fromSms },
                defaultDue = s.card.dueDay?.let { d -> MonthDays.onOrAfter(d, today) } ?: today.plusDays(15),
                onDismiss = { editBill = false },
                onSave = { onSaveBill(it); editBill = false },
                onDelete = { onDeleteBill(it); editBill = false },
            )
        }
    }
}

@Composable
private fun BillTile(s: CardStatus, onMarkPaid: () -> Unit, onPayPart: () -> Unit, onEditBill: () -> Unit) {
    val bill = s.bill
    val color = urgencyColor(CardTracker.urgency(s))
    BentoTile(Modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                bill?.let { CardTracker.statementOf(it).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " bill" } ?: "No bill yet",
                style = MaterialTheme.typography.labelLarge, color = Bento.Bone.copy(alpha = 0.7f), modifier = Modifier.weight(1f),
            )
            DueChip(s)
        }
        Spacer(Modifier.height(6.dp))
        if (bill == null) {
            Text(
                "When the statement SMS arrives, the bill shows here. You can also enter it yourself.",
                style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onEditBill, modifier = Modifier.fillMaxWidth()) { Text("Enter a bill", color = Bento.Bone) }
            return@BentoTile
        }
        CountUpText(
            if (s.state == BillState.PAID) bill.totalDue else s.leftToPay, Fmt::money,
            MaterialTheme.typography.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
            color = if (s.state == BillState.PAID) color else Bento.Bone,
        )
        Text(
            buildString {
                if (s.state == BillState.PAID) append("Paid in full") else {
                    append("Due ${Fmt.date(bill.dueDate)}")
                    bill.minDue?.let { append(" · min ${Fmt.money(it)}") }
                }
                if (s.paidTowardsBill > 0 && s.state != BillState.PAID) append(" · ${Fmt.money(s.paidTowardsBill)} paid")
            },
            style = MaterialTheme.typography.bodyMedium, color = Bento.Bone.copy(alpha = 0.75f),
        )
        if (bill.totalDue > 0) {
            Spacer(Modifier.height(12.dp))
            val paid by animateFloatAsState((s.paidTowardsBill / bill.totalDue).toFloat().coerceIn(0f, 1f), tween(900), label = "paid")
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(paid).fillMaxHeight().clip(CircleShape).background(urgencyColor(0f)))
                bill.minDue?.let { m ->
                    Box(Modifier.fillMaxWidth((m / bill.totalDue).toFloat().coerceIn(0.02f, 1f)).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.width(2.dp).fillMaxHeight().background(Bento.Amber))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (s.state != BillState.PAID) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onMarkPaid, modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Bento.Lime, contentColor = Bento.Ink),
                ) { Text("Mark paid", fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onPayPart, modifier = Modifier.weight(1f).height(48.dp)) { Text("Paid part", color = Bento.Bone) }
            }
        }
        TextButton(onClick = onEditBill, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (bill.fromSms) "Bill from your SMS · correct it" else "Edit this bill", color = Bento.Bone.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun LimitTile(s: CardStatus) {
    val limit = s.limit
    BentoTile(Modifier.fillMaxWidth()) {
        if (limit == null) {
            Text("Credit limit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            Text(
                "Add the limit on the edit page to see how much you're using. Under 30% helps your credit score." +
                    (s.availableLimit?.let { " Your bank last said ${Fmt.money(it)} is available." } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@BentoTile
        }
        val u = s.utilization ?: 0.0
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Using", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.money(s.owed), style = MaterialTheme.typography.headlineSmall, fontFamily = Grotesk, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Available", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.money(s.availableLimit ?: (limit - s.owed).coerceAtLeast(0.0)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
        UsageBar(u.toFloat(), Modifier.fillMaxWidth(), track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        Spacer(Modifier.height(6.dp))
        Text(
            "${(u * 100).roundToInt()}% of ${Fmt.money(limit)}" + if (u > 0.3) " · aim for under 30%" else " · healthy",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** This cycle's biggest payees as logo chips. */
@Composable
private fun TopPayees(spends: List<CardSpend>) {
    val top = remember(spends) { CardInsights.topPayees(spends).take(6) }
    if (top.size < 2) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        top.forEach { (payee, total) ->
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandOrIcon(listOf(payee), Lucide.Store, Pastel.forKey(payee), size = 28.dp)
                Spacer(Modifier.width(8.dp))
                Text(Brands.displayName(payee), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Text(Fmt.compact(total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SpendRow(payee: String?, on: LocalDate, amount: Double) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandOrIcon(listOf(payee), Lucide.ShoppingBag, Pastel.forKey(payee ?: "card"), size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(payee?.let(Brands::displayName) ?: "Card spend", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Fmt.date(on), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(Fmt.money(amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PaymentRow(on: LocalDate, amount: Double, fromSms: Boolean, onDelete: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(urgencyColor(0f).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(Lucide.CircleCheck, contentDescription = null, tint = urgencyColor(0f), modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Paid ${Fmt.money(amount)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("${Fmt.date(on)} · ${if (fromSms) "confirmed by SMS" else "added by you"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Lucide.Undo, contentDescription = "Remove this payment") }
    }
}

@Composable
private fun AmountDialog(title: String, label: String, initial: Double?, onDismiss: () -> Unit, onSave: (Double, LocalDate) -> Unit) {
    var amount by rememberSaveable { mutableStateOf(initial?.let(Fmt::plain) ?: "") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    val value = Fmt.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(amount, { amount = it }, label, prefix = Fmt.symbol + " ")
                DateInput("Paid on", date, { date = it })
            }
        },
        confirmButton = { TextButton(onClick = { value?.takeIf { it > 0 }?.let { onSave(it, date) } }, enabled = (value ?: 0.0) > 0) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BillDialog(
    cardId: Long,
    existing: CardBill?,
    fromSms: CardStatement?,
    defaultDue: LocalDate,
    onDismiss: () -> Unit,
    onSave: (CardBill) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val seed = existing?.let { Triple(it.totalDue, it.minDue, it.dueDate) } ?: fromSms?.let { Triple(it.totalDue, it.minDue, it.dueDate) }
    var total by rememberSaveable { mutableStateOf(seed?.first?.let(Fmt::plain) ?: "") }
    var min by rememberSaveable { mutableStateOf(seed?.second?.let(Fmt::plain) ?: "") }
    var due by rememberSaveable { mutableStateOf(seed?.third ?: defaultDue) }
    val t = Fmt.parse(total)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Enter the bill" else "Edit the bill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(total, { total = it }, "Total due", prefix = Fmt.symbol + " ")
                NumberInput(min, { min = it }, "Minimum due (optional)", prefix = Fmt.symbol + " ")
                DateInput("Due date", due, { due = it })
                if (fromSms != null && existing == null) {
                    Text("This replaces the bill read from your SMS.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    t?.takeIf { it > 0 }?.let {
                        onSave(CardBill(id = existing?.id ?: 0, cardId = cardId, dueDate = due, totalDue = it, minDue = Fmt.parse(min), statementDate = existing?.statementDate ?: fromSms?.statementDate))
                    }
                },
                enabled = (t ?: 0.0) > 0,
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onDelete(existing.id) }) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Add / edit
// ---------------------------------------------------------------------------------------------

private val commonIssuers = listOf(
    "HDFC Bank", "SBI Card", "ICICI Bank", "Axis Bank", "Kotak Bank", "IDFC First Bank", "AU Bank", "IndusInd Bank",
    "Yes Bank", "RBL Bank", "American Express", "HSBC", "Standard Chartered", "Federal Bank", "Bank of Baroda", "OneCard",
)

@Composable
fun CardEditScreen(
    existing: CreditCard?,
    onBack: () -> Unit,
    onSave: (CreditCard) -> Unit,
    onDelete: (CreditCard) -> Unit,
    onScan: () -> Unit = {},
    scanned: ScannedCard? = null,
    onScanUsed: () -> Unit = {},
) {
    var issuer by rememberSaveable { mutableStateOf(existing?.issuer ?: "") }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var last4 by rememberSaveable { mutableStateOf(existing?.last4 ?: "") }
    // Unknown until the user picks one or a scan reads it.
    var network by rememberSaveable { mutableStateOf(existing?.network ?: CardNetwork.OTHER) }
    var limit by rememberSaveable { mutableStateOf(existing?.creditLimit?.let(Fmt::plain) ?: "") }
    var statementDay by rememberSaveable { mutableStateOf(existing?.statementDay?.toString() ?: "") }
    var dueDay by rememberSaveable { mutableStateOf(existing?.dueDay?.toString() ?: "") }
    var design by rememberSaveable { mutableStateOf(existing?.design ?: "") }
    var annualFee by rememberSaveable { mutableStateOf(existing?.annualFee?.let(Fmt::plain) ?: "") }
    var waiverSpend by rememberSaveable { mutableStateOf(existing?.feeWaiverSpend?.let(Fmt::plain) ?: "") }
    var feeMonth by rememberSaveable { mutableStateOf(existing?.feeMonth) }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(scanned) {
        val s = scanned ?: return@LaunchedEffect
        last4 = s.last4
        if (s.network != CardNetwork.OTHER) network = s.network
        s.issuer?.let { issuer = it }
        s.name?.let { name = it }
        onScanUsed()
    }

    val errors = buildMap {
        if (issuer.isBlank()) put("issuer", "Which bank issued the card?")
        if (last4.isNotBlank() && !Regex("""\d{4}""").matches(last4)) put("last4", "Four digits")
        statementDay.toIntOrNull()?.let { if (it !in 1..31) put("statement", "Day between 1 and 31") }
        dueDay.toIntOrNull()?.let { if (it !in 1..31) put("due", "Day between 1 and 31") }
    }
    fun err(k: String) = if (showErrors) errors[k] else null
    val card = CreditCard(
        id = existing?.id ?: 0, issuer = issuer.trim().ifBlank { "Your bank" }, name = name.trim(), last4 = last4.trim(), network = network,
        creditLimit = Fmt.parse(limit), statementDay = statementDay.toIntOrNull(), dueDay = dueDay.toIntOrNull(), design = design,
        notes = existing?.notes.orEmpty(),
        annualFee = Fmt.parse(annualFee), feeWaiverSpend = Fmt.parse(waiverSpend), feeMonth = feeMonth,
    )

    LoanlyScaffold(
        title = if (existing == null) "Add card" else "Edit card",
        onBack = onBack,
        actions = { if (existing != null) IconButton(onClick = { confirmDelete = true }) { Icon(Lucide.Trash, contentDescription = "Delete card") } },
    ) { padding ->
        FormColumn(padding) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { CreditCardFace(card, shine = true) }
            ScanCardTile(existing == null, onScan)

            // A card number typed into a text field is masked as it is typed, so it never sits in saved state.
            TextInput(issuer, { issuer = SensitiveText.scrub(it) }, "Bank", error = err("issuer"))
            val issuerHints = remember(issuer) { commonIssuers.filter { issuer.isBlank() || (it.contains(issuer, true) && !it.equals(issuer, true)) }.take(8) }
            SuggestionChips(issuerHints, { issuer = it })

            TextInput(name, { name = SensitiveText.scrub(it) }, "Card name (optional)", supporting = "Regalia, Amazon Pay, SimplyCLICK…")
            val nameHints = remember(issuer, name) { CardCatalog.namesFor(Lenders.fromText(issuer) ?: issuer).filter { name.isBlank() || it.contains(name, true) && !it.equals(name, true) }.take(8) }
            SuggestionChips(nameHints, { picked ->
                name = picked
                CardCatalog.models.firstOrNull { it.name == picked }?.network?.let { network = it }
            })

            NumberInput(
                last4, { last4 = it.filter(Char::isDigit).take(4) }, "Last 4 digits", decimal = false, error = err("last4"),
                supporting = "Matches your bank's SMS to this card. Budgee never needs the full number.",
            )

            FieldLabel("Network")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardNetwork.entries.forEach { n ->
                    FilterChip(selected = network == n, onClick = { network = n }, label = { Text(n.label) })
                }
            }

            NumberInput(limit, { limit = it }, "Credit limit (optional)", prefix = Fmt.symbol + " ", supporting = "Shows how much of it you're using")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(statementDay, { statementDay = it }, "Statement day", Modifier.weight(1f), decimal = false, error = err("statement"))
                NumberInput(dueDay, { dueDay = it }, "Due day", Modifier.weight(1f), decimal = false, error = err("due"))
            }

            FieldLabel("Annual fee")
            val usual = remember(issuer, name) { CardFees.terms(card.copy(annualFee = null, feeWaiverSpend = null)) }
            Text(
                when {
                    usual.free -> "$name is usually lifetime free. Set a fee only if your bank charges one."
                    usual.fee != null -> "Usually ${Fmt.money(usual.fee)} a year" + (usual.waiverSpend?.let { ", waived when you spend ${Fmt.compact(it)} in the card year" } ?: ", with no spend waiver") + ". Leave blank to use that, or enter your card's terms."
                    else -> "Budgee warns when the spend that waives the fee is within reach, and when it isn't worth chasing."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(annualFee, { annualFee = it }, "Fee a year", Modifier.weight(1f), prefix = Fmt.symbol + " ")
                NumberInput(waiverSpend, { waiverSpend = it }, "Waived at spend", Modifier.weight(1f), prefix = Fmt.symbol + " ")
            }
            DropdownInput(
                "Month the fee is charged", listOf<Int?>(null) + (1..12).toList(), feeMonth,
                { m -> m?.let { Month.of(it).getDisplayName(TextStyle.FULL, Locale.getDefault()) } ?: "Not sure (found from the fee SMS)" },
                { feeMonth = it },
            )

            FieldLabel("Look")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FinishSwatch(null, design.isBlank()) { design = "" }
                CardFinishes.choices.forEach { f -> FinishSwatch(f, design == f.key) { design = f.key } }
            }

            Spacer(Modifier.height(4.dp))
            InkButton(if (existing == null) "Save card" else "Update card", {
                showErrors = true
                if (errors.isEmpty()) onSave(card.copy(issuer = issuer.trim()))
            })
        }
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this card?") },
            text = { Text("Its entered bills and payments go too. Bank messages stay, so you can add it again later.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(existing) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** A finish to pick: a mini card in its colours. Null is "the bank's own colours". */
@Composable
private fun FinishSwatch(f: CardFinish?, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(64.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.RadioButton, onClickLabel = f?.label ?: "Bank colours", onClick = onClick),
    ) {
        Box(
            Modifier
                .size(56.dp, 36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (f == null) Brush.linearGradient(listOf(Bento.Bone, Bento.Sand))
                    else Brush.linearGradient(f.colors),
                )
                .border(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.1f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (f == null) Icon(Lucide.Landmark, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(f?.label ?: "Bank", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Fill the form from the card itself. */
@Composable
private fun ScanCardTile(adding: Boolean, onScan: () -> Unit) {
    BentoTile(Modifier.fillMaxWidth(), color = Bento.Ink, contentColor = Bento.Bone, onClick = onScan, onClickLabel = "Scan card") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Bento.Lime), contentAlignment = Alignment.Center) {
                Icon(Lucide.ScanLine, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (adding) "Scan your card" else "Scan to update", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Fills in the bank, network and last 4 digits. Read on this phone; the full number is never saved.",
                    style = MaterialTheme.typography.bodySmall, color = Bento.Bone.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Lucide.ChevronRight, contentDescription = null, tint = Bento.Lime)
        }
    }
}
