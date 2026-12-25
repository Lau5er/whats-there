package de.lau5er.whatsthere.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.app_name
import de.lau5er.whatsthere.resources.more
import de.lau5er.whatsthere.resources.refresh
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

// One bar across the whole window when pantry and shopping list are shown side by side: the app's name,
// sync (both pages share one sync) and the app menu; each column keeps its own header below.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowBar(isSyncing: Boolean, onRefresh: () -> Unit, menu: AppMenu) {
    var menuExpanded by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(Res.string.app_name)) },
        actions = {
            IconButton(onClick = onRefresh, enabled = !isSyncing) {
                if (isSyncing) CircularProgressIndicator(Modifier.size(20.dp), color = OnTurquoise, strokeWidth = 2.dp)
                else Icon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.refresh), tint = OnTurquoise)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.more), tint = OnTurquoise)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    AppMenuItems(menu, close = { menuExpanded = false })
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Turquoise, titleContentColor = OnTurquoise)
    )
}
