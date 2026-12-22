package de.lau5er.whatsthere.ui.about

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import de.lau5er.whatsthere.BuildConfig
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.CancellationException

private const val SOURCE_URL = "https://github.com/lau5er/whats-there"

@Composable
fun AboutScreen(onBack: () -> Unit, onLicensesClick: () -> Unit) {
    val context = LocalContext.current
    val app = remember { AppContainer.get(context) }
    var serverUrl by remember { mutableStateOf("") }
    var serverVersion by remember { mutableStateOf<String?>(null) }
    var updateChecks by remember { mutableStateOf(app.session.updateChecksEnabled) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        serverUrl = app.session.getServerUrl()
        serverVersion = try {
            app.api.healthApi().getHealth().body()?.version?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))

    SubPage(stringResource(R.string.about), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Section {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.about_app_version, BuildConfig.VERSION_NAME), color = TextMedium)
                Text(stringResource(R.string.about_server, serverUrl), color = TextMedium)
                Text(stringResource(R.string.about_server_version, serverVersion ?: stringResource(R.string.about_unknown)), color = TextMedium)
            }
            Section {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.update_check), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Switch(
                        checked = updateChecks,
                        enabled = app.updates.isSupported,
                        onCheckedChange = { on ->
                            updateChecks = on
                            app.session.updateChecksEnabled = on
                            scope.launch { app.updates.checkIfDue(force = on) }
                        }
                    )
                }
                Text(stringResource(R.string.update_check_hint), color = TextMedium, style = MaterialTheme.typography.bodySmall)
                if (!app.updates.isSupported) {
                    Text(stringResource(R.string.update_check_debug), color = TextMedium, style = MaterialTheme.typography.bodySmall)
                }
            }
            Section {
                Text(stringResource(R.string.about_license), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.about_license_text))
                TextButton(onClick = { open(SOURCE_URL) }) { Text(stringResource(R.string.about_source)) }
            }
            Section {
                Text(stringResource(R.string.about_data), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.about_data_text))
                TextButton(onClick = { open("https://world.openfoodfacts.org") }) { Text("Open Food Facts") }
                TextButton(onClick = onLicensesClick) { Text(stringResource(R.string.about_open_source)) }
            }
        }
    }
}

// Licenses of all libraries in the app, collected at build time.
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val libraries by produceLibraries {
        context.resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
    }
    SubPage(stringResource(R.string.about_open_source), onBack) {
        LibrariesContainer(libraries, Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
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
    ) { padding -> Column(Modifier.padding(padding)) { content() } }
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}
