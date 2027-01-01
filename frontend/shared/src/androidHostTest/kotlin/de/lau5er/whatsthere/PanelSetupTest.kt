package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.normalizePanelCode
import de.lau5er.whatsthere.data.panelSetupBody
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanelSetupTest {
    @Test
    fun `the code may be typed in any case and with gaps`() {
        assertEquals("ABCDE23456", normalizePanelCode(" abcde 23456 "))
        assertNull(normalizePanelCode("ABCDE2345"))
        assertNull(normalizePanelCode("ABCDE2345ü"))
    }

    // The firmware reads these names (firmware/main/net.c).
    @Test
    fun `special characters in the Wi-Fi password survive`() {
        val body = Json.parseToJsonElement(panelSetupBody("Küche", "a\"b\\c", "https://x.example", "AAAA-BBBB-CCCC")).jsonObject
        assertEquals("Küche", body["ssid"]?.jsonPrimitive?.content)
        assertEquals("a\"b\\c", body["password"]?.jsonPrimitive?.content)
        assertEquals("https://x.example", body["serverUrl"]?.jsonPrimitive?.content)
        assertEquals("AAAA-BBBB-CCCC", body["inviteCode"]?.jsonPrimitive?.content)
    }
}
