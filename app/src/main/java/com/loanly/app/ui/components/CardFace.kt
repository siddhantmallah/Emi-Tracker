package com.loanly.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CreditCard
import com.loanly.app.domain.CardTracker
import com.loanly.app.scan.CardCatalog
import com.loanly.app.scan.Lenders
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.Grotesk
import kotlin.math.PI
import kotlin.math.sin

/** A card finish: its gradient, the ink drawn on it, and how strong the engraved lines are. */
class CardFinish(val key: String, val label: String, val colors: List<Color>, val ink: Color = Color.White, val lines: Float = 0.07f)

/**
 * Card looks. Issuer finishes follow each bank's colours; the rest are named after the card
 * families they suit. None copies a bank's artwork.
 */
object CardFinishes {
    private fun c(hex: Long) = Color(hex)

    val all: List<CardFinish> = listOf(
        CardFinish("obsidian", "Obsidian", listOf(c(0xFF2A2A2E), c(0xFF0B0B0C)), c(0xFFE8D9A8), 0.05f),
        CardFinish("graphite", "Graphite", listOf(c(0xFF4A4F57), c(0xFF1E2126))),
        CardFinish("champagne", "Champagne", listOf(c(0xFFE7D6A6), c(0xFFB39553), c(0xFF8C7440)), c(0xFF2B2210), 0.09f),
        CardFinish("platinum", "Platinum", listOf(c(0xFFEEF1F4), c(0xFFB6BEC8), c(0xFF8C96A3)), c(0xFF1E2630), 0.1f),
        CardFinish("aurora", "Aurora", listOf(c(0xFF1B3B6F), c(0xFF7B3FA0), c(0xFFE0507A))),
        CardFinish("midnight", "Midnight", listOf(c(0xFF2A3A6B), c(0xFF0F1630))),
        CardFinish("ocean", "Ocean", listOf(c(0xFF1EA0D8), c(0xFF0B3B8C))),
        CardFinish("sapphire", "Sapphire", listOf(c(0xFF2E6BD6), c(0xFF0D2B6B))),
        CardFinish("emerald", "Emerald", listOf(c(0xFF1C8C66), c(0xFF0B4D3B))),
        CardFinish("ruby", "Ruby", listOf(c(0xFFC3123B), c(0xFF6B0A1E))),
        CardFinish("burgundy", "Burgundy", listOf(c(0xFF8A1F3A), c(0xFF4A0D1E))),
        CardFinish("coral", "Coral", listOf(c(0xFFF7A36B), c(0xFFF26B4F)), c(0xFF3A1206), 0.08f),
        CardFinish("tangerine", "Tangerine", listOf(c(0xFFFFA246), c(0xFFE0441B))),
        CardFinish("violet", "Violet", listOf(c(0xFF7F4BE0), c(0xFF3B1F8C))),
        CardFinish("lime", "Lime", listOf(c(0xFFDDFF6B), Bento.Lime, c(0xFFA9D61B)), Bento.Ink, 0.08f),
        CardFinish("lavender", "Lavender", listOf(c(0xFFE9E4FF), c(0xFFB4A8FF)), Bento.Ink, 0.08f),
        // Issuer colours.
        CardFinish("hdfc", "HDFC blue", listOf(c(0xFF1C4E9A), c(0xFF0B2A5B))),
        CardFinish("sbi", "SBI blue", listOf(c(0xFF5A3D9A), c(0xFF1D2B6B))),
        CardFinish("icici", "ICICI red", listOf(c(0xFFC2521F), c(0xFF7A1F1F))),
        CardFinish("axis", "Axis burgundy", listOf(c(0xFFB0245E), c(0xFF5E0C27))),
        CardFinish("kotak", "Kotak red", listOf(c(0xFFD7262E), c(0xFF5E0A10))),
        CardFinish("idfc", "IDFC maroon", listOf(c(0xFF9C2A3C), c(0xFF3C0E15))),
        CardFinish("au", "AU purple", listOf(c(0xFF7A3FA8), c(0xFF3B1660))),
        CardFinish("yes", "Yes blue", listOf(c(0xFF1FA0E0), c(0xFF0A3E86))),
        CardFinish("indusind", "IndusInd bronze", listOf(c(0xFFA05A2C), c(0xFF4A2412))),
        CardFinish("rbl", "RBL navy", listOf(c(0xFF2C4A8C), c(0xFF121E3D))),
        CardFinish("amex", "Amex blue", listOf(c(0xFF6FA8DC), c(0xFF1F5E9E))),
        CardFinish("hsbc", "HSBC red", listOf(c(0xFFDB0011), c(0xFF6E0008))),
        CardFinish("sc", "StanChart", listOf(c(0xFF0B9E6A), c(0xFF06478A))),
        CardFinish("federal", "Federal blue", listOf(c(0xFF2B6FC4), c(0xFF0B3466))),
    )
    private val byKey = all.associateBy { it.key }

    /** Finishes offered when picking a look: the families, not every bank's colours. */
    val choices: List<CardFinish> get() = all.take(16)

