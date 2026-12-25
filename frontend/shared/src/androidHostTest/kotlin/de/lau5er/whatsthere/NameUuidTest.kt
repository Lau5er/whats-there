package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.nameUuid
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

// Trip ids must match the ones older Android versions made with UUID.nameUUIDFromBytes.
class NameUuidTest {
    @Test
    fun matchesJava() {
        listOf("", "a", "loc-1|2026-12-24", "x".repeat(55), "y".repeat(56), "z".repeat(200), "Käse|ü").forEach {
            val bytes = it.encodeToByteArray()
            assertEquals(UUID.nameUUIDFromBytes(bytes).toString(), nameUuid(bytes))
        }
    }
}
