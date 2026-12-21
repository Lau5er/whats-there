package de.lau5er.whatsthere.ui.onboarding

import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.lau5er.whatsthere.network.AuthRepository
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextLight
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.launch

@Composable
fun ServerConnectionScreen(
    authRepository: AuthRepository,
    onConnected: () -> Unit
) {
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Load initial server URL
    LaunchedEffect(Unit) {
        serverUrl = authRepository.getServerUrl()
    }

    val trimmedUrl = serverUrl.trim()
    val isValidUrl = trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")
    val urlError = if (trimmedUrl.isNotEmpty() && !isValidUrl) {
        stringResource(R.string.url_scheme)
    } else {
        null
    }
    val canConnect = trimmedUrl.isNotEmpty() && isValidUrl && !isLoading

    val context = LocalContext.current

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
                errorMessage = context.getString(R.string.server_unreachable, e?.message ?: e?.javaClass?.simpleName.orEmpty())
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            connect()
        } else {
            errorMessage = context.getString(R.string.local_network_required)
        }
    }

    OnboardingScaffold(title = stringResource(R.string.connect_title)) {
        OnboardingHeader(
            headline = stringResource(R.string.connect_title),
            subtitle = stringResource(R.string.connect_subtitle)
        )

        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.server_url)) },
            placeholder = { Text("https://whatsthere.example.com") },
            singleLine = true,
            enabled = !isLoading,
            isError = urlError != null,
            supportingText = {
                if (urlError != null) Text(urlError)
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done
            ),
            colors = onboardingFieldColors()
        )

        Button(
            onClick = {
                // Local network permission is required on API 37+ (literal used because
                // Build.VERSION_CODES may not define it in this SDK).
                val needsPermission = Build.VERSION.SDK_INT >= 37 &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_LOCAL_NETWORK
                    ) != PackageManager.PERMISSION_GRANTED
                if (needsPermission) {
                    permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                } else {
                    connect()
                }
            },
            enabled = canConnect,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Turquoise,
                contentColor = SurfaceWhite,
                disabledContainerColor = TextLight,
                disabledContentColor = SurfaceWhite
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = SurfaceWhite,
                    strokeWidth = 2.dp
                )
            } else {
                Text(text = stringResource(R.string.connect), fontWeight = FontWeight.Bold)
            }
        }

        errorMessage?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
