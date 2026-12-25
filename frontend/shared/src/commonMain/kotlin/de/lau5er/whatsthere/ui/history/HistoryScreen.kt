package de.lau5er.whatsthere.ui.history

import kotlinx.datetime.TimeZoneContext
import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lau5er.whatsthere.data.HistoryEntry
import de.lau5er.whatsthere.data.HistoryStats
import de.lau5er.whatsthere.ui.formatDecimal
import de.lau5er.whatsthere.ui.formatMediumDate
import de.lau5er.whatsthere.ui.formatShortTime
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.today
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            SubPageTopBar(stringResource(Res.string.history), onBack = onBack)
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                HistoryState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                HistoryState.Offline -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(Res.string.history_offline), color = TextMedium)
                    TextButton(onClick = { viewModel.load() }) { Text(stringResource(Res.string.try_again)) }
                }
                is HistoryState.Loaded -> HistoryContent(s.entries)
            }
        }
    }
}

@Composable
private fun HistoryContent(entries: List<HistoryEntry>) {
    val zone = TimeZoneContext.System.currentTimeZone()
    if (entries.isEmpty()) {
        Text(stringResource(Res.string.history_empty), color = TextMedium, modifier = Modifier.padding(24.dp))
        return
    }
    val summary = HistoryStats.summarize(entries, Clock.System.now(), zone)
    val days = entries.groupBy { it.at.toLocalDateTime(zone).date }.toList()
    LazyColumn(
        modifier = Modifier.fillMaxSize().readableWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Title(stringResource(Res.string.history_summary, HistoryViewModel.DAYS)) }
        item {
            Section {
                Text(stringResource(Res.string.history_shopping_days, formatDecimal(summary.shoppingDaysPerWeek, 1)))
                if (summary.topBought.isNotEmpty()) {
                    Text(
                        stringResource(Res.string.history_top_bought),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    summary.topBought.forEach { item ->
                        Line(item.name, buildString {
                            append(stringResource(Res.string.history_times, item.times))
                            item.everyDays?.let { append(" · ").append(pluralStringResource(Res.plurals.history_every_days, it, it)) }
                        })
                    }
                }
                if (summary.topUsed.isNotEmpty()) {
                    Text(stringResource(Res.string.history_top_used), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    summary.topUsed.forEach { (name, count) -> Line(name, count.toString()) }
                }
            }
        }
        item { Title(stringResource(Res.string.history_log)) }
        days.forEach { (day, dayEntries) ->
            item(key = day.toString()) { Text(dayLabel(day), color = TextMedium, style = MaterialTheme.typography.labelLarge) }
            items(dayEntries) { e ->
                val who = e.username ?: stringResource(Res.string.history_someone)
                Line(
                    stringResource(if (e.bought) Res.string.history_bought else Res.string.history_used, who, e.quantity, e.name),
                    formatShortTime(e.at.toLocalDateTime(zone).time)
                )
            }
        }
    }
}

@Composable
private fun dayLabel(day: LocalDate): String {
    val today = today()
    return when (day) {
        today -> stringResource(Res.string.today)
        today.minus(DatePeriod(days = 1)) -> stringResource(Res.string.yesterday)
        else -> formatMediumDate(day)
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
