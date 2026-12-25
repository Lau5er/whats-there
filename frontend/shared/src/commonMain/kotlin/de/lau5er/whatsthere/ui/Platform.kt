package de.lau5er.whatsthere.ui

import androidx.compose.runtime.Composable

// Platform pieces of the UI. Android: share sheet and system file picker; browser: Web Share and downloads.

// Opens the share sheet for a text (browser without Web Share: copies it to the clipboard).
@Composable
expect fun rememberShareText(): (String) -> Unit

// Where a file the user chose to save goes.
expect class FileTarget {
    suspend fun write(bytes: ByteArray)
}

// Asks where to save a file (Android) or saves it as a download (browser), then calls onPicked.
@Composable
expect fun rememberFileSaver(mimeType: String, onPicked: (FileTarget) -> Unit): (suggestedName: String) -> Unit

// Runs an action that talks to the server, after asking for Android's local network permission when needed.
@Composable
expect fun rememberLocalNetworkAccess(onDenied: () -> Unit): (action: () -> Unit) -> Unit
