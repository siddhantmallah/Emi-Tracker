package com.loanly.app.scan

import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CreditCard
import java.io.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Card data rules (PCI DSS and the RBI's card-on-file rules): Budgee never stores, logs or
 * uploads a full card number, the expiry date or the CVV. It keeps only what those rules allow
 * an app to keep for tracking: the issuer, the card's name, its network and the last 4 digits.
 *
 * - The scanner reads the camera frames in memory and hands back only [ScannedCard].
 * - Every SMS and email is passed through [SensitiveText.mask] before it is parsed, queued or
 *   stored, and every text field through [SensitiveText.scrub] before it is uploaded.
 */

/** What a scan keeps from a card. There is deliberately no field for the full number. */
data class ScannedCard(val last4: String, val network: CardNetwork, val issuer: String?, val name: String?) : Serializable

object CardNumbers {
    /** The Luhn check every real card number passes. */
    fun luhn(digits: String): Boolean {
        if (digits.length !in 13..19 || digits.any { !it.isDigit() }) return false
        var sum = 0
        digits.reversed().forEachIndexed { i, c ->
            var d = c - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    /** The network from the number's first digits (its BIN). */
    fun network(digits: String): CardNetwork {
        val two = digits.take(2).toIntOrNull() ?: return CardNetwork.OTHER
        val three = digits.take(3).toIntOrNull() ?: 0
        val four = digits.take(4).toIntOrNull() ?: 0
        return when {
            two == 34 || two == 37 -> CardNetwork.AMEX
            two == 36 || two == 38 || three in 300..305 -> CardNetwork.DINERS
            digits.startsWith('4') -> CardNetwork.VISA
            two in 51..55 || four in 2221..2720 -> CardNetwork.MASTERCARD
            two == 60 || two == 65 || two == 81 || two == 82 || three == 508 || three == 353 || three == 356 -> CardNetwork.RUPAY
            else -> CardNetwork.OTHER
        }
    }

    /** Could this be a card number? Card numbers start with 2-6 or 8 (RuPay). */
    fun plausible(digits: String) = luhn(digits) && digits.first() in "234568"
}

object SensitiveText {
    // Digit groups split by up to two spaces, dots, dashes, slashes or underscores, letters
    // allowed on either side ("Card4111…", "…1111INR").
    private val DIGIT_RUN = Regex("""\d+(?:[\s._/-]{1,2}\d+)*""")
    private val GROUP = Regex("""\d+""")
    private val CVV = Regex("""(?i)\b(cvv2?|cvc2?|card verification (?:value|code))(\W{0,3})\d{3,4}\b""")
    private val EXPIRY = Regex("""(?i)\b(exp(?:iry(?: date)?|ires|\.)?|valid\s+(?:thru|through|till|upto|up to))(\W{0,3})\d{1,2}\s?[/-]\s?\d{2,4}\b""")
    // What the cloud database refuses in any text field: 13 or more digits in groups split by up
    // to two spaces, dots, dashes or underscores. Keep in step with safeText() in firestore.rules.
    private val LONG_DIGITS = Regex("""\d(?:[\s._-]{0,2}\d){12,}""")

    /**
     * Masks card data in [text]: any card number becomes XX and its last 4 digits, the way banks
     * write it, and a CVV or expiry date is starred out. Used on every SMS and email before it is
     * parsed, queued or stored.
     */
    fun mask(text: String): String {
        val cards = DIGIT_RUN.replace(text) { run -> maskRun(run.value) }
        return EXPIRY.replace(CVV.replace(cards) { "${it.groupValues[1]}${it.groupValues[2]}***" }) {
            "${it.groupValues[1]}${it.groupValues[2]}**/**"
        }
    }

    /**
     * [mask], then also any run of 13 or more digits, card or not, so text can't hold anything the
     * cloud database would refuse. Used on every text field before it is uploaded.
     */
    fun scrub(text: String): String =
        LONG_DIGITS.replace(mask(text)) { "XX" + it.value.filter(Char::isDigit).takeLast(4) }

    /** Masks each card number inside a run of digit groups, trying the groups in their own order. */
    private fun maskRun(run: String): String {
        val groups = GROUP.findAll(run).toList()
        if (groups.sumOf { it.value.length } < 13) return run
        val out = StringBuilder()
        var copied = 0
        var i = 0
        while (i < groups.size) {
            var digits = ""
            var hit = -1
            for (j in i until groups.size) {
                digits += groups[j].value
                if (digits.length > 19) break
                val lens = groups.subList(i, j + 1).map { it.value.length }
                if (digits.length >= 13 && cardShaped(lens) && CardNumbers.plausible(digits)) { hit = j; break }
            }
            if (hit < 0) { i++; continue }
            out.append(run, copied, groups[i].range.first).append("XX").append(digits.takeLast(4))
            copied = groups[hit].range.last + 1
            i = hit + 1
        }
        return out.append(run, copied, run.length).toString()
    }

    /** How card numbers are grouped: one block, 4-4-4-4 (13 to 19 digits), or Amex/Diners 4-6-5 and 4-6-4. */
    private fun cardShaped(lens: List<Int>): Boolean = when {
        lens.size == 1 -> true
        lens == listOf(4, 6, 5) || lens == listOf(4, 6, 4) -> true
        else -> lens.size >= 4 && lens.dropLast(1).all { it == 4 } && lens.last() in 1..4
    }
}

/** Reads a card from the text the camera sees. */
object CardScan {
    private val NETWORK_WORDS = listOf(
        Regex("""\bvisa\b""", RegexOption.IGNORE_CASE) to CardNetwork.VISA,
        Regex("""master\s?card""", RegexOption.IGNORE_CASE) to CardNetwork.MASTERCARD,
        Regex("""\bru\s?pay\b""", RegexOption.IGNORE_CASE) to CardNetwork.RUPAY,
        Regex("""american\s+express|\bamex\b""", RegexOption.IGNORE_CASE) to CardNetwork.AMEX,
        Regex("""\bdiners\b""", RegexOption.IGNORE_CASE) to CardNetwork.DINERS,
    )

    // Common misreads on embossed and printed digits.
    private val LOOKALIKE = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')

    /**
     * Finds a valid card number in [text] and returns only its last 4 digits and network, with the
     * bank and card name printed on the card. Returns null until a number passes the Luhn check.
     */
    fun read(text: String): ScannedCard? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val digits = candidates(lines).firstOrNull(CardNumbers::plausible) ?: return null
        val l = labels(text)
        return ScannedCard(
            last4 = digits.takeLast(4),
            network = CardNumbers.network(digits).takeIf { it != CardNetwork.OTHER } ?: l.network ?: CardNetwork.OTHER,
            issuer = l.issuer,
            name = l.name,
        )
    }

    /** What else is printed on the card: often on the other side from the number. */
    data class Labels(val issuer: String?, val name: String?, val network: CardNetwork?)

    fun labels(text: String): Labels {
        val printed = NETWORK_WORDS.firstOrNull { it.first.containsMatchIn(text) }?.second
        val model = CardCatalog.find(text)
        val issuer = Lenders.fromText(text)?.let(Lenders::displayName) ?: model?.issuer
        val name = model?.takeIf { issuer == null || Lenders.fromText(it.issuer) == Lenders.fromText(issuer) }?.name
        return Labels(issuer, name, printed ?: model?.network?.takeIf { it != CardNetwork.OTHER })
    }

    /** Digit runs that could be a card number: from one line, or groups of 4 spread over lines. */
    private fun candidates(lines: List<String>): Sequence<String> = sequence {
        val cleaned = lines.map(::digitsOf)
        for (c in cleaned) {
            Regex("""\d{13,19}""").findAll(c.replace(" ", "")).forEach { yield(it.value) }
            // A line with more digits than a card, e.g. number and expiry side by side.
            val groups = c.split(' ').filter { it.isNotEmpty() }
            for (from in groups.indices) {
                var acc = ""
                for (g in groups.drop(from)) {
                    acc += g
                    if (acc.length in 13..19) yield(acc)
                    if (acc.length > 19) break
                }
            }
        }
        // Numbers printed in two rows on some vertical cards, top row first.
        for (i in 0 until cleaned.lastIndex) {
            val joined = (cleaned[i] + cleaned[i + 1]).replace(" ", "")
            if (joined.length in 13..19 && joined.all(Char::isDigit)) yield(joined)
        }
    }

    /** A word the reader found, with the centre and height of its box in the picture. */
    data class Piece(val text: String, val x: Float, val y: Float, val height: Float)

    /**
     * Puts words back into rows the way they sit on the card, left to right, whatever order the
     * reader listed them in. The card's tilt ([angle], in degrees) is taken out first. The card
     * checksum can't catch number groups in the wrong order, so the order has to come from here.
     */
    fun rows(pieces: List<Piece>, angle: Float = 0f): String {
        if (pieces.isEmpty()) return ""
        val a = Math.toRadians(-angle.toDouble())
        val (c, s) = cos(a) to sin(a)
        val placed = pieces.map { p -> Triple(p, p.x * c - p.y * s, p.x * s + p.y * c) }.sortedBy { it.third }
        val rows = mutableListOf<MutableList<Triple<Piece, Double, Double>>>()
        for (t in placed) {
            val row = rows.lastOrNull()
            val rowY = row?.map { it.third }?.average()
            val tol = 0.5 * maxOf(t.first.height, row?.maxOf { it.first.height } ?: 0f)
            if (row != null && rowY != null && abs(t.third - rowY) <= tol) row += t else rows += mutableListOf(t)
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.second }.joinToString(" ") { it.first.text } }
    }

    /** Keeps the digit groups of a line, fixing lookalike letters inside mostly-digit words. */
    private fun digitsOf(line: String): String =
        line.split(Regex("""[\s-]+""")).mapNotNull { w ->
            val digitCount = w.count(Char::isDigit)
            if (w.length >= 3 && digitCount >= w.length - 1) {
                w.map { LOOKALIKE[it] ?: it }.joinToString("").takeIf { s -> s.all(Char::isDigit) }
            } else if (w.all(Char::isDigit) && w.isNotEmpty()) w else null
        }.joinToString(" ")
}

/** A card as it may be stored or synced: digits beyond the last 4 never survive this. */
fun CreditCard.withoutCardData() = copy(
    issuer = SensitiveText.scrub(issuer).take(60),
    name = SensitiveText.scrub(name).take(60),
    last4 = last4.filter(Char::isDigit).takeLast(4),
    notes = SensitiveText.scrub(notes).take(500),
)
