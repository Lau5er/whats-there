package de.lau5er.whatsthere.ui

import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock

// Dates and times in the user's locale ("14:05", "24 Dec 2026", "24.12.26, 14:05").
expect fun formatShortTime(time: LocalTime): String
expect fun formatMediumDate(date: LocalDate): String
expect fun formatShortDateTime(dateTime: LocalDateTime): String

fun today(): LocalDate = Clock.System.todayIn(TimeZoneContext.System.currentTimeZone())

// A number with a fixed count of decimals, with the locale's decimal separator ("1,5" in German).
expect fun formatDecimal(value: Double, decimals: Int): String
