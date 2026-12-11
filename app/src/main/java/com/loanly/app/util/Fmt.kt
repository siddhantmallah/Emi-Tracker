package com.loanly.app.util

import androidx.compose.runtime.mutableStateOf
import com.loanly.app.data.Region
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Formatting helpers. Amounts follow the selected [region]: Indian grouping and lakh/crore
 * short forms in India (₹1,23,456 · ₹12.5L), K/M elsewhere (£1,240 · $214.5K · €92.3K).
 */
object Fmt {
    // Snapshot state, so every screen that formats an amount redraws when the region changes.
    private val regionState = mutableStateOf(Region.fromDevice())

    /** Set from settings at startup and whenever the user changes region. */
    var region: Region
        get() = regionState.value
        set(value) {
            regionState.value = value
        }

    // One formatter per region; money() looks it up through [region], so reading it in a
    // composable subscribes to region changes like the other helpers do.
    private val moneyFormats: Map<Region, NumberFormat> = Region.entries.associateWith(::buildMoneyFormat)

    private fun buildMoneyFormat(r: Region): NumberFormat =
        NumberFormat.getCurrencyInstance(r.formatLocale()).apply {
            currency = r.currency
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }

    private val dateFormat get() = DateTimeFormatter.ofPattern(if (region == Region.US) "MMM d, yyyy" else "dd MMM yyyy", Locale.ENGLISH)
    private val monthYearFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    private val dayMonthFormat get() = DateTimeFormatter.ofPattern(if (region == Region.US) "MMM d" else "dd MMM", Locale.ENGLISH)
    private val dateTimeFormat get() = DateTimeFormatter.ofPattern(if (region == Region.US) "MMM d, h:mm a" else "dd MMM, h:mm a", Locale.ENGLISH)

    /** The currency symbol for input prefixes: ₹, £, $, €. */
    val symbol: String get() = region.currency.getSymbol(region.formatLocale())

    fun money(value: Double): String = (moneyFormats.getValue(region).clone() as NumberFormat).format(value.roundToLong())

    /** ₹45K, ₹12.5L, ₹1.2Cr in India; £45K, $1.2M, €92.3K elsewhere. */
    fun compact(value: Double): String {
        val a = abs(value)
        val sign = if (value < 0) "-" else ""
        val body = if (region == Region.INDIA) {
            when {
                a >= 1e7 -> trim(a / 1e7) + "Cr"
                a >= 1e5 -> trim(a / 1e5) + "L"
                a >= 1e3 -> trim(a / 1e3) + "K"
                else -> a.roundToLong().toString()
            }
        } else {
            when {
                a >= 1e9 -> trim(a / 1e9) + "B"
                a >= 1e6 -> trim(a / 1e6) + "M"
                a >= 1e3 -> trim(a / 1e3) + "K"
                else -> a.roundToLong().toString()
            }
        }
        return "$sign$symbol$body"
    }

    private fun trim(x: Double): String =
        String.format(Locale.ENGLISH, if (x >= 100) "%.0f" else "%.1f", x).removeSuffix(".0")

    /** Plain number for editable text fields: 125000, 8.5 */
    fun plain(value: Double): String =
        if (value == floor(value)) value.toLong().toString()
        else String.format(Locale.ENGLISH, "%.2f", value).trimEnd('0').trimEnd('.')

    fun parse(text: String): Double? = text.replace(",", "").trim().toDoubleOrNull()

    fun pct(fraction: Double): String = String.format(Locale.ENGLISH, "%.0f%%", fraction * 100)

    fun rate(annualRate: Double): String = plain(annualRate) + "%"

    fun date(d: LocalDate): String = d.format(dateFormat)
    fun monthYear(d: LocalDate): String = d.format(monthYearFormat)
    fun dayMonth(d: LocalDate): String = d.format(dayMonthFormat)
    fun dateTime(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(dateTimeFormat)
    fun monthShort(d: LocalDate): String = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).uppercase()

    /** 41 -> "3 yr 5 mo" */
    fun duration(months: Int): String {
        if (months <= 0) return "0 mo"
        val y = months / 12
        val m = months % 12
        return when {
            y == 0 -> "$m mo"
            m == 0 -> "$y yr"
            else -> "$y yr $m mo"
        }
    }

    /** "2 EMIs overdue · ₹22,740" */
    fun overdueEmis(count: Int, emi: Double): String = "${plural(count, "EMI")} overdue · ${money(emi * count)}"

    /** "1 day", "3 days" */
    fun plural(n: Number, word: String): String = "$n $word" + if (n.toLong() == 1L) "" else "s"

    fun dueIn(days: Long): String = when {
        days < 0 -> "Overdue"
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        else -> "In $days days"
    }

    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$n$suffix"
    }
}
