package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.Categories
import de.lau5er.whatsthere.data.Locations
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// Store aisle picker; null = no category.
@Composable
fun CategoryPicker(selected: String?, onSelected: (String?) -> Unit, modifier: Modifier = Modifier) =
    OptionPicker(Res.string.category, Categories.all, Categories::label, selected, onSelected, modifier)

// Where it is kept at home; null = not set.
@Composable
fun LocationPicker(selected: String?, onSelected: (String?) -> Unit, modifier: Modifier = Modifier) =
    OptionPicker(Res.string.location, Locations.all, Locations::label, selected, onSelected, modifier)

@Composable
private fun OptionPicker(
    title: StringResource,
    options: List<String>,
    label: (String?) -> StringResource,
    selected: String?,
    onSelected: (String?) -> Unit,
    modifier: Modifier
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(title) + ": " + stringResource(label(selected)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf<String?>(null) + options).forEach { key ->
                DropdownMenuItem(text = { Text(stringResource(label(key))) }, onClick = {
                    onSelected(key)
                    open = false
                })
            }
        }
    }
}

sealed interface GroupedRow<out T> {
    val key: String
    data class Header(val group: String?) : GroupedRow<Nothing> { override val key = "header-$group" }
    data class Item<T>(val item: T, override val key: String) : GroupedRow<T>
}

// Group headers in the given order (ungrouped last); a flat list when nothing has a group or grouping is off.
fun <T> groupedRows(
    items: List<T>,
    order: List<String>,
    grouped: Boolean,
    keyOf: (T) -> String,
    groupOf: (T) -> String?
): List<GroupedRow<T>> {
    if (!grouped || items.none { groupOf(it) != null }) return items.map { GroupedRow.Item(it, keyOf(it)) }
    val rank = order + listOf<String?>(null)
    return items.groupBy { groupOf(it).takeIf { g -> g in order } }
        .entries.sortedBy { rank.indexOf(it.key) }
        .flatMap { (group, list) -> listOf(GroupedRow.Header(group)) + list.map { GroupedRow.Item(it, keyOf(it)) } }
}

// Names typed before that start with what is being typed; tapping one fills it in.
@Composable
fun NameSuggestions(typed: String, suggest: suspend (String) -> List<String>, onPick: (String) -> Unit) {
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(typed) {
        delay(150)
        suggestions = suggest(typed).filterNot { it.equals(typed.trim(), ignoreCase = true) }
    }
    if (suggestions.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions.forEach { name -> SuggestionChip(onClick = { onPick(name) }, label = { Text(name) }) }
        }
    }
}
