package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.CheckoffEventEntity
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import java.time.LocalDate
import java.util.UUID

// Learns the walking order of a store location from past check-offs (see docs/SYNC.md, "Smart ordering").
object SmartOrder {
    fun itemKey(name: String, barcode: String?): String =
        (barcode?.takeIf { it.isNotBlank() } ?: name.trim()).lowercase()

    // One trip = one store location on one day.
    fun tripId(locationId: String, day: LocalDate = LocalDate.now()): String =
        UUID.nameUUIDFromBytes("$locationId|$day".toByteArray()).toString()

    // Open items in learned order (unknown items last, in their current order), ticked-off items at the end.
    fun sort(items: List<ShoppingItem>, events: List<CheckoffEventEntity>): List<ShoppingItem> {
        if (events.isEmpty()) return items
        val rank = events.groupBy { it.tripId }
            .flatMap { (_, trip) ->
                val last = trip.maxOf { it.position }.coerceAtLeast(1)
                trip.map { it.itemKey to it.position.toDouble() / last }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, positions) -> positions.average() }
        return items.sortedWith(compareBy({ it.isBought }, { rank[itemKey(it.name, it.barcode)] ?: Double.MAX_VALUE }))
    }
}
