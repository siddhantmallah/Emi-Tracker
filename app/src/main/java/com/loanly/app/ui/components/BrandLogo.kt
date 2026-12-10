package com.loanly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loanly.app.ui.theme.Bento

/**
 * Finds the bank, lender or service a name belongs to: "HDFC Bank ··1234", "VM-HDFCBK",
 * "NETFLIX.COM" and "Kotak Prime" all resolve. Matches whole words, or the start of a word for
 * names of four letters or more, so "hdfcbk" finds HDFC but "visakhapatnam" can't find Visa.
 */
object Brands {
    private class Hit(val brand: Brand, val score: Int, val fullName: String?)

    private val cache = HashMap<String, Hit?>()

    /** What banks and payment apps tack onto a brand in sender ids and UPI names. */
    private val senderTails = setOf("b", "bk", "bnk", "bank", "in", "inb", "ind", "india", "ltd", "pay", "upi", "com", "fin", "mf", "cc", "card", "sms", "alrt", "alert")

    fun find(vararg names: String?): Brand? = names.firstNotNullOfOrNull { n -> n?.takeIf { it.isNotBlank() }?.let(::findOne)?.brand }

    /**
     * The name to show for a payee: the bank's spelling, except where it cut a brand's name
     * short, which is put back ("Bharti Airte" → "Bharti Airtel").
     */
    fun displayName(name: String): String = findOne(name)?.fullName ?: name

    private fun words(name: String) = name.lowercase().replace(Regex("[^a-z0-9+&]+"), " ").replace("&", " & ").trim().split(' ').filter { it.isNotEmpty() }

    /** The most specific brand wins: "Google One" over "Google", "HDFC Life" over "HDFC". */
    @Synchronized
    private fun findOne(name: String): Hit? = cache.getOrPut(name) {
        val w = words(name)
        if (w.isEmpty()) return@getOrPut null
        var best: Hit? = null
        for (b in allBrands) for (alias in b.aliases) {
            val m = match(w, alias) ?: continue
            val score = alias.length
            if (best == null || score > best.score) {
                best = Hit(b, score, m.takeIf { it >= 0 }?.let { at -> expand(name, alias, at) })
            }
        }
        best
    }

    /** Puts the alias's full last word in place of a truncated one at the end of [name]. */
    private fun expand(name: String, alias: String, wordIndex: Int): String {
        val full = alias.split(' ').last()
        val parts = name.trim().split(Regex("\\s+"))
        if (wordIndex != parts.lastIndex) return name
        val last = parts.last()
        val shaped = if (last.isNotEmpty() && last.all { !it.isLowerCase() }) full.uppercase() else full.replaceFirstChar { it.uppercase() }
        return (parts.dropLast(1) + shaped).joinToString(" ")
    }

    /**
     * Where [alias] matches [words]: null for no match, -1 for a plain match, or the index of a
     * last word the bank cut short.
     */
    private fun match(words: List<String>, alias: String): Int? {
        val parts = words(alias)
        for (i in 0..words.size - parts.size) {
            var cut = -1
            val ok = parts.indices.all { j ->
                val w = words[i + j]
                val p = parts[j]
                when {
                    w == p -> true
                    // "netflixindia", "hdfcbk": a longer word that starts with the brand.
                    // Short names only take a sender-id tail ("hdfcbk", "kotakb"), so "cred" can't
                    // claim "credit".
                    j == parts.lastIndex && p.length >= 4 && w.startsWith(p) && (p.length >= 6 || w.removePrefix(p) in senderTails) -> true
                    // Banks cut long payees short: "Bharti Airte". Only for a name's last word,
                    // after the alias's other words matched in full.
                    j == parts.lastIndex && parts.size > 1 && i + j == words.lastIndex && w.length >= 4 && p.startsWith(w) -> {
                        cut = i + j
                        true
                    }
                    else -> false
                }
            }
            if (ok) return cut
        }
        return null
    }
}

/** A brand's logo in the same rounded tile the app uses for icons. */
@Composable
fun BrandLogo(brand: Brand, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(size * 0.34f)
    val res = brand.res
    if (res != null && brand.fill) {
        Image(
            painterResource(res),
            contentDescription = brand.title,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
        return
    }
    if (res != null) {
        Box(
            modifier.size(size).clip(shape).background(Color.White).border(1.dp, Bento.Ink.copy(alpha = 0.08f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(res),
                contentDescription = brand.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.padding(size * 0.17f).size(size),
            )
        }
        return
    }
    val bg = Color(brand.color)
    val ink = if (bg.luminance() > 0.55f) Bento.Ink else Color.White
    val path = remember(brand) { PathParser().parsePathString(brand.path ?: "").toPath() }
    Box(modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size * 0.52f)) {
            val k = this.size.minDimension / 24f
            scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(path, ink)
            }
        }
    }
}

/**
 * The logo of whichever brand [names] belong to, or the usual icon tile when none is known.
 * Names are tried in order, so pass the most specific (lender, payee) first.
 */
@Composable
fun BrandOrIcon(
    names: List<String?>,
    icon: ImageVector,
    fill: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = Bento.Ink,
) {
    val brand = remember(names) { Brands.find(*names.toTypedArray()) }
    if (brand != null) BrandLogo(brand, modifier, size) else BlobIcon(icon, fill, modifier, size, tint)
}
