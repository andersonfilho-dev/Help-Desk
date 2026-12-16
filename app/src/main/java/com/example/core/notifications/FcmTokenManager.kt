package com.example.core.notifications

import android.content.Context
import android.util.Log
import com.example.core.security.SecureSessionStore
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Obtém e renova com segurança o token de registro do Firebase Cloud Messaging (FCM).
 * Nunca utiliza o token FCM como credencial de autenticação e degrada com segurança
 * caso o Google Play Services não esteja disponível (ex.: testes JVM/Robolectric).
 */
class FcmTokenManager(
    private val context: Context,
    private val sessionStore: SecureSessionStore
) {
    suspend fun fetchCurrentToken(): String? {
        val liveToken = withTimeoutOrNull(8_000L) {
            runCatching {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                awaitFcmToken()
            }.onFailure { err ->
                Log.w(TAG, "FCM token indisponível no ambiente atual: ${err.message}")
            }.getOrNull()
        }?.trim()?.takeIf { it.isNotBlank() }

        if (liveToken != null) {
            sessionStore.saveFcmToken(liveToken)
            return liveToken
        }

        return sessionStore.readFcmToken()
    }

    private suspend fun awaitFcmToken(): String? = suspendCancellableCoroutine { cont ->
        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (!cont.isActive) return@addOnCompleteListener
                if (task.isSuccessful) {
                    cont.resume(task.result)
                } else {
                    cont.resume(null)
                }
            }
    }

    companion object {
        private const val TAG = "FcmTokenManager"
    }
}
