package de.lau5er.whatsthere.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Setting up the pantry panel (firmware/): it opens its own Wi-Fi, whose key is the code on its screen, and
// waits there for the home Wi-Fi, the server and an invite code. With these it registers its own user.

const val PANEL_CODE_LENGTH = 10

// The browser cannot join a Wi-Fi.
expect val canSetUpPanel: Boolean

// Joins the panel's Wi-Fi (Android asks the user) and hands over the body; throws if that fails.
expect suspend fun sendToPanel(panelCode: String, body: String)

// As typed: any case, maybe with spaces. Null if it cannot be a panel's code.
fun normalizePanelCode(typed: String): String? =
    typed.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        .takeIf { it.length == PANEL_CODE_LENGTH && it.all { c -> c in 'A'..'Z' || c in '0'..'9' } }

fun panelSetupBody(ssid: String, wifiPassword: String, serverUrl: String, inviteCode: String): String = buildJsonObject {
    put("ssid", ssid)
    put("password", wifiPassword)
    put("serverUrl", serverUrl)
    put("inviteCode", inviteCode)
}.toString()
