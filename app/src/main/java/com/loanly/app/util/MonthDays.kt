package com.loanly.app.util

import java.time.LocalDate

/** Monthly days such as a due day, statement day or payday, landing on the last day of shorter months. */
object MonthDays {
    /** [day] in [month]'s month, or that month's last day when it is shorter. */
    fun dayIn(month: LocalDate, day: Int): LocalDate = month.withDayOfMonth(minOf(day, month.lengthOfMonth()))

    /** The latest [day] of a month on or before [date]. */
    fun onOrBefore(day: Int, date: LocalDate): LocalDate =
        dayIn(date, day).takeIf { !it.isAfter(date) } ?: dayIn(date.minusMonths(1), day)

    /** The first [day] of a month on or after [date]. */
    fun onOrAfter(day: Int, date: LocalDate): LocalDate =
        dayIn(date, day).takeIf { !it.isBefore(date) } ?: dayIn(date.plusMonths(1), day)

    /** The first [day] of a month after [date]. */
    fun after(day: Int, date: LocalDate): LocalDate = onOrAfter(day, date.plusDays(1))
}
