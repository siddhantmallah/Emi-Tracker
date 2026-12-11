package com.loanly.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class MonthDaysTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun monthEndDays() {
        // A 31st falls on the last day of shorter months.
        assertEquals(d(2026, 1, 31), MonthDays.onOrBefore(31, d(2026, 2, 15)))
        assertEquals(d(2026, 2, 28), MonthDays.onOrBefore(31, d(2026, 2, 28)))
        assertEquals(d(2026, 3, 31), MonthDays.after(31, d(2026, 2, 28)))
        assertEquals(d(2028, 2, 29), MonthDays.onOrAfter(30, d(2028, 2, 1)))
    }

    @Test
    fun onOrAfterIncludesTheDay() {
        assertEquals(d(2026, 12, 11), MonthDays.onOrAfter(11, d(2026, 12, 11)))
        assertEquals(d(2027, 1, 10), MonthDays.onOrAfter(10, d(2026, 12, 11)))
        assertEquals(d(2027, 1, 11), MonthDays.after(11, d(2026, 12, 11)))
        assertEquals(d(2026, 12, 11), MonthDays.onOrBefore(11, d(2026, 12, 11)))
    }
}
