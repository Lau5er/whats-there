package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.VersionHint
import de.lau5er.whatsthere.data.versionHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionHintTest {
    @Test
    fun newerServerAsksForAnAppUpdate() = assertEquals(VersionHint.AppOutdated, versionHint("1.1.0", "1.2.0"))

    @Test
    fun newerAppPointsAtTheServer() = assertEquals(VersionHint.ServerOutdated, versionHint("2.0.0", "v1.9.3"))

    @Test
    fun patchReleasesAndDevBuildsSayNothing() {
        assertNull(versionHint("1.2.0", "1.2.5"))
        assertNull(versionHint("dev-abc123", "1.2.0"))
        assertNull(versionHint("1.2.0-test", "1.3.0"))
        assertNull(versionHint("1.2.0", null))
    }
}
