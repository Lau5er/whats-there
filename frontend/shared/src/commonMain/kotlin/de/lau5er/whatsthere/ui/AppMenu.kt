package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.administration
import de.lau5er.whatsthere.resources.account
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.about
import de.lau5er.whatsthere.resources.history
import de.lau5er.whatsthere.resources.households_and_lists
import de.lau5er.whatsthere.resources.log_out
import de.lau5er.whatsthere.resources.manage_stores
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// The app-wide menu: the same entries on both main pages and in the window bar of the wide layout.
// Everyday things first, then the user's own account and (admins) the administration, then the app.
class AppMenu(
    val onHouseholdsClick: () -> Unit,
    val onStoresClick: () -> Unit,
    val onHistoryClick: () -> Unit,
    val onAccountClick: () -> Unit,
    val onAdminClick: (() -> Unit)?, // admins only
    val onAboutClick: () -> Unit,
    val onLogoutClick: () -> Unit
)

@Composable
fun AppMenuItems(menu: AppMenu, close: () -> Unit) {
    @Composable
    fun item(label: StringResource, action: () -> Unit) = DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
        close()
        action()
    })
    item(Res.string.households_and_lists, menu.onHouseholdsClick)
    item(Res.string.manage_stores, menu.onStoresClick)
    item(Res.string.history, menu.onHistoryClick)
    HorizontalDivider()
    item(Res.string.account, menu.onAccountClick)
    menu.onAdminClick?.let { item(Res.string.administration, it) }
    HorizontalDivider()
    item(Res.string.about, menu.onAboutClick)
    item(Res.string.log_out, menu.onLogoutClick)
}
