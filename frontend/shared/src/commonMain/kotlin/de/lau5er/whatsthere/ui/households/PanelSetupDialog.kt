package de.lau5er.whatsthere.ui.households

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.lau5er.whatsthere.data.normalizePanelCode
import de.lau5er.whatsthere.resources.*
import de.lau5er.whatsthere.ui.AppAlertDialog
import de.lau5er.whatsthere.ui.PasswordField
import de.lau5er.whatsthere.ui.scan.BarcodeAnalyzer
import de.lau5er.whatsthere.ui.scan.CameraPreview
import de.lau5er.whatsthere.ui.scan.rememberCameraPermission
import org.jetbrains.compose.resources.stringResource

private const val MAX_SSID_BYTES = 32
private val CAMERA_HEIGHT = 240.dp
private val WIFI_PASSWORD_LENGTH = 8..63

@Composable
fun PanelSetupDialog(onDismiss: () -> Unit, onConfirm: (code: String, ssid: String, wifiPassword: String) -> Unit) {
    var typedCode by remember { mutableStateOf("") }
    var ssid by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val code = normalizePanelCode(typedCode)
    val valid = code != null && ssid.encodeToByteArray().size in 1..MAX_SSID_BYTES &&
        (password.isEmpty() || password.encodeToByteArray().size in WIFI_PASSWORD_LENGTH)
    AppAlertDialog(
        hasInput = true,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.panel_setup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.panel_setup_hint))
                PanelCodeScanner { typedCode = it }
                OutlinedTextField(
                    typedCode, { typedCode = it }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.panel_code)) }, singleLine = true
                )
                WifiNameField(ssid) { ssid = it }
                PasswordField(password, { password = it }, stringResource(Res.string.wifi_password), Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { code?.let { onConfirm(it, ssid, password) } }, enabled = valid) {
                Text(stringResource(Res.string.panel_connect))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

// A button that turns into the camera picture until it sees the QR code on the panel.
@Composable
private fun PanelCodeScanner(onCode: (String) -> Unit) {
    val camera = rememberCameraPermission()
    var scanning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    if (!scanning || !camera.granted) {
        OutlinedButton(onClick = {
            error = null
            scanning = true
            if (!camera.granted) camera.request()
        }) { Text(stringResource(Res.string.panel_scan)) }
        error?.let { Text(it) }
        return
    }
    lateinit var analyzer: BarcodeAnalyzer
    analyzer = remember {
        BarcodeAnalyzer(qrCodes = true) { scanned ->
            val code = normalizePanelCode(scanned)
            if (code == null) {
                analyzer.reset() // some other QR code
            } else {
                onCode(code)
                scanning = false
            }
        }
    }
    DisposableEffect(Unit) { onDispose { analyzer.close() } }
    CameraPreview(
        analyzer, retryKey = 0,
        onError = { error = it; scanning = false },
        modifier = Modifier.fillMaxWidth().height(CAMERA_HEIGHT)
    )
}

// Looks for the 2.4 GHz networks nearby, asking for the permission if needed. An empty list: none found or not allowed.
@Composable
expect fun rememberNearbyWifi(onResult: (List<String>) -> Unit): () -> Unit

// Picked from the networks nearby, or typed (hidden networks, no permission).
@Composable
private fun WifiNameField(ssid: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var networks by remember { mutableStateOf<List<String>?>(null) } // null = still looking
    val search = rememberNearbyWifi { networks = it }
    Box {
        OutlinedTextField(
            ssid, onChange, Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.wifi_name)) }, singleLine = true,
            trailingIcon = {
                IconButton(onClick = { open = true; search() }) {
                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(Res.string.wifi_nearby))
                }
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val found = networks
            if (found.isNullOrEmpty()) {
                val hint = if (found == null) Res.string.wifi_searching else Res.string.wifi_none_found
                DropdownMenuItem(text = { Text(stringResource(hint)) }, onClick = {}, enabled = false)
            }
            found?.forEach { name -> DropdownMenuItem(text = { Text(name) }, onClick = { onChange(name); open = false }) }
        }
    }
}
