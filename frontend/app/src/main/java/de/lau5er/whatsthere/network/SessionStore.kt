package de.lau5er.whatsthere.network

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Stores session values encrypted with an AES key held in Android Keystore.
 * Provides both synchronous API for interceptors and suspend wrappers for repository compatibility.
 */
class SessionStore(private val context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val encryptionKey: SecretKey by lazy(::getOrCreateEncryptionKey)

    private companion object {
        const val PREFS_FILE = "whatsthere_session_v2"
        const val KEY_ALIAS = "whatsthere_session_encryption_key"
        const val KEY_SERVER_URL = "server_url"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_SERVER_CONFIGURED = "server_configured"
        const val KEY_USER_ID = "user_id"
        const val KEY_USERNAME = "username"
        const val KEY_IS_ADMIN = "is_admin"
        const val KEY_CURRENT_HOUSEHOLD = "current_household"
        const val KEY_CURRENT_LIST = "current_list"
        const val KEY_LOCAL_DATA_OWNER = "local_data_owner"
        const val KEY_INVITE_HINT_DISMISSED = "invite_hint_dismissed"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
        const val KEY_UPDATE_CHECKS = "update_checks"
        const val KEY_UPDATE_LAST_CHECK = "update_last_check"
        const val KEY_UPDATE_LATEST = "update_latest"
        const val KEY_UPDATE_DISMISSED = "update_dismissed"
        const val KEY_UPDATE_PROMPT_SHOWN = "update_prompt_shown"
        const val KEY_LAST_SYNC_ERROR = "last_sync_error"
        const val DEFAULT_SERVER_URL = ""
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH_BITS = 128
    }

    // Synchronous properties (for interceptors and direct access)
    var serverUrl: String
        get() = getEncryptedString(KEY_SERVER_URL) ?: DEFAULT_SERVER_URL
        set(value) = putEncryptedString(KEY_SERVER_URL, value)

    var serverConfigured: Boolean
        get() = when (getEncryptedString(KEY_SERVER_CONFIGURED)) {
            "true" -> true
            else -> false // Sicherer Fallback (verhindert Abstürze bei korrupten Daten)
        }
        set(value) = putEncryptedString(KEY_SERVER_CONFIGURED, value.toString())

    val accessToken: String?
        get() = getEncryptedString(KEY_ACCESS_TOKEN)

    val refreshToken: String?
        get() = getEncryptedString(KEY_REFRESH_TOKEN)

    var userId: String?
        get() = getEncryptedString(KEY_USER_ID)
        set(value) = putEncryptedString(KEY_USER_ID, value)

    var username: String?
        get() = getEncryptedString(KEY_USERNAME)
        set(value) = putEncryptedString(KEY_USERNAME, value)

    var isAdmin: Boolean
        get() = getEncryptedString(KEY_IS_ADMIN) == "true"
        set(value) = putEncryptedString(KEY_IS_ADMIN, value.toString())

    var currentHouseholdId: String?
        get() = getEncryptedString(KEY_CURRENT_HOUSEHOLD)
        set(value) = putEncryptedString(KEY_CURRENT_HOUSEHOLD, value)

    // "<server>|<user id>" the local database belongs to. Survives clearTokens on purpose: logging in
    // again as the same user keeps unsynced offline changes, anyone else starts from a clean database.
    var localDataOwner: String?
        get() = getEncryptedString(KEY_LOCAL_DATA_OWNER)
        set(value) = putEncryptedString(KEY_LOCAL_DATA_OWNER, value)

    var currentListId: String?
        get() = getEncryptedString(KEY_CURRENT_LIST)
        set(value) = putEncryptedString(KEY_CURRENT_LIST, value)

    // Emits whenever one of the given keys changes (and once at start).
    fun observe(vararg keys: String): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in keys) trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // False as soon as the tokens are gone, e.g. when the refresh token expired.
    fun observeLoggedIn(): Flow<Boolean> = observe(KEY_ACCESS_TOKEN).map { accessToken != null }

    // Opt-in: asks GitHub once a day for a newer release.
    var updateChecksEnabled: Boolean
        get() = getEncryptedString(KEY_UPDATE_CHECKS) == "true"
        set(value) = putEncryptedString(KEY_UPDATE_CHECKS, value.toString())

    var updateLastCheck: Long
        get() = getEncryptedString(KEY_UPDATE_LAST_CHECK)?.toLongOrNull() ?: 0L
        set(value) = putEncryptedString(KEY_UPDATE_LAST_CHECK, value.toString())

    var updateLatest: String? // "<version> <apk url>" of the newest release seen
        get() = getEncryptedString(KEY_UPDATE_LATEST)
        set(value) = putEncryptedString(KEY_UPDATE_LATEST, value)

    var updatePromptShown: Boolean // the one-time "how do you want updates?" question
        get() = getEncryptedString(KEY_UPDATE_PROMPT_SHOWN) == "true"
        set(value) = putEncryptedString(KEY_UPDATE_PROMPT_SHOWN, value.toString())

    var updateDismissed: String? // version the user said "later" to
        get() = getEncryptedString(KEY_UPDATE_DISMISSED)
        set(value) = putEncryptedString(KEY_UPDATE_DISMISSED, value)

    var notificationsAsked: Boolean
        get() = getEncryptedString(KEY_NOTIFICATIONS_ASKED) == "true"
        set(value) = putEncryptedString(KEY_NOTIFICATIONS_ASKED, value.toString())

    var inviteHintDismissed: Boolean
        get() = getEncryptedString(KEY_INVITE_HINT_DISMISSED) == "true"
        set(value) = putEncryptedString(KEY_INVITE_HINT_DISMISSED, value.toString())

    fun observeInviteHintDismissed(): Flow<Boolean> = observe(KEY_INVITE_HINT_DISMISSED).map { inviteHintDismissed }

    fun observeSelection(): Flow<Unit> = observe(KEY_CURRENT_HOUSEHOLD, KEY_CURRENT_LIST, KEY_IS_ADMIN, KEY_USER_ID)

    var lastSyncError: String?
        get() = getEncryptedString(KEY_LAST_SYNC_ERROR)
        set(value) = putEncryptedString(KEY_LAST_SYNC_ERROR, value)

    fun observeLastSyncError(): Flow<String?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LAST_SYNC_ERROR) trySend(lastSyncError)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(lastSyncError)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun saveTokens(access: String, refresh: String) {
        prefs.edit {
            putString(KEY_ACCESS_TOKEN, encrypt(access))
                .putString(KEY_REFRESH_TOKEN, encrypt(refresh))
        }
    }

    fun clearTokens() {
        prefs.edit {
            remove(KEY_ACCESS_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_USER_ID)
                .remove(KEY_USERNAME)
                .remove(KEY_IS_ADMIN)
                .remove(KEY_CURRENT_HOUSEHOLD)
                .remove(KEY_CURRENT_LIST)
                .remove(KEY_LAST_SYNC_ERROR)
        }
    }

    private fun getEncryptedString(key: String): String? =
        prefs.getString(key, null)?.let(::decrypt)

    private fun putEncryptedString(key: String, value: String?) {
        prefs.edit {
            if (value == null) remove(key) else putString(key, encrypt(value))
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey)
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val payload = ByteBuffer.allocate(cipher.iv.size + encrypted.size)
            .put(cipher.iv)
            .put(encrypted)
            .array()
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String? {
        return try {
            val payload = Base64.decode(value, Base64.NO_WRAP)
            if (payload.size <= GCM_IV_LENGTH) return null

            val buffer = ByteBuffer.wrap(payload)
            val iv = ByteArray(GCM_IV_LENGTH).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                encryptionKey,
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            // Falls der Keystore-Schlüssel ungültig wird (z. B. nach Android-Sicherheitsupdate),
            // Session leeren statt App-Absturz. Der Nutzer landet sauber auf dem Login-Screen.
            clearTokens()
            null
        }
    }

    private fun getOrCreateEncryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    // Suspend wrappers for repository compatibility
    suspend fun getServerUrl(): String = withContext(Dispatchers.IO) { serverUrl }
    suspend fun isServerConfigured(): Boolean = withContext(Dispatchers.IO) { serverConfigured }
    suspend fun getAccessToken(): String? = withContext(Dispatchers.IO) { accessToken }
    suspend fun getRefreshToken(): String? = withContext(Dispatchers.IO) { refreshToken }

    suspend fun setServerUrl(url: String) = withContext(Dispatchers.IO) { serverUrl = url }
    suspend fun setServerConfigured(configured: Boolean) = withContext(Dispatchers.IO) { serverConfigured = configured }

    // Direkte synchrone Getter für OkHttp-Interceptoren (ohne runBlocking-Overhead!)
    fun getAccessTokenBlocking(): String? = accessToken
    fun getRefreshTokenBlocking(): String? = refreshToken
    fun getServerUrlBlocking(): String = serverUrl
}