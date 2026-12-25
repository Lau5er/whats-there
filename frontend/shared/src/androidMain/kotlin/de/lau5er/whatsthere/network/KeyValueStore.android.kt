package de.lau5er.whatsthere.network

import android.util.Log
import java.security.GeneralSecurityException
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import de.lau5er.whatsthere.appContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual fun createKeyValueStore(): KeyValueStore = EncryptedPrefsStore(appContext)

// Values encrypted with an AES key held in Android Keystore.
private class EncryptedPrefsStore(context: Context) : KeyValueStore {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val encryptionKey: SecretKey by lazy(::getOrCreateEncryptionKey)

    override fun get(key: String): String? = prefs.getString(key, null)?.let(::decrypt)

    override fun putAll(values: Map<String, String?>) = prefs.edit {
        values.forEach { (key, value) -> if (value == null) remove(key) else putString(key, encrypt(value)) }
    }

    override val changes: Flow<String> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key != null) trySend(key) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey)
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = ByteBuffer.allocate(cipher.iv.size + encrypted.size).put(cipher.iv).put(encrypted).array()
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String? = try {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        if (payload.size <= GCM_IV_LENGTH) null else {
            val buffer = ByteBuffer.wrap(payload)
            val iv = ByteArray(GCM_IV_LENGTH).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }
    } catch (e: GeneralSecurityException) {
        dropUnreadableSession(e)
    } catch (e: IllegalArgumentException) { // not Base64
        dropUnreadableSession(e)
    }

    // The Keystore key can become invalid (e.g. after a security update): drop the session instead
    // of crashing, so the user lands on the login screen.
    private fun dropUnreadableSession(cause: Exception): String? {
        Log.w("KeyValueStore", "Stored session unreadable, signing out", cause)
        prefs.edit { TOKEN_KEYS.forEach(::remove) }
        return null
    }

    private fun getOrCreateEncryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS_FILE = "whatsthere_session_v2"
        const val KEY_ALIAS = "whatsthere_session_encryption_key"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH_BITS = 128
        val TOKEN_KEYS = listOf("access_token", "refresh_token", "user_id", "username", "is_admin")
    }
}