    private val issuerFinish = mapOf(
        "hdfc" to "hdfc", "sbi" to "sbi", "icici" to "icici", "axis" to "axis", "kotak" to "kotak", "idfc first" to "idfc",
        "au bank" to "au", "yes bank" to "yes", "indusind" to "indusind", "rbl" to "rbl", "american express" to "amex",
        "hsbc" to "hsbc", "standard chartered" to "sc", "federal bank" to "federal", "citi" to "midnight",
    )

    /** The card's own finish, else its known model's, else its bank's colours, else graphite. */
    fun of(card: CreditCard): CardFinish {
        byKey[card.design]?.let { return it }
        val issuer = CardTracker.issuerKey(card.issuer)
        val model = if (card.name.isBlank()) null
        else CardCatalog.models.firstOrNull { it.name.equals(card.name.trim(), true) && CardTracker.issuerKey(it.issuer) == issuer }
            ?: CardCatalog.find("${card.issuer} ${card.name}")
        model?.design?.let(byKey::get)?.let { return it }
        return issuerFinish[issuer]?.let(byKey::get) ?: if (issuer == "onecard") byKey.getValue("obsidian") else byKey.getValue("graphite")
    }
}

/**
 * A credit card drawn at its real proportions: the finish, engraved lines, chip and contactless
 * mark, the bank's logo and name, the card's name, its last digits and the network's mark.
 * A [glow] colour lights the card's shadow, so a card with a bill due reads at a glance.
 */
/** Width over height of a payment card (ISO/IEC 7810 ID-1). */
const val CARD_ASPECT = 1.586f

@Composable
fun CreditCardFace(
    card: CreditCard,
    modifier: Modifier = Modifier,
    network: CardNetwork = card.network,
    glow: Color? = null,
    shine: Boolean = false,
) {
    val finish = remember(card.design, card.issuer, card.name) { CardFinishes.of(card) }
    val bank = Lenders.displayName(card.issuer)
    val brand = remember(card.issuer) { Brands.find(card.issuer, bank) }
    // Read only while drawing, so the sweep redraws the card without recomposing it.
    val sheen = if (shine) {
        val t = rememberInfiniteTransition(label = "sheen")
        t.animateFloat(-0.6f, 1.6f, infiniteRepeatable(tween(3200, delayMillis = 2600, easing = LinearEasing), RepeatMode.Restart), label = "sheen")
    } else null

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(CARD_ASPECT)) {
        val w = maxWidth
        val corner = w * 0.055f
        val shape = RoundedCornerShape(corner)
        val ink = finish.ink
        Box(
            Modifier
                .fillMaxSize()
                .shadow(if (glow != null) 18.dp else 10.dp, shape, ambientColor = glow ?: Color.Black, spotColor = glow ?: Color.Black)
                .clip(shape)
                .background(Brush.linearGradient(finish.colors, start = Offset.Zero, end = Offset.Infinite))
                .drawWithCache {
                    // Engraved guilloche lines and a soft light from the top right, built once per size.
                    val guilloche = List(14) { i ->
                        Path().apply {
                            val y0 = size.height * (0.15f + i * 0.06f)
                            moveTo(0f, y0)
                            var x = 0f
                            while (x <= size.width) {
                                lineTo(x, y0 + sin((x / size.width) * 2 * PI.toFloat() * 1.3f + i * 0.45f) * size.height * 0.08f)
                                x += size.width / 60f
                            }
                        }
                    }
                    val lineColor = ink.copy(alpha = finish.lines)
                    val lineStroke = Stroke(0.8.dp.toPx())
                    val light = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.95f, 0f), radius = size.width * 0.75f)
                    val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.4f), Color.White.copy(alpha = 0.03f)))
                    val edgeStroke = Stroke(1.dp.toPx())
                    val radius = CornerRadius(corner.toPx())
                    onDrawWithContent {
                        guilloche.forEach { drawPath(it, lineColor, style = lineStroke) }
                        drawCircle(light, radius = size.width * 0.75f, center = Offset(size.width * 0.95f, 0f))
                        drawContent()
                        if (sheen != null) {
                            val cx = size.width * sheen.value
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                                    start = Offset(cx - size.width * 0.22f, 0f), end = Offset(cx + size.width * 0.22f, size.height),
                                ),
                            )
                        }
                        drawRoundRect(edge, cornerRadius = radius, style = edgeStroke)
                    }
                }
                .padding(w * 0.06f),
        ) {
            // Top: bank logo and name, contactless mark.
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (brand != null) {
                    BrandLogo(brand, size = w * 0.1f)
                    Spacer(Modifier.width(w * 0.025f))
                }
                Text(
                    bank, color = ink, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = (w.value * 0.05f).sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Contactless(ink, Modifier.size(w * 0.07f))
            }
            // Middle: chip, then the card's name.
            Column(Modifier.align(Alignment.CenterStart).padding(top = w * 0.04f)) {
                CardChip(Modifier.size(w * 0.12f, w * 0.09f))
                if (card.name.isNotBlank()) {
                    Spacer(Modifier.height(w * 0.025f))
                    Text(
                        card.name, color = ink, fontFamily = Grotesk, fontWeight = FontWeight.Bold,
                        fontSize = (w.value * 0.062f).sp, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Bottom: last digits and the network.
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (card.last4.isBlank()) "•••• ••••" else "••••  ${card.last4}",
                    color = ink.copy(alpha = 0.92f), fontFamily = Grotesk, fontWeight = FontWeight.Medium,
                    fontSize = (w.value * 0.052f).sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f),
                )
                NetworkMark(network, ink, w * 0.16f)
            }
        }
    }
}

