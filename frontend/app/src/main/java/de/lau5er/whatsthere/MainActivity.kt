package de.lau5er.whatsthere

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.data.PendingInvite
import de.lau5er.whatsthere.data.updates
import de.lau5er.whatsthere.sync.SyncScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // whatsthere://invite?server=https://...&code=ABCD-EFGH (from the server's invite page).
    private fun readInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "whatsthere" || uri.host != "invite") return
        val server = uri.getQueryParameter("server")?.trimEnd('/') ?: return
        val code = uri.getQueryParameter("code") ?: return
        if (server.startsWith("https://") || server.startsWith("http://")) {
            AppContainer.get(this).pendingInvite.value = PendingInvite(server, code)
        }
    }

    override fun onStart() {
        super.onStart()
        AppContainer.get(this).isInForeground = true
        lifecycleScope.launch { AppContainer.get(this@MainActivity).updates.checkIfDue() }
    }

    override fun onStop() {
        super.onStop()
        AppContainer.get(this).isInForeground = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readInvite(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.get(this)
        readInvite(intent)
        SyncScheduler.schedulePeriodic()
        // While the app is on screen, pick up what others changed (new members, items) within a minute;
        // also right away when it comes back to the foreground. Each sync only fetches the changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    SyncScheduler.enqueueOneTime()
                    delay(FOREGROUND_SYNC_INTERVAL_MS)
                }
            }
        }
        setContent { App() }
    }

    private companion object {
        const val FOREGROUND_SYNC_INTERVAL_MS = 60_000L
    }
}
