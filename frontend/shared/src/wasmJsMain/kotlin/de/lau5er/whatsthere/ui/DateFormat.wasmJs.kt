package de.lau5er.whatsthere.ui

import androidx.compose.ui.text.intl.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

private fun jsTime(lang: String, h: Int, m: Int): String =
    js("new Date(2000, 0, 1, h, m).toLocaleTimeString(lang, { timeStyle: 'short' })")

private fun jsDate(lang: String, y: Int, mo: Int, d: Int): String =
    js("new Date(y, mo, d).toLocaleDateString(lang, { dateStyle: 'medium' })")

private fun jsDateTime(lang: String, y: Int, mo: Int, d: Int, h: Int, m: Int): String =
    js("new Date(y, mo, d, h, m).toLocaleString(lang, { dateStyle: 'short', timeStyle: 'short' })")

actual fun formatShortTime(time: LocalTime): String = jsTime(lang(), time.hour, time.minute)

actual fun formatMediumDate(date: LocalDate): String = jsDate(lang(), date.year, date.month.ordinal, date.day)

actual fun formatShortDateTime(dateTime: LocalDateTime): String =
    jsDateTime(lang(), dateTime.year, dateTime.month.ordinal, dateTime.day, dateTime.hour, dateTime.minute)

private fun jsDecimal(lang: String, value: Double, decimals: Int): String =
    js("value.toLocaleString(lang, { minimumFractionDigits: decimals, maximumFractionDigits: decimals })")

actual fun formatDecimal(value: Double, decimals: Int): String = jsDecimal(lang(), value, decimals)

// The language the app shows its texts in, so "24.12.26, 23:57" goes with German texts.
private fun lang(): String = Locale.current.toLanguageTag()
