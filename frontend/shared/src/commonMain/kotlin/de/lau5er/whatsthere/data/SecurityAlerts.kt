package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.network.model.FailedLoginDto
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// Repeated wrong sign-ins, for every admin, whoever tries: THRESHOLD failures within Window for one
// username (existing or not) or from one IP address (e.g. trying many names). Only bursts that ended
// after `since` count, so each burst alerts once.
object SecurityAlerts {
    const val THRESHOLD = 5 // same as the server's lockout (FailedLogins.MaxFailures)
    private val Window = 15.minutes

    // label: the username, or "IP <address>" when one address tried several names.
    data class Alert(val label: String, val attempts: Int, val last: Instant)

    fun find(failures: List<FailedLoginDto>, since: Instant?): List<Alert> {
        fun burst(attempts: List<FailedLoginDto>): List<FailedLoginDto>? {
            val last = attempts.maxOf { it.at }
            val recent = attempts.filter { it.at > last - Window }
            return recent.takeIf { it.size >= THRESHOLD && (since == null || last > since) }
        }
        val byName = failures.groupBy { it.username }.mapNotNull { (name, attempts) ->
            burst(attempts)?.let { Alert(name, it.size, it.maxOf { f -> f.at }) }
        }
        // An address alone only when its burst is not just one username already listed.
        val byIp = failures.filter { it.ipAddress != null }.groupBy { it.ipAddress!! }.mapNotNull { (ip, attempts) ->
            burst(attempts)?.takeIf { b -> b.map { it.username }.distinct().size > 1 }
                ?.let { Alert("IP $ip", it.size, it.maxOf { f -> f.at }) }
        }
        return (byName + byIp).sortedByDescending { it.last }
    }
}
