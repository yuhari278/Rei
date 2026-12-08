package app.tunebox.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What a YouTube Music sign-in leaves behind. [cookie] is as good as the account's password. */
@Serializable
data class AuthCredentials(
    /** music.youtube.com's cookies, as a Cookie header value. */
    val cookie: String,
    /** The signed-in session's visitor ID (ytcfg VISITOR_DATA). */
    val visitorData: String? = null,
    /** ytcfg DATASYNC_ID, identifying the account. */
    val dataSyncId: String? = null,
)

/** Shown in Settings; not secret. */
@Serializable
data class AccountInfo(
    val name: String,
    val handle: String? = null,
    val photoUrl: String? = null,
)

data class Account(
    val credentials: AuthCredentials,
    val info: AccountInfo?,
    /** YouTube no longer accepts the session; the user needs to sign in again. */
    val expired: Boolean,
)

private val Context.accountStore: DataStore<Preferences> by preferencesDataStore(name = "account")

/**
 * The signed-in account. Credentials are encrypted with an AES key that lives in the
 * Android Keystore and never leaves it, so a copy of the app's files (a backup, a rooted
 * dump) can't be used to sign in elsewhere. Credentials are never logged.
 */
class AccountStore(context: Context) {
    private val store = context.applicationContext.accountStore
    private val json = Json { ignoreUnknownKeys = true }

    val account: Flow<Account?> = store.data.map { prefs ->
        val sealed = prefs[CREDENTIALS] ?: return@map null
        val credentials = runCatching { json.decodeFromString<AuthCredentials>(decrypt(sealed)) }.getOrNull()
            ?: return@map null // Key gone (app data restored elsewhere): treat as signed out.
        Account(
            credentials = credentials,
            info = prefs[INFO]?.let { runCatching { json.decodeFromString<AccountInfo>(it) }.getOrNull() },
            expired = prefs[EXPIRED] ?: false,
        )
    }

    suspend fun credentials(): AuthCredentials? = account.first()?.credentials

    suspend fun signIn(credentials: AuthCredentials, info: AccountInfo?) {
        val sealed = encrypt(json.encodeToString(AuthCredentials.serializer(), credentials))
        store.edit { prefs ->
            prefs[CREDENTIALS] = sealed
            if (info != null) prefs[INFO] = json.encodeToString(AccountInfo.serializer(), info) else prefs.remove(INFO)
            prefs.remove(EXPIRED)
        }
    }

    suspend fun updateInfo(info: AccountInfo) {
        store.edit { it[INFO] = json.encodeToString(AccountInfo.serializer(), info) }
    }

    suspend fun markExpired() {
        store.edit { if (it.contains(CREDENTIALS)) it[EXPIRED] = true }
    }

    suspend fun signOut() {
        store.edit { it.clear() }
    }

    // ---- Keystore encryption: AES-256-GCM, a fresh IV per write, stored as "iv:ciphertext". ----

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + ":" + b64(sealed)
    }

    private fun decrypt(stored: String): String {
        val (iv, sealed) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
        return String(cipher.doFinal(sealed), Charsets.UTF_8)
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "tunebox_account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val CREDENTIALS = stringPreferencesKey("credentials")
        val INFO = stringPreferencesKey("info")
        val EXPIRED = booleanPreferencesKey("expired")
    }
}
