package de.lau5er.whatsthere.data

// App and server come from the same releases. When their feature versions (major.minor) differ, one of
// them should be updated: the app by the user, the server by whoever runs it.
enum class VersionHint { AppOutdated, ServerOutdated }

// Null when both match or either is not a release number (dev and test builds).
fun versionHint(appVersion: String, serverVersion: String?): VersionHint? {
    val app = featureVersion(appVersion) ?: return null
    val server = serverVersion?.let(::featureVersion) ?: return null
    val order = compareValuesBy(app, server, { it.first }, { it.second })
    return when {
        order < 0 -> VersionHint.AppOutdated
        order > 0 -> VersionHint.ServerOutdated
        else -> null
    }
}

private val ReleaseNumber = Regex("""^v?(\d+)\.(\d+)\.\d+$""")

private fun featureVersion(version: String): Pair<Int, Int>? =
    ReleaseNumber.matchEntire(version.trim())?.destructured?.let { (major, minor) -> major.toInt() to minor.toInt() }
