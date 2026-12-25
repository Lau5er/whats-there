package de.lau5er.whatsthere.ui.about

import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import de.lau5er.whatsthere.AppBuild
import de.lau5er.whatsthere.data.AppContainer
import de.lau5er.whatsthere.network.bodyOrNull
import de.lau5er.whatsthere.ui.readableWidth
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextMedium
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

private const val SOURCE_URL = "https://github.com/lau5er/whats-there"

@Composable
fun AboutScreen(onBack: () -> Unit, onLicensesClick: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val app = AppContainer.instance
    var serverUrl by remember { mutableStateOf("") }
    var serverVersion by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        serverUrl = app.session.getServerUrl()
        serverVersion = try {
            app.api.healthApi().getHealth().bodyOrNull()?.version?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    fun open(url: String) = uriHandler.openUri(url)

    SubPage(stringResource(Res.string.about), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Section {
                Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.about_app_version, AppBuild.VERSION_NAME), color = TextMedium)
                Text(stringResource(Res.string.about_server, serverUrl), color = TextMedium)
                Text(
                    stringResource(Res.string.about_server_version, serverVersion ?: stringResource(Res.string.about_unknown)),
                    color = TextMedium
                )
            }
            UpdateCheckSection()
            Section {
                Text(stringResource(Res.string.about_license), fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.about_license_text))
                TextButton(onClick = { open(SOURCE_URL) }) { Text(stringResource(Res.string.about_source)) }
            }
            Section {
                Text(stringResource(Res.string.about_data), fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.about_data_text))
                TextButton(onClick = { open("https://world.openfoodfacts.org") }) { Text("Open Food Facts") }
                TextButton(onClick = onLicensesClick) { Text(stringResource(Res.string.about_open_source)) }
            }
        }
    }
}

// Opt-in update check: only the Android app updates itself (the web app is always the server's version).
@Composable
expect fun UpdateCheckSection()

// Licenses of all libraries in the app, collected at build time.
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val libraries by produceLibraries { Res.readBytes("files/aboutlibraries.json").decodeToString() }
    SubPage(stringResource(Res.string.about_open_source), onBack) {
        LibrariesContainer(libraries, Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            SubPageTopBar(title, onBack = onBack)
        }
    ) { padding -> Column(Modifier.padding(padding)) { content() } }
}

@Composable
internal fun Section(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}
