package com.example.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.core.security.SecureSessionStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reagenda automaticamente a sincronização periódica de notificações após
 * reinicialização do aparelho ou atualização do APK.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sessionStore = SecureSessionStore(appContext)
                if (!sessionStore.isRememberUserEnabled()) return@launch

                val hasUser = runCatching { Firebase.auth.currentUser != null }.getOrDefault(false) ||
                    sessionStore.readSession() != null
                if (!hasUser) return@launch

                runCatching {
                    LocalNotificationManager(appContext).ensureChannels()
                    HelpDeskSyncWorker.schedule(appContext)
                    HelpDeskSyncWorker.scheduleImmediateCheck(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
