package de.lau5er.whatsthere.network

import kotlin.uuid.Uuid
import kotlin.uuid.ExperimentalUuidApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

// Small persistent string map: encrypted SharedPreferences on Android, localStorage in the browser.
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?) = putAll(mapOf(key to value))
    fun putAll(values: Map<String, String?>)
    val changes: Flow<String> // keys as they change
}

expect fun createKeyValueStore(): KeyValueStore

class SessionStore(private val store: KeyValueStore = createKeyValueStore()) {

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
        const val KEY_SECURITY_ALERT_SEEN = "security_alert_seen"
        const val KEY_NEARBY_PROMPTED = "nearby_prompted"
        const val KEY_PANTRY_GROUPED = "pantry_grouped"
        const val KEY_DEVICE_KEY = "device_key"
        const val KEY_VERSION_HINT_DISMISSED = "version_hint_dismissed"
        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_STORE_ALERTS_ASKED = "store_alerts_asked"
        const val KEY_PANTRY_SORT = "pantry_sort"
        const val KEY_SECURITY_ALERT_NOTIFIED = "security_alert_notified"
        const val DEFAULT_SERVER_URL = ""
    }

    // Synchronous properties (for interceptors and direct access)
    var serverUrl: String
        get() = store.get(KEY_SERVER_URL) ?: DEFAULT_SERVER_URL
        set(value) = store.put(KEY_SERVER_URL, value)

    var serverConfigured: Boolean
        get() = when (store.get(KEY_SERVER_CONFIGURED)) {
            "true" -> true
            else -> false // Sicherer Fallback (verhindert Abstürze bei korrupten Daten)
        }
        set(value) = store.put(KEY_SERVER_CONFIGURED, value.toString())

    val accessToken: String?
        get() = store.get(KEY_ACCESS_TOKEN)

    val refreshToken: String?
        get() = store.get(KEY_REFRESH_TOKEN)

    var userId: String?
        get() = store.get(KEY_USER_ID)
        set(value) = store.put(KEY_USER_ID, value)

    var username: String?
        get() = store.get(KEY_USERNAME)
        set(value) = store.put(KEY_USERNAME, value)

    var isAdmin: Boolean
        get() = store.get(KEY_IS_ADMIN) == "true"
        set(value) = store.put(KEY_IS_ADMIN, value.toString())

    var currentHouseholdId: String?
        get() = store.get(KEY_CURRENT_HOUSEHOLD)
        set(value) = store.put(KEY_CURRENT_HOUSEHOLD, value)

    // "<server>|<user id>" the local database belongs to. Survives clearTokens on purpose: logging in
    // again as the same user keeps unsynced offline changes, anyone else starts from a clean database.
    var localDataOwner: String?
        get() = store.get(KEY_LOCAL_DATA_OWNER)
        set(value) = store.put(KEY_LOCAL_DATA_OWNER, value)

    var currentListId: String?
        get() = store.get(KEY_CURRENT_LIST)
        set(value) = store.put(KEY_CURRENT_LIST, value)

    // Emits whenever one of the given keys changes (and once at start).
    fun observe(vararg keys: String): Flow<Unit> =
        store.changes.filter { it in keys }.map { }.onStart { emit(Unit) }

    // False as soon as the tokens are gone, e.g. when the refresh token expired.
    fun observeLoggedIn(): Flow<Boolean> = observe(KEY_ACCESS_TOKEN).map { accessToken != null }

    // Opt-in: asks GitHub once a day for a newer release.
    var updateChecksEnabled: Boolean
        get() = store.get(KEY_UPDATE_CHECKS) == "true"
        set(value) = store.put(KEY_UPDATE_CHECKS, value.toString())

    var updateLastCheck: Long
        get() = store.get(KEY_UPDATE_LAST_CHECK)?.toLongOrNull() ?: 0L
        set(value) = store.put(KEY_UPDATE_LAST_CHECK, value.toString())

    var updateLatest: String? // "<version> <apk url>" of the newest release seen
        get() = store.get(KEY_UPDATE_LATEST)
        set(value) = store.put(KEY_UPDATE_LATEST, value)

    var updatePromptShown: Boolean // the one-time "how do you want updates?" question
        get() = store.get(KEY_UPDATE_PROMPT_SHOWN) == "true"
        set(value) = store.put(KEY_UPDATE_PROMPT_SHOWN, value.toString())

    // First-run setup (permissions, update checks) answered; it is not shown again.
    var setupDone: Boolean
        get() = store.get(KEY_SETUP_DONE) == "true"
        set(value) = store.put(KEY_SETUP_DONE, value.toString())

    // The store-alerts question (location) was answered, also with "not now".
    var storeAlertsAsked: Boolean
        get() = store.get(KEY_STORE_ALERTS_ASKED) == "true"
        set(value) = store.put(KEY_STORE_ALERTS_ASKED, value.toString())

    // "app|server" versions whose mismatch hint the user closed.
    var versionHintDismissed: String?
        get() = store.get(KEY_VERSION_HINT_DISMISSED)
        set(value) = store.put(KEY_VERSION_HINT_DISMISSED, value)

    var updateDismissed: String? // version the user said "later" to
        get() = store.get(KEY_UPDATE_DISMISSED)
        set(value) = store.put(KEY_UPDATE_DISMISSED, value)

    var notificationsAsked: Boolean
        get() = store.get(KEY_NOTIFICATIONS_ASKED) == "true"
        set(value) = store.put(KEY_NOTIFICATIONS_ASKED, value.toString())

    var inviteHintDismissed: Boolean
        get() = store.get(KEY_INVITE_HINT_DISMISSED) == "true"
        set(value) = store.put(KEY_INVITE_HINT_DISMISSED, value.toString())

    fun observeInviteHintDismissed(): Flow<Boolean> = observe(KEY_INVITE_HINT_DISMISSED).map { inviteHintDismissed }

    fun observeSelection(): Flow<Unit> = observe(KEY_CURRENT_HOUSEHOLD, KEY_CURRENT_LIST, KEY_IS_ADMIN, KEY_USER_ID)

    // Admins: newest repeated-failed-login burst the user has looked at / been notified about (ISO instant).
    // "<store location id>|<date>" of the last "you are near ..." question, so it comes once a day per store.
    var nearbyPrompted: String?
        get() = store.get(KEY_NEARBY_PROMPTED)
        set(value) = store.put(KEY_NEARBY_PROMPTED, value)

    // Identifies this installation to the server, so it counts as a known device: others' wrong passwords
    // then do not lock the user out here. Random (UUIDs are cryptographically random) and kept on logout.
    @OptIn(ExperimentalUuidApi::class)
    val deviceKey: String
        get() = store.get(KEY_DEVICE_KEY)
            ?: (Uuid.random().toHexString() + Uuid.random().toHexString()).also { store.put(KEY_DEVICE_KEY, it) }

    // Pantry list: grouped by storage place (default) and sorted by name or quantity (PantrySort).
    var pantryGroupedByLocation: Boolean
        get() = store.get(KEY_PANTRY_GROUPED) != "false"
        set(value) = store.put(KEY_PANTRY_GROUPED, value.toString())

    var pantrySort: String?
        get() = store.get(KEY_PANTRY_SORT)
        set(value) = store.put(KEY_PANTRY_SORT, value)

    var securityAlertSeen: String?
        get() = store.get(KEY_SECURITY_ALERT_SEEN)
        set(value) = store.put(KEY_SECURITY_ALERT_SEEN, value)

    var securityAlertNotified: String?
        get() = store.get(KEY_SECURITY_ALERT_NOTIFIED)
        set(value) = store.put(KEY_SECURITY_ALERT_NOTIFIED, value)

    var lastSyncError: String?
        get() = store.get(KEY_LAST_SYNC_ERROR)
        set(value) = store.put(KEY_LAST_SYNC_ERROR, value)

    fun observeLastSyncError(): Flow<String?> = observe(KEY_LAST_SYNC_ERROR).map { lastSyncError }

    fun saveTokens(access: String, refresh: String) {
        store.putAll(mapOf(KEY_ACCESS_TOKEN to access, KEY_REFRESH_TOKEN to refresh))
    }

    fun clearTokens() {
        store.putAll(
            listOf(
                KEY_ACCESS_TOKEN, KEY_REFRESH_TOKEN, KEY_USER_ID, KEY_USERNAME, KEY_IS_ADMIN,
                KEY_CURRENT_HOUSEHOLD, KEY_CURRENT_LIST, KEY_LAST_SYNC_ERROR
            ).associateWith { null }
        )
    }

    // Suspend wrappers for repository compatibility
    suspend fun getServerUrl(): String = serverUrl
    suspend fun isServerConfigured(): Boolean = serverConfigured
    suspend fun getAccessToken(): String? = accessToken
    suspend fun getRefreshToken(): String? = refreshToken

    suspend fun setServerUrl(url: String) { serverUrl = url }
    suspend fun setServerConfigured(configured: Boolean) { serverConfigured = configured }

    fun getAccessTokenBlocking(): String? = accessToken
    fun getRefreshTokenBlocking(): String? = refreshToken
    fun getServerUrlBlocking(): String = serverUrl
}