/** The gold contact chip of a payment card. */
@Composable
internal fun CardChip(modifier: Modifier) {
    Canvas(modifier) {
        val r = CornerRadius(size.minDimension * 0.18f)
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFF3DE96), Color(0xFFC9A44B), Color(0xFFE8CC7A))), cornerRadius = r)
        val line = Color(0xFF8C6D22).copy(alpha = 0.55f)
        val sw = 1.dp.toPx()
        drawLine(line, Offset(0f, size.height / 3), Offset(size.width, size.height / 3), sw)
        drawLine(line, Offset(0f, size.height * 2 / 3), Offset(size.width, size.height * 2 / 3), sw)
        drawLine(line, Offset(size.width * 0.38f, 0f), Offset(size.width * 0.38f, size.height), sw)
        drawRoundRect(line, topLeft = Offset(size.width * 0.38f, size.height / 3), size = Size(size.width * 0.3f, size.height / 3), cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(sw))
    }
}

@Composable
private fun Contactless(ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val sw = size.minDimension * 0.09f
        for (i in 0..3) {
            val r = size.minDimension * (0.18f + i * 0.17f)
            drawArc(
                ink.copy(alpha = 0.85f), -45f, 90f, false,
                topLeft = Offset(size.width * 0.05f - r, size.height / 2 - r), size = Size(r * 2, r * 2),
                style = Stroke(sw, cap = StrokeCap.Round),
            )
        }
    }
}

/** The payment network's mark: Mastercard's circles, Visa's and Amex's wordmarks, RuPay's name. */
@Composable
fun NetworkMark(network: CardNetwork, ink: Color, width: Dp) {
    when (network) {
        CardNetwork.MASTERCARD -> Canvas(Modifier.size(width, width * 0.62f)) {
            val r = size.height / 2
            drawCircle(Color(0xFFEB001B), r, Offset(size.width / 2 - r * 0.55f, r))
            drawCircle(Color(0xFFF79E1B), r, Offset(size.width / 2 + r * 0.55f, r))
            val overlap = Path().apply {
                addOval(Rect(Offset(size.width / 2 - r * 0.55f, r), r))
            }
            val right = Path().apply { addOval(Rect(Offset(size.width / 2 + r * 0.55f, r), r)) }
            drawPath(Path.combine(PathOperation.Intersect, overlap, right), Color(0xFFFF5F00))
        }
        CardNetwork.VISA, CardNetwork.AMEX -> {
            val brand = remember(network) { Brands.find(if (network == CardNetwork.VISA) "visa" else "american express") }
            val path = remember(brand) { brand?.path?.let { PathParser().parsePathString(it).toPath() } }
            if (path == null) WordMark(network.label, ink, width) else Canvas(Modifier.size(width, width * 0.5f)) {
                val k = size.width / 24f
                withTransform({
                    scale(k, k, pivot = Offset.Zero)
                    translate(0f, size.height / 2 / k - 12f)
                }) { drawPath(path, ink) }
            }
        }
        CardNetwork.RUPAY -> WordMark("RuPay", ink, width, italic = true)
        CardNetwork.DINERS -> WordMark("Diners Club", ink, width)
        CardNetwork.OTHER -> Spacer(Modifier.size(width, 1.dp))
    }
}

@Composable
private fun WordMark(text: String, ink: Color, width: Dp, italic: Boolean = false) {
    Text(
        text, color = ink, fontFamily = Grotesk, fontWeight = FontWeight.ExtraBold,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
        fontSize = (width.value * 0.3f).sp, maxLines = 1,
    )
}

/**
 * Colour for how pressing a card's bill is: green when paid, lime with weeks to go, amber in
 * the last week, coral in the last days, red once it's late. [u] comes from [CardTracker.urgency].
 */
fun urgencyColor(u: Float): Color {
    val green = Color(0xFF34C78A)
    val stops = listOf(0f to green, 0.25f to Bento.Lime, 0.55f to Bento.Amber, 0.8f to Bento.Coral, 1f to Color(0xFFFF4D4F), 1.2f to Color(0xFFE5243B))
    if (u <= 0f) return green
    for (i in 1 until stops.size) {
        val (b, cb) = stops[i]
        val (a, ca) = stops[i - 1]
        if (u <= b) return lerp(ca, cb, (u - a) / (b - a))
    }
    return stops.last().second
}
