package de.lau5er.whatsthere

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.PendingInvite
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.url.URLSearchParams

@JsModule("@whatsthere/web/page.js")
private external object Page {
    fun installHandCursor()
    fun registerServiceWorker()
    fun focusApp(): Boolean
    fun pageVisible(): Boolean
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val app = AppContainer.instance
    // The web app is served by the server it talks to, so there is no server to pick.
    val origin = window.location.origin
    if (app.session.serverUrl != origin) {
        app.session.serverUrl = origin
        app.session.serverConfigured = true
    }
    // Invite links open /?invite=CODE (from the server's invite page).
    URLSearchParams(window.location.search.toJsString()).get("invite")?.let { code ->
        app.pendingInvite.value = PendingInvite(origin, code)
        window.history.replaceState(null, "", window.location.pathname)
    }
    // While the page is open and visible, pick up what others changed within a minute.
    fun syncIfVisible() {
        app.isInForeground = Page.pageVisible()
        if (app.isInForeground) SyncScheduler.enqueueOneTime()
    }
    document.addEventListener("visibilitychange") { syncIfVisible() }
    window.setInterval({ syncIfVisible(); null }, SYNC_INTERVAL_MS)
    syncIfVisible()

    // Keeps the app's files for opening it offline (see sw.js).
    Page.registerServiceWorker()
    Page.installHandCursor()
    ComposeViewport(document.body!!) { App() }
    document.getElementById("loading")?.remove()
    // Keyboard focus on the app right away, so Enter, Tab and Escape work without clicking first.
    var tries = 0
    lateinit var poll: () -> Unit
    poll = { if (!Page.focusApp() && ++tries < FOCUS_TRIES) window.setTimeout({ poll(); null }, FOCUS_RETRY_MS) }
    poll()
}

// Served by the server it talks to (see main()).
actual val canChangeServer: Boolean = false

private const val SYNC_INTERVAL_MS = 60_000
// The app's focusable element appears after the first frames: try for up to 10 s.
private const val FOCUS_TRIES = 50
private const val FOCUS_RETRY_MS = 200
