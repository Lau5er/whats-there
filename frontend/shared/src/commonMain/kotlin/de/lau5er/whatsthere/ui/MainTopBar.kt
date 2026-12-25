package de.lau5er.whatsthere.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.back
import de.lau5er.whatsthere.resources.more
import de.lau5er.whatsthere.resources.refresh
import de.lau5er.whatsthere.resources.search
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// What the page shows (household, list) with a menu to switch it or manage them.
@Composable
fun PageSelector(
    icon: ImageVector,
    label: String,
    switchDescription: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    manageLabel: String,
    onManage: () -> Unit,
    contentColor: Color
) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Box {
            Row(Modifier.clickable { expanded = true }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = contentColor, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, contentDescription = switchDescription, tint = contentColor)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (id, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        expanded = false
                        onSelect(id)
                    })
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(manageLabel) }, onClick = {
                    expanded = false
                    onManage()
                })
            }
        }
    }
}

// The bar of a main page. On its own: turquoise, with sync and the app menu. Next to the other page
// ([embedded]): a plain column header; sync and the app menu are in the window bar.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTopBar(
    embedded: Boolean,
    searchPlaceholder: StringResource,
    isSearching: Boolean,
    onSearchingChange: (Boolean) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    menu: AppMenu,
    selector: @Composable (contentColor: Color) -> Unit,
    extraActions: @Composable (contentColor: Color) -> Unit = {}
) {
    val contentColor = if (embedded) TextDark else OnTurquoise
    val searchFocus = remember { FocusRequester() }
    SearchKeyboard(isSearching, searchFocus)
    TopAppBar(
        // The window bar above already keeps clear of the status bar.
        windowInsets = if (embedded) WindowInsets(0) else TopAppBarDefaults.windowInsets,
        title = {
            AnimatedContent(
                targetState = isSearching,
                contentAlignment = Alignment.CenterEnd,
                transitionSpec = { searchTransition() },
                label = "SearchTransition"
            ) { searching ->
                if (searching) {
                    SearchField(
                        placeholder = searchPlaceholder,
                        searchQuery = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onClearClick = { onSearchQueryChange("") },
                        focusRequester = searchFocus
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        selector(contentColor)
                        TopBarActions(
                            contentColor = contentColor,
                            embedded = embedded,
                            onSearchClick = { onSearchingChange(true) },
                            isSyncing = isSyncing,
                            onRefresh = onRefresh,
                            menu = menu,
                            extraActions = extraActions
                        )
                    }
                }
            }
        },
        navigationIcon = {
            SearchBackButton(isSearching, contentColor) {
                onSearchingChange(false)
                onSearchQueryChange("")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (embedded) SurfaceWhite else Turquoise,
            titleContentColor = OnTurquoise
        )
    )
}

// Search, sync and the menu; next to the other page only search and the page's own menu entries.
@Composable
private fun TopBarActions(
    contentColor: Color,
    embedded: Boolean,
    onSearchClick: () -> Unit,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    menu: AppMenu,
    extraActions: @Composable (contentColor: Color) -> Unit
) = Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    var menuExpanded by remember { mutableStateOf(false) }
    extraActions(contentColor)
    IconButton(onClick = onSearchClick) {
        Icon(Icons.Default.Search, contentDescription = stringResource(Res.string.search), tint = contentColor)
    }
    if (!embedded) IconButton(onClick = onRefresh, enabled = !isSyncing) {
        if (isSyncing) CircularProgressIndicator(Modifier.size(20.dp), color = contentColor, strokeWidth = 2.dp)
        else Icon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.refresh), tint = contentColor)
    }
    if (embedded) return@Row // the window bar has the menu
    Box {
        IconButton(onClick = { menuExpanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.more), tint = contentColor)
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            AppMenuItems(menu, close = { menuExpanded = false })
        }
    }
}

// The field grows out of the magnifier on the right and folds back into it.
private fun AnimatedContentTransitionScope<Boolean>.searchTransition(): ContentTransform = if (targetState) {
    (fadeIn(tween(FADE_MS)) + expandHorizontally(tween(RESIZE_MS), expandFrom = Alignment.End)) togetherWith fadeOut(tween(FADE_OUT_MS))
} else {
    fadeIn(tween(FADE_MS, delayMillis = FADE_OUT_MS)) togetherWith
        (fadeOut(tween(FADE_MS)) + shrinkHorizontally(tween(RESIZE_MS), shrinkTowards = Alignment.End))
} using SizeTransform(clip = true)

// Leaves the search; slides in with the search field.
@Composable
private fun SearchBackButton(visible: Boolean, color: Color, onClick: () -> Unit) = AnimatedVisibility(
    visible,
    enter = fadeIn(tween(200)) + expandHorizontally(tween(250)),
    exit = fadeOut(tween(150)) + shrinkHorizontally(tween(250))
) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back), tint = color)
    }
}

// Opening the search puts the cursor in the field and shows the keyboard; closing it hides the keyboard.
@Composable
private fun SearchKeyboard(isSearching: Boolean, focus: FocusRequester) {
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focus.requestFocus()
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }
}

private const val FADE_MS = 150
private const val FADE_OUT_MS = 100
private const val RESIZE_MS = 250
