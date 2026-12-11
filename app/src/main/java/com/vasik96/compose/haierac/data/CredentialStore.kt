package com.vasik96.compose.haierac.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hon")

data class Credentials(val email: String, val password: String)

/** What the app needs at launch, read in one go. */
data class SavedLogin(val mobileId: String, val credentials: Credentials?, val session: HonApi.Session?)

/**
 * Stores the hOn credentials. The password is encrypted with an AES-GCM key
 * that lives in the Android Keystore and never leaves it. The hOn tokens only
 * live ~15 minutes, so the password is needed to log in again.
 */
class CredentialStore(private val context: Context) {

    /** Reads the device id, credentials and last hOn session; the Keystore work runs off the main thread. */
    suspend fun startup(): SavedLogin = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        val mobileId = prefs[MOBILE_ID] ?: mobileId()
        val email = prefs[EMAIL]
        val password = prefs[PASSWORD]?.let { runCatching { decrypt(it) }.getOrNull() }
        val credentials = if (email != null && password != null) Credentials(email, password) else null
        val session = if (credentials == null) null else prefs[SESSION]?.let { encoded ->
            runCatching {
                val (cognito, id, created) = decrypt(encoded).split('\n', limit = 3)
                HonApi.Session(cognito, id, created.toLong())
            }.getOrNull()
        }
        SavedLogin(mobileId, credentials, session)
    }

    /** Keeps the current hOn tokens (they live ~10 minutes), or forgets them for null. */
    suspend fun saveSession(session: HonApi.Session?) = withContext(Dispatchers.IO) {
        val encoded = session?.let { encrypt("${it.cognitoToken}\n${it.idToken}\n${it.createdAt}") }
        context.dataStore.edit { if (encoded == null) it.remove(SESSION) else it[SESSION] = encoded }
    }

    suspend fun mobileId(): String {
        val prefs = context.dataStore.data.first()
        prefs[MOBILE_ID]?.let { return it }
        val id = ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        context.dataStore.edit { it[MOBILE_ID] = id }
        return id
    }

    suspend fun load(): Credentials? {
        val prefs = context.dataStore.data.first()
        val email = prefs[EMAIL] ?: return null
        val encrypted = prefs[PASSWORD] ?: return null
        val password = runCatching { decrypt(encrypted) }.getOrNull() ?: return null
        return Credentials(email, password)
    }

    suspend fun save(credentials: Credentials) {
        val encrypted = withContext(Dispatchers.IO) { encrypt(credentials.password) }
        context.dataStore.edit {
            it[EMAIL] = credentials.email
            it[PASSWORD] = encrypted
        }
    }

    suspend fun clear() {
        context.dataStore.edit {
            it.remove(EMAIL)
            it.remove(PASSWORD)
            it.remove(SESSION)
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return b64.encodeToString(iv) + ":" + b64.encodeToString(data)
    }

    private fun decrypt(encoded: String): String {
        val (ivPart, dataPart) = encoded.split(':', limit = 2).takeIf { it.size == 2 } ?: error("Malformed")
        val b64 = Base64.getDecoder()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b64.decode(ivPart)))
        return String(cipher.doFinal(b64.decode(dataPart)), Charsets.UTF_8)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "hon_credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val EMAIL = stringPreferencesKey("email")
        val PASSWORD = stringPreferencesKey("password")
        val MOBILE_ID = stringPreferencesKey("mobile_id")
        val SESSION = stringPreferencesKey("session")
    }
}
