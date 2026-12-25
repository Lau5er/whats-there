package de.lau5er.whatsthere.data

import kotlinx.datetime.TimeZoneContext
import de.lau5er.whatsthere.data.local.CheckoffEventEntity
import de.lau5er.whatsthere.ui.shopping.ShoppingItem
import kotlinx.datetime.LocalDate
import kotlinx.datetime.todayIn
import kotlin.time.Clock

// Learns the walking order of a store location from past check-offs (see docs/SYNC.md, "Smart ordering").
object SmartOrder {
    fun itemKey(name: String, barcode: String?): String =
        (barcode?.takeIf { it.isNotBlank() } ?: name.trim()).lowercase()

    // One trip = one store location on one day.
    fun tripId(locationId: String, day: LocalDate = Clock.System.todayIn(TimeZoneContext.System.currentTimeZone())): String =
        nameUuid("$locationId|$day".encodeToByteArray())

    // Items in learned order; unknown items last, in their current order. Ticked items keep their place.
    fun sort(items: List<ShoppingItem>, events: List<CheckoffEventEntity>): List<ShoppingItem> {
        if (events.isEmpty()) return items
        val rank = events.groupBy { it.tripId }
            .flatMap { (_, trip) ->
                val last = trip.maxOf { it.position }.coerceAtLeast(1)
                trip.map { it.itemKey to it.position.toDouble() / last }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, positions) -> positions.average() }
        return items.sortedBy { rank[itemKey(it.name, it.barcode)] ?: Double.MAX_VALUE }
    }
}

// Same as Java's UUID.nameUUIDFromBytes (version 3, MD5), so every device names a trip alike.
@Suppress("MagicNumber") // UUID layout: version and variant bits, hex group lengths
internal fun nameUuid(name: ByteArray): String {
    val hash = md5(name)
    hash[6] = (hash[6].toInt() and 0x0f or 0x30).toByte()
    hash[8] = (hash[8].toInt() and 0x3f or 0x80).toByte()
    val hex = hash.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}

// RFC 1321.
@Suppress("MagicNumber") // the algorithm's own constants
private fun md5(message: ByteArray): ByteArray {
    val s = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21
    )
    val k = IntArray(64) { (kotlin.math.abs(kotlin.math.sin(it + 1.0)) * 4294967296.0).toLong().toInt() }
    val padded = ByteArray(((message.size + 8) / 64 + 1) * 64)
    message.copyInto(padded)
    padded[message.size] = 0x80.toByte()
    val bitLength = message.size.toLong() * 8
    for (i in 0 until 8) padded[padded.size - 8 + i] = (bitLength ushr (8 * i)).toByte()
    var a0 = 0x67452301
    var b0 = 0xefcdab89.toInt()
    var c0 = 0x98badcfe.toInt()
    var d0 = 0x10325476
    for (chunk in padded.indices step 64) {
        val m = IntArray(16) { i ->
            (0 until 4).fold(0) { acc, b -> acc or ((padded[chunk + i * 4 + b].toInt() and 0xff) shl (8 * b)) }
        }
        var a = a0; var b = b0; var c = c0; var d = d0
        for (i in 0 until 64) {
            val (f, g) = when (i / 16) {
                0 -> (b and c or (b.inv() and d)) to i
                1 -> (d and b or (d.inv() and c)) to (5 * i + 1) % 16
                2 -> (b xor c xor d) to (3 * i + 5) % 16
                else -> (c xor (b or d.inv())) to (7 * i) % 16
            }
            val rotated = (a + f + k[i] + m[g]).rotateLeft(s[i])
            a = d; d = c; c = b; b += rotated
        }
        a0 += a; b0 += b; c0 += c; d0 += d
    }
    return intArrayOf(a0, b0, c0, d0).flatMap { v -> (0 until 4).map { (v ushr (8 * it)).toByte() } }.toByteArray()
}
