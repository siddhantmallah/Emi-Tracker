package com.loanly.app.util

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

/** Formatting helpers. Amounts use Indian grouping (₹1,23,456) and lakh/crore short forms. */
object Fmt {
    private val indiaLocale = Locale("en", "IN")
    private val dateFormat = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
    private val monthYearFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    private val dayMonthFormat = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
    private val dateTimeFormat = DateTimeFormatter.ofPattern("dd MMM, h:mm a", Locale.ENGLISH)

    fun money(value: Double): String {
        val format = NumberFormat.getCurrencyInstance(indiaLocale).apply {
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }
        return format.format(value.roundToLong())
    }

    /** ₹45K, ₹12.5L, ₹1.2Cr */
    fun compact(value: Double): String {
        val a = abs(value)
        val sign = if (value < 0) "-" else ""
        val body = when {
            a >= 1e7 -> trim(a / 1e7) + "Cr"
            a >= 1e5 -> trim(a / 1e5) + "L"
            a >= 1e3 -> trim(a / 1e3) + "K"
            else -> a.roundToLong().toString()
        }
        return "$sign₹$body"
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
