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
import com.example.core.security.SecureSessionStore
import com.example.core.security.SessionCipher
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        accessToken = "firebase-id-token-initial",
        refreshToken = sampleProfile.id,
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

        assertNotNull(store.readSession())
        assertFalse(store.isRememberUserEnabled())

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

        store.setRememberUser(true)
        SecureSessionStore.clearProcessMemoryCache()
        assertNotNull(store.readSession())
        assertNotNull(store.readCachedProfile())

        store.setRememberUser(false)
        assertNotNull(store.readSession())
        SecureSessionStore.clearProcessMemoryCache()
        assertNull(store.readSession())
    }

    @Test
    fun `login screen renders Google Sign-In and toggles remember user option`() {
        var rememberState by mutableStateOf(true)
        var signInClickedWithRemember: Boolean? = null

        composeRule.setContent {
            HelpDeskTheme(darkTheme = true) {
                LoginScreen(
                    isLoading = false,
                    isOnline = true,
                    rememberUser = rememberState,
                    errorMessage = null,
                    infoMessage = null,
                    onRememberUserChange = { rememberState = it },
                    onGoogleSignIn = { signInClickedWithRemember = it },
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

        composeRule.onNodeWithTag("google_sign_in_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(false, signInClickedWithRemember)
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
