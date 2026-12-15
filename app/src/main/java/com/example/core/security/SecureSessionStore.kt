package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AuthSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.helpDeskDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "helpdesk_dsup_secure_prefs"
)

/**
 * Armazena tokens de sessão criptografados via Android Keystore (AES-256-GCM)
 * e persiste o UUID único de instalação e preferências de interface em DataStore.
 */
class SecureSessionStore(private val context: Context) {

    private object Keys {
        val ACCESS_TOKEN_ENC = stringPreferencesKey("access_token_enc")
        val REFRESH_TOKEN_ENC = stringPreferencesKey("refresh_token_enc")
        val USER_ID = stringPreferencesKey("user_id")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val EXPIRES_AT = longPreferencesKey("expires_at_epoch")
        val INSTALLATION_UUID = stringPreferencesKey("installation_uuid")
        val DARK_MODE_OVERRIDE = booleanPreferencesKey("dark_mode_override")
    }

    val darkThemeFlow: Flow<Boolean> = context.helpDeskDataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE_OVERRIDE] ?: true
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.helpDeskDataStore.edit { it[Keys.DARK_MODE_OVERRIDE] = enabled }
    }

    suspend fun getOrCreateInstallationUuid(): String {
        val current = context.helpDeskDataStore.data.first()[Keys.INSTALLATION_UUID]
        if (!current.isNullOrBlank()) return current
        val generated = UUID.randomUUID().toString()
        context.helpDeskDataStore.edit { it[Keys.INSTALLATION_UUID] = generated }
        return generated
    }

    suspend fun saveSession(session: AuthSession) {
        val encAccess = encrypt(session.accessToken)
        val encRefresh = encrypt(session.refreshToken)
        context.helpDeskDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN_ENC] = encAccess
            prefs[Keys.REFRESH_TOKEN_ENC] = encRefresh
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.USER_EMAIL] = session.email
            prefs[Keys.EXPIRES_AT] = session.expiresAtEpochSec
        }
    }

    suspend fun readSession(): AuthSession? {
        val prefs = context.helpDeskDataStore.data.first()
        val encAccess = prefs[Keys.ACCESS_TOKEN_ENC] ?: return null
        val encRefresh = prefs[Keys.REFRESH_TOKEN_ENC] ?: return null
        val userId = prefs[Keys.USER_ID] ?: return null
        val email = prefs[Keys.USER_EMAIL] ?: ""
        val expiresAt = prefs[Keys.EXPIRES_AT] ?: 0L
        val access = decrypt(encAccess) ?: return null
        val refresh = decrypt(encRefresh) ?: return null
        return AuthSession(
            accessToken = access,
            refreshToken = refresh,
            userId = userId,
            email = email,
            expiresAtEpochSec = expiresAt
        )
    }

    suspend fun clearSession() {
        context.helpDeskDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN_ENC)
            prefs.remove(Keys.REFRESH_TOKEN_ENC)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USER_EMAIL)
            prefs.remove(Keys.EXPIRES_AT)
        }
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }
    }.getOrNull()

    private fun encrypt(plainText: String): String {
        val key = getOrCreateKey() ?: return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    private fun decrypt(encoded: String): String? {
        if (encoded.isBlank()) return null
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH) return null
            val iv = combined.copyOfRange(0, IV_LENGTH)
            val cipherBytes = combined.copyOfRange(IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "helpdesk_4dsup_session_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
    }
}
