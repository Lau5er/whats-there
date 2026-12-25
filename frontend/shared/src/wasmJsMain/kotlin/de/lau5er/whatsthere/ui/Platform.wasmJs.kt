package de.lau5er.whatsthere.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.close
import de.lau5er.whatsthere.resources.copy
import de.lau5er.whatsthere.resources.share
import org.jetbrains.compose.resources.stringResource
import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

private fun canShare(): Boolean = js("typeof navigator.share === 'function'")
private fun share(text: String): Unit = js("navigator.share({ text: text }).catch(function() {})")

// The Clipboard API only exists on HTTPS; the old execCommand way also works on plain HTTP (needs a click).
private fun copyToClipboard(text: String): Unit = js(
    """{
        if (window.isSecureContext && navigator.clipboard) { navigator.clipboard.writeText(text).catch(function() {}); return; }
        var t = document.createElement('textarea');
        t.value = text; t.style.position = 'fixed'; t.style.opacity = '0';
        document.body.appendChild(t); t.select();
        try { document.execCommand('copy'); } catch (e) {}
        t.remove();
    }"""
)

// The share sheet where the browser has one (phones, HTTPS); otherwise the text to select or copy.
@Composable
actual fun rememberShareText(): (String) -> Unit {
    var shown by remember { mutableStateOf<String?>(null) }
    shown?.let { text ->
        AppAlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(stringResource(Res.string.share)) },
            text = { SelectionContainer { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) } },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(text)
                    shown = null
                }) { Text(stringResource(Res.string.copy)) }
            },
            dismissButton = { TextButton(onClick = { shown = null }) { Text(stringResource(Res.string.close)) } }
        )
    }
    return { text -> if (canShare()) share(text) else shown = text }
}

actual class FileTarget(private val name: String, private val mimeType: String) {
    actual suspend fun write(bytes: ByteArray) {
        val array = Uint8Array(bytes.size)
        bytes.forEachIndexed { i, b -> array[i] = b }
        val blob = Blob(JsArray<JsAny?>().apply { set(0, array) }, BlobPropertyBag(type = mimeType))
        val url = URL.createObjectURL(blob)
        (document.createElement("a") as HTMLAnchorElement).apply {
            href = url
            download = name
            click()
        }
        window.setTimeout({ URL.revokeObjectURL(url); null }, REVOKE_DELAY_MS)
    }
}

@Composable
actual fun rememberFileSaver(mimeType: String, onPicked: (FileTarget) -> Unit): (suggestedName: String) -> Unit =
    { name -> onPicked(FileTarget(name, mimeType)) }

@Composable
actual fun rememberLocalNetworkAccess(onDenied: () -> Unit): (action: () -> Unit) -> Unit = { it() }

// The download has started by then; the object URL can go.
private const val REVOKE_DELAY_MS = 1_000
