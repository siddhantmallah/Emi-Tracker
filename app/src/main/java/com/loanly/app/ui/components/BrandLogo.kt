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
    private val cache = HashMap<String, Brand?>()

    fun find(vararg names: String?): Brand? = names.firstNotNullOfOrNull { n -> n?.takeIf { it.isNotBlank() }?.let(::findOne) }

    @Synchronized
    private fun findOne(name: String): Brand? = cache.getOrPut(name) {
        val words = name.lowercase().replace(Regex("[^a-z0-9+]+"), " ").trim().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return@getOrPut null
        allBrands.firstOrNull { b -> b.aliases.any { matches(words, it) } }
    }

    private fun matches(words: List<String>, alias: String): Boolean {
        val parts = alias.split(' ')
        for (i in 0..words.size - parts.size) {
            val ok = parts.indices.all { j ->
                val w = words[i + j]
                val p = parts[j]
                w == p || (j == parts.lastIndex && p.length >= 4 && w.startsWith(p) && w.length <= p.length + 4)
            }
            if (ok) return true
        }
        return false
    }
}

/** A brand's logo in the same rounded tile the app uses for icons. */
@Composable
fun BrandLogo(brand: Brand, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(size * 0.34f)
    val res = brand.res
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
