package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.ui.stores.StoreEntryDetector
import de.lau5er.whatsthere.ui.stores.distanceMeters
import de.lau5er.whatsthere.ui.stores.fixed6
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreProximityTest {
    private fun store(id: String, lat: Double, lon: Double, radius: Int = 100) = StoreWithLocations(
        StoreChainEntity(id, id), listOf(StoreLocationEntity("$id-loc", id, id, lat, lon, radius))
    )

    @Test
    fun distanceIsRoughlyRight() {
        // 0.001° latitude is about 111 m everywhere.
        assertEquals(111.2, distanceMeters(52.0, 13.0, 52.001, 13.0), 0.5)
        assertEquals(0.0, distanceMeters(52.0, 13.0, 52.0, 13.0), 0.0)
    }

    @Test
    fun reportsEnteringOnceAndNotTheSelectedStore() {
        val aldi = store("aldi", 52.0, 13.0)
        val lidl = store("lidl", 52.01, 13.0)
        val detector = StoreEntryDetector()

        assertNull(detector.update(51.9, 13.0, listOf(aldi, lidl), null)) // far away
        assertEquals("aldi-loc", detector.update(52.0003, 13.0, listOf(aldi, lidl), null)?.second) // ~33 m inside
        assertNull(detector.update(52.0002, 13.0, listOf(aldi, lidl), null)) // still inside: no repeat
        assertNull(detector.update(52.01, 13.0, listOf(aldi, lidl), selectedStoreId = "lidl")) // list already filtered
        assertNull(detector.update(51.9, 13.0, listOf(aldi, lidl), null)) // left
        assertEquals("aldi-loc", detector.update(52.0, 13.0, listOf(aldi, lidl), null)?.second) // came back
    }

    @Test
    fun coordinatesAlwaysUseADot() {
        assertEquals("52.520008", fixed6(52.5200081))
        assertEquals("-0.000500", fixed6(-0.0005))
        assertEquals("0.000000", fixed6(-0.0000001))
        assertEquals("13.000000", fixed6(13.0))
    }
}
