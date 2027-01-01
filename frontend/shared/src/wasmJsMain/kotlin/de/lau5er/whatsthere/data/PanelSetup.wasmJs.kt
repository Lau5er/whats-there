package de.lau5er.whatsthere.data

actual val canSetUpPanel: Boolean = false

actual suspend fun sendToPanel(panelCode: String, body: String): Unit = error("Not available in the browser")
