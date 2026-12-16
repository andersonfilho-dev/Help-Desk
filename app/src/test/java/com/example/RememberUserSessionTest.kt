package com.example

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.core.security.SessionCipher
import com.example.data.remote.AuthResponseDto
import com.example.data.remote.AuthUserDto
import com.example.data.remote.ProfileDto
import com.example.data.remote.RefreshTokenRequest
import com.example.data.remote.SupabaseApiService
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.example.domain.model.AccountStatus
import com.example.domain.model.AuthSession
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MilitaryRank
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.presentation.AuthGateState
import com.example.presentation.HelpDeskUiState
import com.example.presentation.auth.LoginScreen
import com.example.presentation.profile.ProfileScreen
import com.example.ui.theme.HelpDeskTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RememberUserSessionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testCipher: SessionCipher

    private val sampleProfile = UserProfile(
        id = "user-remember-1",
        fullName = "Pedro Azevedo",
        warName = "Azevedo",
        bond = EmploymentBond.MILITAR,
        email = "azevedo@4dsup.eb.mil.br",
        sector = "STI",
        rank = MilitaryRank.SGT_3,
        role = UserRole.USUARIO,
        status = AccountStatus.APROVADO,
        createdAt = "2026-01-10T12:00:00Z"
    )

    private val sampleSession = AuthSession(
        accessToken = "jwt-access-initial",
        refreshToken = "refresh-token-initial",
        userId = sampleProfile.id,
        email = sampleProfile.email,
        expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testCipher = InMemoryAesGcmCipher()
        SecureSessionStore.clearProcessMemoryCache()
        runBlocking {
            val store = SecureSessionStore(context, testCipher)
            store.clearSession(clearRememberedEmail = true)
            store.setRememberUser(true)
        }
    }

    @Test
    fun `remember user enabled persists encrypted session and profile across process restart`() = runBlocking {
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(sampleSession, rememberUserOverride = true)
        store.saveCachedProfile(sampleProfile, rememberUserOverride = true)

        // Simula o fechamento completo do app (limpa apenas memória)
        SecureSessionStore.clearProcessMemoryCache()

        val restoredSession = store.readSession()
        val restoredProfile = store.readCachedProfile()
        assertNotNull(restoredSession)
        assertEquals(sampleSession.accessToken, restoredSession?.accessToken)
        assertEquals(sampleSession.refreshToken, restoredSession?.refreshToken)
        assertEquals(sampleProfile.email, store.getRememberedEmail())
        assertEquals(sampleProfile.id, restoredProfile?.id)
        assertEquals(sampleProfile.warName, restoredProfile?.warName)
    }

    @Test
    fun `remember user disabled keeps session only in memory and requires login after restart`() = runBlocking {
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(sampleSession, rememberUserOverride = false)
        store.saveCachedProfile(sampleProfile, rememberUserOverride = false)

        // Durante o uso atual do app, a sessão em memória continua válida
        assertNotNull(store.readSession())
        assertFalse(store.isRememberUserEnabled())

        // Simula fechamento do app
        SecureSessionStore.clearProcessMemoryCache()

        assertNull(store.readSession())
        assertNull(store.readCachedProfile())
        assertEquals("", store.getRememberedEmail())
    }

    @Test
    fun `toggling remember user in profile immediately updates disk persistence`() = runBlocking {
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(sampleSession, rememberUserOverride = false)
        store.saveCachedProfile(sampleProfile, rememberUserOverride = false)

        // Ativar "Lembrar usuário" no perfil deve gravar imediatamente a sessão atual em disco
        store.setRememberUser(true)
        SecureSessionStore.clearProcessMemoryCache()
        assertNotNull(store.readSession())
        assertNotNull(store.readCachedProfile())

        // Desativar "Lembrar usuário" no perfil deve apagar os tokens do disco sem derrubar a sessão atual em memória
        store.setRememberUser(false)
        assertNotNull(store.readSession()) // ainda logado nesta execução
        SecureSessionStore.clearProcessMemoryCache()
        assertNull(store.readSession()) // após fechar o app, pede login
    }

    @Test
    fun `concurrent token refresh is serialized by mutex and avoids double spend logout`() = runBlocking {
        val refreshCalls = AtomicInteger(0)
        val expiredSession = sampleSession.copy(
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) - 60L
        )
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(expiredSession, rememberUserOverride = true)

        val fakeApi = createFakeSupabaseApi(
            onRefreshToken = { req ->
                val count = refreshCalls.incrementAndGet()
                delay(40)
                if (count == 1 && req.refreshToken == expiredSession.refreshToken) {
                    Response.success(
                        AuthResponseDto(
                            accessToken = "jwt-access-rotated",
                            refreshToken = "refresh-token-rotated",
                            expiresIn = 3600L,
                            expiresAt = (System.currentTimeMillis() / 1000L) + 3600L,
                            user = AuthUserDto(id = sampleProfile.id, email = sampleProfile.email)
                        )
                    )
                } else {
                    Response.error(400, """{"error":"invalid_grant"}""".toResponseBody("application/json".toMediaType()))
                }
            }
        )

        val repo = HelpDeskRepository(fakeApi, store, DeviceIdentifierProvider(store), isBackendConfigured = { true })
        val results = listOf(
            async { repo.keepSessionAlive() },
            async { repo.keepSessionAlive() },
            async { repo.keepSessionAlive() }
        ).awaitAll()

        assertEquals(1, refreshCalls.get())
        results.forEach { res ->
            assertTrue("Expected success on concurrent refresh, got $res", res is AppResult.Success)
            assertEquals("jwt-access-rotated", (res as AppResult.Success).data?.accessToken)
        }
    }

    @Test
    fun `transient network failure during refresh preserves session and restores cached profile offline`() = runBlocking {
        val expiredSession = sampleSession.copy(
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) - 120L
        )
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(expiredSession, rememberUserOverride = true)
        store.saveCachedProfile(sampleProfile, rememberUserOverride = true)

        val fakeApi = createFakeSupabaseApi(
            onRefreshToken = { throw IOException("Sem sinal temporário") }
        )

        val repo = HelpDeskRepository(fakeApi, store, DeviceIdentifierProvider(store), isBackendConfigured = { true })
        val restored = repo.restoreSessionAndProfile()

        assertTrue("Expected offline cached restoration, got $restored", restored is AppResult.Success)
        val pair = (restored as AppResult.Success).data
        assertNotNull(pair)
        assertEquals(sampleProfile.id, pair?.second?.id)
        // A sessão persistida NÃO deve ter sido apagada por falha momentânea de rede
        assertNotNull(store.readSession())
    }

    @Test
    fun `server invalid_grant revokes session cleanly`() = runBlocking {
        val expiredSession = sampleSession.copy(
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) - 120L
        )
        val store = SecureSessionStore(context, testCipher)
        store.saveSession(expiredSession, rememberUserOverride = true)
        store.saveCachedProfile(sampleProfile, rememberUserOverride = true)

        val fakeApi = createFakeSupabaseApi(
            onRefreshToken = {
                Response.error(400, """{"error":"invalid_grant"}""".toResponseBody("application/json".toMediaType()))
            }
        )

        val repo = HelpDeskRepository(fakeApi, store, DeviceIdentifierProvider(store), isBackendConfigured = { true })
        val result = repo.restoreSessionAndProfile()

        assertTrue(result is AppResult.Error && result.isSessionExpired)
        assertNull(store.readSession())
    }

    @Test
    fun `login screen renders and toggles remember user option`() {
        var rememberState by mutableStateOf(true)

        composeRule.setContent {
            HelpDeskTheme(darkTheme = true) {
                LoginScreen(
                    isLoading = false,
                    isOnline = true,
                    rememberUser = rememberState,
                    rememberedEmail = sampleProfile.email,
                    errorMessage = null,
                    infoMessage = null,
                    onRememberUserChange = { rememberState = it },
                    onSignIn = { _, _, _ -> },
                    onRecoverPassword = {},
                    onNavigateToRegister = {},
                    onClearMessages = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("login_remember_user_checkbox")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOn()
            .performClick()

        composeRule.waitForIdle()
        assertFalse(rememberState)
        composeRule.onNodeWithTag("login_remember_user_checkbox").assertIsOff()
    }

    @Test
    fun `profile screen renders and toggles remember user switch`() {
        var rememberState by mutableStateOf(true)

        composeRule.setContent {
            HelpDeskTheme(darkTheme = true) {
                ProfileScreen(
                    uiState = HelpDeskUiState(
                        authState = AuthGateState.Authenticated(sampleProfile),
                        rememberUser = rememberState
                    ),
                    onToggleDarkTheme = {},
                    onToggleRememberUser = { rememberState = it },
                    onOpenMyEquipment = {},
                    onOpenAdmin = {},
                    onOpenReports = {},
                    onEnterUpdateMode = {},
                    onCheckAppUpdate = {},
                    onUpdateProfile = { _, _, _, _ -> },
                    onChangePassword = { _, _ -> },
                    onRevokeDevice = {},
                    onLogout = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_list")
            .performScrollToNode(hasTestTag("profile_remember_user_switch"))
        composeRule.onNodeWithTag("profile_remember_user_switch")
            .assertIsDisplayed()
            .assertIsOn()
            .performClick()

        composeRule.waitForIdle()
        assertFalse(rememberState)
        composeRule.onNodeWithTag("profile_remember_user_switch").assertIsOff()
    }

    private fun createFakeSupabaseApi(
        onRefreshToken: suspend (RefreshTokenRequest) -> Response<AuthResponseDto>,
        onGetProfiles: suspend () -> Response<List<ProfileDto>> = { Response.success(emptyList()) }
    ): SupabaseApiService {
        return Proxy.newProxyInstance(
            SupabaseApiService::class.java.classLoader,
            arrayOf(SupabaseApiService::class.java)
        ) { _, method, args ->
            when (method.name) {
                "refreshToken" -> {
                    val req = args[0] as RefreshTokenRequest
                    runBlocking { onRefreshToken(req) }
                }
                "getProfiles" -> runBlocking { onGetProfiles() }
                else -> Response.success(Unit)
            }
        } as SupabaseApiService
    }

    private class InMemoryAesGcmCipher : SessionCipher {
        private val secretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

        override fun encrypt(plainText: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val bytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + bytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(bytes, 0, combined, iv.size, bytes.size)
            return Base64.encodeToString(combined, Base64.NO_WRAP)
        }

        override fun decrypt(encoded: String): String? {
            if (encoded.isBlank()) return null
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = combined.copyOfRange(0, 12)
            val bytes = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            return String(cipher.doFinal(bytes), Charsets.UTF_8)
        }
    }
}
