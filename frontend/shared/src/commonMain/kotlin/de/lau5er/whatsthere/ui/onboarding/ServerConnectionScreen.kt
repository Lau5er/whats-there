package de.lau5er.whatsthere.ui.onboarding

import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.rememberLocalNetworkAccess
import de.lau5er.whatsthere.ui.submitOnEnter
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun ServerConnectionScreen(
    authRepository: AuthRepository,
    onConnected: () -> Unit
) {
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { serverUrl = authRepository.getServerUrl() }

    val trimmedUrl = serverUrl.trim()
    val isValidUrl = trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")
    val urlError = if (trimmedUrl.isNotEmpty() && !isValidUrl) stringResource(Res.string.url_scheme) else null
    val canConnect = trimmedUrl.isNotEmpty() && isValidUrl && !isLoading

    fun connect() {
        scope.launch {
            isLoading = true
            errorMessage = null
            authRepository.saveServerUrl(serverUrl.trim())
            val result = authRepository.checkServer()
            isLoading = false
            if (result.isSuccess) {
                authRepository.markServerConfigured()
                onConnected()
            } else {
                val e = result.exceptionOrNull()
                errorMessage = getString(Res.string.server_unreachable, e?.message ?: e?.let { it::class.simpleName }.orEmpty())
            }
        }
    }

    val localNetworkError = stringResource(Res.string.local_network_required)
    val withLocalNetwork = rememberLocalNetworkAccess(onDenied = { errorMessage = localNetworkError })

    OnboardingScaffold(title = stringResource(Res.string.connect_title)) {
        OnboardingHeader(
            headline = stringResource(Res.string.connect_title),
            subtitle = stringResource(Res.string.connect_subtitle)
        )

        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            modifier = Modifier.fillMaxWidth().submitOnEnter(canConnect) { withLocalNetwork(::connect) },
            label = { Text(stringResource(Res.string.server_url)) },
            placeholder = { Text("https://whatsthere.example.com") },
            singleLine = true,
            enabled = !isLoading,
            isError = urlError != null,
            supportingText = { if (urlError != null) Text(urlError) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canConnect) withLocalNetwork(::connect) }),
            colors = onboardingFieldColors()
        )

        OnboardingButton(
            stringResource(Res.string.connect),
            enabled = canConnect,
            isLoading = isLoading,
            onClick = { withLocalNetwork(::connect) }
        )
        errorMessage?.let { OnboardingError(it) }
    }
}
