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
import com.example.domain.model.AccountStatus
import com.example.domain.model.AuthSession
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.helpDeskDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "helpdesk_dsup_secure_prefs"
)

interface SessionCipher {
    fun encrypt(plainText: String): String
    fun decrypt(encoded: String): String?
}

class AndroidKeyStoreSessionCipher : SessionCipher {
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

    override fun encrypt(plainText: String): String {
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

    override fun decrypt(encoded: String): String? {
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

/**
 * Armazena tokens de sessão e snapshot do perfil criptografados via Android Keystore (AES-256-GCM)
 * quando "Lembrar usuário" está ativo, ou mantém a sessão apenas em memória quando desativado.
 * Nunca armazena senhas do usuário.
 */
class SecureSessionStore(
    private val context: Context,
    private val sessionCipher: SessionCipher = AndroidKeyStoreSessionCipher()
) {

    private object Keys {
        val ACCESS_TOKEN_ENC = stringPreferencesKey("access_token_enc")
        val REFRESH_TOKEN_ENC = stringPreferencesKey("refresh_token_enc")
        val USER_ID = stringPreferencesKey("user_id")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val EXPIRES_AT = longPreferencesKey("expires_at_epoch")
        val CACHED_PROFILE_ENC = stringPreferencesKey("cached_profile_enc")
        val INSTALLATION_UUID = stringPreferencesKey("installation_uuid")
        val FCM_TOKEN = stringPreferencesKey("fcm_registration_token")
        val DARK_MODE_OVERRIDE = booleanPreferencesKey("dark_mode_override")
        val REMEMBER_USER = booleanPreferencesKey("remember_user_enabled")
        val REMEMBERED_EMAIL = stringPreferencesKey("remembered_user_email")
    }

    val darkThemeFlow: Flow<Boolean> = context.helpDeskDataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE_OVERRIDE] ?: true
    }

    val rememberUserFlow: Flow<Boolean> = context.helpDeskDataStore.data.map { prefs ->
        prefs[Keys.REMEMBER_USER] ?: true
    }

    val rememberedEmailFlow: Flow<String> = context.helpDeskDataStore.data.map { prefs ->
        prefs[Keys.REMEMBERED_EMAIL].orEmpty()
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.helpDeskDataStore.edit { it[Keys.DARK_MODE_OVERRIDE] = enabled }
    }

    suspend fun isRememberUserEnabled(): Boolean =
        context.helpDeskDataStore.data.first()[Keys.REMEMBER_USER] ?: true

    suspend fun getRememberedEmail(): String =
        context.helpDeskDataStore.data.first()[Keys.REMEMBERED_EMAIL].orEmpty()

    /**
     * Atualiza a preferência "Lembrar usuário".
     * - Quando ativado: criptografa e grava imediatamente a sessão e o perfil ativos em disco.
     * - Quando desativado: remove imediatamente tokens/perfil persistidos do disco, mantendo
     *   apenas a sessão atual em memória até o app ser fechado ou encerrado.
     */
    suspend fun setRememberUser(enabled: Boolean) {
        val activeSession = memorySession
        val activeProfile = memoryProfile
        if (enabled) {
            val encAccess = activeSession?.let { encrypt(it.accessToken) }
            val encRefresh = activeSession?.let { encrypt(it.refreshToken) }
            val encProfile = activeProfile?.let { encrypt(encodeProfile(it)) }
            context.helpDeskDataStore.edit { prefs ->
                prefs[Keys.REMEMBER_USER] = true
                if (activeSession != null && !encAccess.isNullOrBlank() && !encRefresh.isNullOrBlank()) {
                    prefs[Keys.ACCESS_TOKEN_ENC] = encAccess
                    prefs[Keys.REFRESH_TOKEN_ENC] = encRefresh
                    prefs[Keys.USER_ID] = activeSession.userId
                    prefs[Keys.USER_EMAIL] = activeSession.email
                    prefs[Keys.EXPIRES_AT] = activeSession.expiresAtEpochSec
                    if (activeSession.email.isNotBlank()) {
                        prefs[Keys.REMEMBERED_EMAIL] = activeSession.email
                    }
                }
                if (!encProfile.isNullOrBlank()) {
                    prefs[Keys.CACHED_PROFILE_ENC] = encProfile
                }
            }
        } else {
            context.helpDeskDataStore.edit { prefs ->
                prefs[Keys.REMEMBER_USER] = false
                prefs.remove(Keys.ACCESS_TOKEN_ENC)
                prefs.remove(Keys.REFRESH_TOKEN_ENC)
                prefs.remove(Keys.USER_ID)
                prefs.remove(Keys.USER_EMAIL)
                prefs.remove(Keys.EXPIRES_AT)
                prefs.remove(Keys.CACHED_PROFILE_ENC)
                prefs.remove(Keys.REMEMBERED_EMAIL)
            }
        }
    }

    suspend fun saveFcmToken(token: String) {
        val clean = token.trim()
        if (clean.isBlank()) return
        context.helpDeskDataStore.edit { it[Keys.FCM_TOKEN] = clean }
    }

    suspend fun readFcmToken(): String? =
        context.helpDeskDataStore.data.first()[Keys.FCM_TOKEN]?.takeIf { it.isNotBlank() }

    suspend fun getOrCreateInstallationUuid(): String {
        val current = context.helpDeskDataStore.data.first()[Keys.INSTALLATION_UUID]
        if (!current.isNullOrBlank()) return current
        val generated = UUID.randomUUID().toString()
        context.helpDeskDataStore.edit { it[Keys.INSTALLATION_UUID] = generated }
        return generated
    }

    suspend fun saveSession(session: AuthSession, rememberUserOverride: Boolean? = null) {
        memorySession = session
        val shouldPersist = rememberUserOverride ?: isRememberUserEnabled()
        if (!shouldPersist) {
            context.helpDeskDataStore.edit { prefs ->
                if (rememberUserOverride != null) {
                    prefs[Keys.REMEMBER_USER] = false
                }
                prefs.remove(Keys.ACCESS_TOKEN_ENC)
                prefs.remove(Keys.REFRESH_TOKEN_ENC)
                prefs.remove(Keys.USER_ID)
                prefs.remove(Keys.USER_EMAIL)
                prefs.remove(Keys.EXPIRES_AT)
                prefs.remove(Keys.CACHED_PROFILE_ENC)
                prefs.remove(Keys.REMEMBERED_EMAIL)
            }
            return
        }

        val encAccess = encrypt(session.accessToken)
        val encRefresh = encrypt(session.refreshToken)
        context.helpDeskDataStore.edit { prefs ->
            if (rememberUserOverride != null) {
                prefs[Keys.REMEMBER_USER] = true
            }
            if (encAccess.isNotBlank() && encRefresh.isNotBlank()) {
                prefs[Keys.ACCESS_TOKEN_ENC] = encAccess
                prefs[Keys.REFRESH_TOKEN_ENC] = encRefresh
                prefs[Keys.USER_ID] = session.userId
                prefs[Keys.USER_EMAIL] = session.email
                prefs[Keys.EXPIRES_AT] = session.expiresAtEpochSec
            }
            if (session.email.isNotBlank()) {
                prefs[Keys.REMEMBERED_EMAIL] = session.email
            }
        }
    }

    suspend fun readSession(): AuthSession? {
        memorySession?.let { return it }
        val prefs = context.helpDeskDataStore.data.first()
        val rememberEnabled = prefs[Keys.REMEMBER_USER] ?: true
        if (!rememberEnabled) return null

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
        ).also { memorySession = it }
    }

