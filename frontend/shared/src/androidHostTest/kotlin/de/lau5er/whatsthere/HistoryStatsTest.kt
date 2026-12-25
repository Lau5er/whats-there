package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.FrequentItem
import de.lau5er.whatsthere.data.HistoryEntry
import de.lau5er.whatsthere.data.HistoryStats
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit.DAYS

class HistoryStatsTest {
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private fun bought(name: String, daysAgo: Long) = HistoryEntry(true, name, 1, now.minus(daysAgo, DAYS), "anna")
    private fun used(name: String, quantity: Int, daysAgo: Long) = HistoryEntry(false, name, quantity, now.minus(daysAgo, DAYS), "ben")

    @Test
    fun ranksPurchasesAndEstimatesHowOften() {
        val events = listOf(bought("Milch", 27), bought("milch", 18), bought("Milch", 9), bought("Brot", 2), bought("Butter", 9))
        val summary = HistoryStats.summarize(events, now, ZoneOffset.UTC)
        assertEquals(
            listOf(FrequentItem("Milch", 3, 9), FrequentItem("Brot", 1, null), FrequentItem("Butter", 1, null)),
            summary.topBought
        )
        // 4 different shopping days since the first purchase 27 days (~3.9 weeks) ago
        assertEquals(4 / (27 / 7.0), summary.shoppingDaysPerWeek, 0.01)
    }

    @Test
    fun addsUpWhatWasUsedAndCountsAtLeastOneWeek() {
        val summary = HistoryStats.summarize(listOf(used("Eier", 2, 1), used("Eier", 4, 0), used("Reis", 1, 0), bought("Eier", 0)), now, ZoneOffset.UTC)
        assertEquals(listOf("Eier" to 6, "Reis" to 1), summary.topUsed)
        assertEquals(1.0, summary.shoppingDaysPerWeek, 0.001)
    }
}
