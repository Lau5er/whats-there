package de.lau5er.whatsthere.data

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import de.lau5er.whatsthere.appContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal const val PANEL_SSID = "WhatsThere-Panel"
private const val PANEL_URL = "http://192.168.4.1/setup" // plain HTTP inside the panel's own encrypted Wi-Fi
private const val JOIN_TIMEOUT_MS = 60_000
private const val REQUEST_TIMEOUT_MS = 10_000

actual val canSetUpPanel: Boolean = true

actual suspend fun sendToPanel(panelCode: String, body: String) {
    val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    val request = NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .setNetworkSpecifier(WifiNetworkSpecifier.Builder().setSsid(PANEL_SSID).setWpa2Passphrase(panelCode).build())
        .build()
    val joined = CompletableDeferred<Network>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { joined.complete(network) }
        override fun onUnavailable() { joined.completeExceptionally(IOException("Panel Wi-Fi not joined")) }
    }
    connectivity.requestNetwork(request, callback, JOIN_TIMEOUT_MS)
    try {
        val network = joined.await()
        withContext(Dispatchers.IO) { post(network, body) }
    } finally {
        connectivity.unregisterNetworkCallback(callback) // the phone returns to its usual network
    }
}

private fun post(network: Network, body: String) {
    val connection = network.openConnection(URL(PANEL_URL)) as HttpURLConnection
    try {
        connection.connectTimeout = REQUEST_TIMEOUT_MS
        connection.readTimeout = REQUEST_TIMEOUT_MS
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        if (connection.responseCode != HttpURLConnection.HTTP_NO_CONTENT) throw IOException("Panel answered ${connection.responseCode}")
    } finally {
        connection.disconnect()
    }
}
