package de.lau5er.whatsthere.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.HistoryEntry
import de.lau5er.whatsthere.data.HistoryStats
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Turquoise, titleContentColor = OnTurquoise, navigationIconContentColor = OnTurquoise
                )
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                HistoryState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                HistoryState.Offline -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.history_offline), color = TextMedium)
                    TextButton(onClick = { viewModel.load() }) { Text(stringResource(R.string.try_again)) }
                }
                is HistoryState.Loaded -> HistoryContent(s.entries)
            }
        }
    }
}

@Composable
private fun HistoryContent(entries: List<HistoryEntry>) {
    val zone = ZoneId.systemDefault()
    if (entries.isEmpty()) {
        Text(stringResource(R.string.history_empty), color = TextMedium, modifier = Modifier.padding(24.dp))
        return
    }
    val summary = HistoryStats.summarize(entries, Instant.now(), zone)
    val days = entries.groupBy { it.at.atZone(zone).toLocalDate() }.toList()
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Title(stringResource(R.string.history_summary, HistoryViewModel.DAYS)) }
        item {
            Section {
                Text(stringResource(R.string.history_shopping_days, "%.1f".format(summary.shoppingDaysPerWeek)))
                if (summary.topBought.isNotEmpty()) {
                    Text(stringResource(R.string.history_top_bought), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    summary.topBought.forEach { item ->
                        Line(item.name, buildString {
                            append(stringResource(R.string.history_times, item.times))
                            item.everyDays?.let { append(" · ").append(pluralStringResource(R.plurals.history_every_days, it, it)) }
                        })
                    }
                }
                if (summary.topUsed.isNotEmpty()) {
                    Text(stringResource(R.string.history_top_used), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    summary.topUsed.forEach { (name, count) -> Line(name, count.toString()) }
                }
            }
        }
        item { Title(stringResource(R.string.history_log)) }
        days.forEach { (day, dayEntries) ->
            item(key = day.toString()) { Text(dayLabel(day), color = TextMedium, style = MaterialTheme.typography.labelLarge) }
            items(dayEntries) { e ->
                val who = e.username ?: stringResource(R.string.history_someone)
                Line(
                    stringResource(if (e.bought) R.string.history_bought else R.string.history_used, who, e.quantity, e.name),
                    e.at.atZone(zone).toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                )
            }
        }
    }
}

@Composable
private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Turquoise)
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun Line(text: String, trailing: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Text(trailing, color = TextMedium, style = MaterialTheme.typography.bodySmall)
    }
}
