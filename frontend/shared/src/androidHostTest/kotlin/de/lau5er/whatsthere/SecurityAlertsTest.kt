package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.SecurityAlerts
import de.lau5er.whatsthere.network.model.FailedLoginDto
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SecurityAlertsTest {
    private val t0 = Instant.parse("2026-12-24T20:00:00Z")
    private fun fail(user: String, minute: Int, ip: String? = null) = FailedLoginDto(user, false, false, t0 + minute.minutes, ip)

    @Test
    fun alertsOnFiveFailuresWithinFifteenMinutesOnlyOnce() {
        val burst = (0..4).map { fail("anna", it) } + listOf(fail("ben", 0), fail("ben", 1))
        assertEquals(listOf("anna"), SecurityAlerts.find(burst, since = null).map { it.label })
        assertEquals(5, SecurityAlerts.find(burst, since = null).single().attempts)
        // Already seen: no new alert.
        assertEquals(emptyList<Any>(), SecurityAlerts.find(burst, since = t0 + 4.minutes))
    }

    @Test
    fun oneAddressTryingManyNamesAlertsWithItsIp() {
        val names = (0..5).map { fail("user$it", it, ip = "203.0.113.7") }
        assertEquals(listOf("IP 203.0.113.7"), SecurityAlerts.find(names, since = null).map { it.label })
        // One name from one address is reported as the name only.
        val single = (0..4).map { fail("anna", it, ip = "203.0.113.7") }
        assertEquals(listOf("anna"), SecurityAlerts.find(single, since = null).map { it.label })
    }

    @Test
    fun spreadOutFailuresAreNoAlert() {
        val spread = (0..5).map { fail("anna", it * 20) }
        assertEquals(emptyList<Any>(), SecurityAlerts.find(spread, since = null))
    }
}
