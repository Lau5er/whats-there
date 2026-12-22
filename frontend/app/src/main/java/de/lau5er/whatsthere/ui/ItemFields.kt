package de.lau5er.whatsthere.ui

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.Categories
import kotlinx.coroutines.delay

// Store aisle picker; null = no category.
@Composable
fun CategoryPicker(selected: String?, onSelected: (String?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.category) + ": " + stringResource(Categories.label(selected)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf<String?>(null) + Categories.all).forEach { key ->
                DropdownMenuItem(text = { Text(stringResource(Categories.label(key))) }, onClick = {
                    onSelected(key)
                    open = false
                })
            }
        }
    }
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
