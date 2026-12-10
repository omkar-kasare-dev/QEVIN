package com.example.qevin.presentation.conversation

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object DateLabelFormatter {

    private const val WEEKDAY_WINDOW_DAYS = 6L

    /** "Today", "Yesterday", "Monday", "12 March", "12 March 2025". */
    fun format(
        date: LocalDate,
        today: LocalDate = LocalDate.now(),
        locale: Locale = Locale.getDefault()
    ): String {
        val daysAgo = ChronoUnit.DAYS.between(date, today)

        return when {
            // Future dates (clock skew) are treated as today.
            daysAgo <= 0L -> "Today"
            daysAgo == 1L -> "Yesterday"
            daysAgo <= WEEKDAY_WINDOW_DAYS ->
                DateTimeFormatter.ofPattern("EEEE", locale).format(date)
            date.year == today.year ->
                DateTimeFormatter.ofPattern("d MMMM", locale).format(date)
            else ->
                DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date)
        }
    }
}