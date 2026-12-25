package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.resources.*
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import de.lau5er.whatsthere.AppBuild
import de.lau5er.whatsthere.appContext
import de.lau5er.whatsthere.network.SessionStore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.compose.resources.getString

data class AppUpdate(val version: String, val apkUrl: String)

// Pure rules, unit tested: which release is newer and which APK fits this phone.
object UpdateRules {
    // "v1.2.0" > "1.1.9"; anything that is not a plain release number (dev builds) never counts.
    fun isNewer(latest: String, current: String): Boolean {
        val l = parse(latest) ?: return false
        val c = parse(current) ?: return false
        return l.zip(c).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: (l.size > c.size)
    }

    private fun parse(version: String): List<Int>? = version.removePrefix("v").split('.')
        .map { it.toIntOrNull() ?: return null }.takeIf { it.isNotEmpty() }

    // The APK for the phone's preferred CPU type, else the universal one.
    fun pickApk(assetUrls: List<String>, abis: List<String>): String? =
        abis.firstNotNullOfOrNull { abi -> assetUrls.firstOrNull { it.endsWith("-$abi.apk") } }
            ?: assetUrls.firstOrNull { it.endsWith("-universal.apk") }

    // GitHub "latest release" JSON -> version and APK.
    fun fromGitHubRelease(json: String, abis: List<String>): AppUpdate? {
        val release = Json.parseToJsonElement(json).jsonObject
        val tag = release["tag_name"]?.jsonPrimitive?.content ?: return null
        val urls = release["assets"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["browser_download_url"]?.jsonPrimitive?.content }
        return pickApk(urls, abis)?.let { AppUpdate(tag.removePrefix("v"), it) }
    }
}

// Opt-in update check against the GitHub releases of AppBuild.UPDATE_REPO, and installing the APK.
// Android only accepts the update when it is signed with the same key as the installed app.
class AppUpdater(private val context: Context, private val session: SessionStore) {
    private val http = OkHttpClient()
    private val _available = MutableStateFlow<AppUpdate?>(null)
    val available: StateFlow<AppUpdate?> = _available
    private val _progress = MutableStateFlow<Int?>(null) // percent while downloading
    val progress: StateFlow<Int?> = _progress

    // Debug builds carry no release number and a different signing key: they never update this way.
    val isSupported = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0

    suspend fun checkIfDue(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!isSupported || !session.updateChecksEnabled) {
            _available.value = null
            return@withContext
        }
        val due = force || System.currentTimeMillis() - session.updateLastCheck > TimeUnit.HOURS.toMillis(24)
        if (due) resultOf { fetchLatest() } // offline: try again next time
        _available.value = session.updateLatest?.split(' ')?.takeIf { it.size == 2 }
            ?.let { (version, url) -> AppUpdate(version, url) }
            ?.takeIf { UpdateRules.isNewer(it.version, AppBuild.VERSION_NAME) && it.version != session.updateDismissed }
    }

    // Asked for on the About page: checks right away, also with automatic checks off or after "later".
    suspend fun checkNow(): Result<AppUpdate?> = withContext(Dispatchers.IO) {
        resultOf {
            fetchLatest()?.takeIf { UpdateRules.isNewer(it.version, AppBuild.VERSION_NAME) }.also { _available.value = it }
        }
    }

    // The latest GitHub release with an APK for this phone; remembered for the next start.
    private fun fetchLatest(): AppUpdate? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${AppBuild.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "WhatsThere-App")
            .build()
        return http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            UpdateRules.fromGitHubRelease(response.body.string(), Build.SUPPORTED_ABIS.toList()).also { update ->
                session.updateLatest = update?.let { "${it.version} ${it.apkUrl}" }
                session.updateLastCheck = System.currentTimeMillis()
            }
        }
    }

    fun dismiss(update: AppUpdate) {
        session.updateDismissed = update.version
        _available.value = null
    }

    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    // Installed by an app that keeps it up to date anyway (Obtainium, F-Droid clients): no need to ask.
    val installedByUpdaterApp: Boolean
        get() = runCatching { context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName }
            .getOrNull() in UPDATER_APPS

    // Ask once, after the first sign-in, whether the app should check for updates itself.
    val shouldAskOnce: Boolean get() = isSupported && !session.updatePromptShown && !installedByUpdaterApp

    fun answerPrompt(enable: Boolean) {
        session.updatePromptShown = true
        session.updateChecksEnabled = enable
    }

    private companion object {
        val UPDATER_APPS = setOf(
            "dev.imranr.obtainium", "dev.imranr.obtainium.fdroid", // Obtainium
            "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid" // F-Droid clients
        )
    }

    // Downloads the APK and hands it to Android's installer, which asks the user to confirm.
    suspend fun install(update: AppUpdate): Result<Unit> = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "update.apk")
        try { resultOf {
            _progress.value = 0
            http.newCall(Request.Builder().url(update.apkUrl).header("User-Agent", "WhatsThere-App").build()).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val total = response.body.contentLength()
                response.body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer).takeIf { it >= 0 } ?: break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) _progress.value = (done * PERCENT / total).toInt()
                        }
                    }
                }
            }
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                .apply { setAppPackageName(context.packageName) }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { s ->
                s.openWrite("update.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    s.fsync(out)
                }
                val callback = PendingIntent.getBroadcast(
                    context, sessionId, Intent(context, UpdateInstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE // the installer adds its status
                )
                s.commit(callback.intentSender)
            }
        } } finally {
            file.delete()
            _progress.value = null
        }
    }
}

// Status from Android's installer: show its confirmation dialog, or report a failure.
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // the user said no
            else -> Toast.makeText(
                context,
                runBlocking { getString(Res.string.update_failed, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()) },
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

// One updater for the app (the container itself is shared with the browser, which has no updates).
private val updater by lazy { AppUpdater(appContext, AppContainer.instance.session) }
val AppContainer.updates: AppUpdater get() = updater

private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

private const val PERCENT = 100
