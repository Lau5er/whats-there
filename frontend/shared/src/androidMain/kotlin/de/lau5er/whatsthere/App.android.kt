package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.SetupDialog
import de.lau5er.whatsthere.resources.exit_app_title
import de.lau5er.whatsthere.resources.exit_app_text
import de.lau5er.whatsthere.resources.exit_app
import de.lau5er.whatsthere.resources.Res
import org.jetbrains.compose.resources.stringResource
import de.lau5er.whatsthere.ui.ConfirmDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.ui.UpdateBanner

@Composable
actual fun PlatformExtras(isLoggedIn: Boolean, route: String?) {
    val session = AppContainer.instance.session
    UpdateBanner()
    // On the main screens once signed in, not in the middle of connecting and signing in.
    if (isLoggedIn && route in setOf("shopping", "pantry")) SetupDialog()
    // Back on the pantry leaves the app (the shopping list goes back to the pantry first): ask before.
    if (isLoggedIn && route == "pantry") ConfirmExitOnBack()
}

@Composable
private fun ConfirmExitOnBack() {
    val activity = LocalActivity.current
    var asking by remember { mutableStateOf(false) }
    BackHandler { asking = true }
    if (asking) {
        ConfirmDialog(
            title = stringResource(Res.string.exit_app_title),
            text = stringResource(Res.string.exit_app_text),
            confirmLabel = stringResource(Res.string.exit_app),
            onDismiss = { asking = false }
        ) {
            asking = false
            activity?.finish()
        }
    }
}