    suspend fun saveCachedProfile(profile: UserProfile, rememberUserOverride: Boolean? = null) {
        memoryProfile = profile
        val shouldPersist = rememberUserOverride ?: isRememberUserEnabled()
        if (!shouldPersist) return
        val encProfile = encrypt(encodeProfile(profile))
        if (encProfile.isBlank()) return
        context.helpDeskDataStore.edit { prefs ->
            prefs[Keys.CACHED_PROFILE_ENC] = encProfile
        }
    }

    suspend fun readCachedProfile(): UserProfile? {
        memoryProfile?.let { return it }
        val prefs = context.helpDeskDataStore.data.first()
        val rememberEnabled = prefs[Keys.REMEMBER_USER] ?: true
        if (!rememberEnabled) return null
        val encProfile = prefs[Keys.CACHED_PROFILE_ENC] ?: return null
        val json = decrypt(encProfile) ?: return null
        return decodeProfile(json)?.also { memoryProfile = it }
    }

    suspend fun clearSession(clearRememberedEmail: Boolean = false) {
        memorySession = null
        memoryProfile = null
        context.helpDeskDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN_ENC)
            prefs.remove(Keys.REFRESH_TOKEN_ENC)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USER_EMAIL)
            prefs.remove(Keys.EXPIRES_AT)
            prefs.remove(Keys.CACHED_PROFILE_ENC)
            if (clearRememberedEmail || (prefs[Keys.REMEMBER_USER] == false)) {
                prefs.remove(Keys.REMEMBERED_EMAIL)
            }
        }
    }

    private fun encodeProfile(profile: UserProfile): String = JSONObject().apply {
        put("id", profile.id)
        put("fullName", profile.fullName)
        put("warName", profile.warName)
        put("bond", profile.bond.apiValue)
        put("email", profile.email)
        put("sector", profile.sector)
        put("rankCode", profile.rank.code)
        put("role", profile.role.apiValue)
        put("status", profile.status.apiValue)
        put("createdAt", profile.createdAt)
    }.toString()

    private fun decodeProfile(raw: String): UserProfile? = runCatching {
        val obj = JSONObject(raw)
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val rank = MilitaryRank.fromApi(obj.optString("rankCode"))
        val bond = EmploymentBond.fromApi(obj.optString("bond"), rank)
        UserProfile(
            id = id,
            fullName = obj.optString("fullName"),
            warName = obj.optString("warName"),
            bond = bond,
            email = obj.optString("email"),
            sector = obj.optString("sector"),
            rank = rank,
            role = UserRole.fromApi(obj.optString("role")),
            status = AccountStatus.fromApi(obj.optString("status")),
            createdAt = obj.optString("createdAt")
        )
    }.getOrNull()

    private fun encrypt(plainText: String): String = sessionCipher.encrypt(plainText)

    private fun decrypt(encoded: String): String? = sessionCipher.decrypt(encoded)

    companion object {
        @Volatile
        private var memorySession: AuthSession? = null

        @Volatile
        private var memoryProfile: UserProfile? = null

        internal fun clearProcessMemoryCache() {
            memorySession = null
            memoryProfile = null
        }
    }
}
