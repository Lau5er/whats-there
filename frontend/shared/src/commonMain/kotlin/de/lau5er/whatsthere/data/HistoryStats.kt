package de.lau5er.whatsthere.data

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.math.roundToInt

data class HistoryEntry(val bought: Boolean, val name: String, val quantity: Int, val at: Instant, val username: String?)

data class FrequentItem(val name: String, val times: Int, val everyDays: Int?)

data class HistorySummary(
    val topBought: List<FrequentItem>,
    val topUsed: List<Pair<String, Int>>,
    val shoppingDaysPerWeek: Double
)

// The evaluation on the history page, computed from the raw events.
object HistoryStats {
    fun summarize(events: List<HistoryEntry>, now: Instant, zone: TimeZone, top: Int = 5): HistorySummary {
        val bought = events.filter { it.bought }
        val topBought = bought.groupBy { it.name.trim().lowercase() }.values
            .map { group ->
                val times = group.map { it.at }.sorted()
                val every = if (times.size < 2) null
                else ((times.last() - times.first()).inWholeHours / 24.0 / (times.size - 1)).roundToInt().coerceAtLeast(1)
                FrequentItem(group.maxBy { it.at }.name, group.size, every)
            }
            .sortedWith(compareByDescending<FrequentItem> { it.times }.thenBy { it.name.lowercase() })
            .take(top)
        val topUsed = events.filterNot { it.bought }.groupBy { it.name.trim().lowercase() }.values
            .map { group -> group.maxBy { it.at }.name to group.sumOf { it.quantity } }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
            .take(top)
        // Over the time recorded so far (at least a week), not the whole requested period: history starts empty.
        val first = bought.minOfOrNull { it.at }
        val weeks = if (first == null) 1.0 else maxOf(1.0, (now - first).inWholeHours / (24.0 * 7))
        val days = bought.map { it.at.toLocalDateTime(zone).date }.distinct().size
        return HistorySummary(topBought, topUsed, days / weeks)
    }
}
