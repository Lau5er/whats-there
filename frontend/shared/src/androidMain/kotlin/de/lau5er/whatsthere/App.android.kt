package de.lau5er.whatsthere

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.ui.UpdateBanner
import de.lau5er.whatsthere.ui.UpdatePrompt

@Composable
actual fun PlatformExtras(isLoggedIn: Boolean, route: String?) {
    val session = AppContainer.instance.session
    // Ask once for notifications ("Ben added bread"), after signing in.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(isLoggedIn) {
        if (isLoggedIn && Build.VERSION.SDK_INT >= 33 && !session.notificationsAsked) {
            session.notificationsAsked = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    UpdateBanner()
    // Asked once, on the main screens, not in the middle of setting up.
    if (isLoggedIn && route in setOf("shopping", "pantry")) UpdatePrompt()
}
