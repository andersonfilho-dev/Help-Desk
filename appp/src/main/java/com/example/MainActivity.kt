package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.core.notifications.LocalNotificationManager
import com.example.core.notifications.NotificationClassifier
import com.example.core.notifications.PendingDeepLinkHolder
import com.example.presentation.navigation.HelpDeskApp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LocalNotificationManager(applicationContext).ensureChannels()
        captureNotificationDeepLink(intent)
        setContent {
            HelpDeskApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationDeepLink(intent)
    }

    private fun captureNotificationDeepLink(intent: Intent?) {
        val deepLink = NotificationClassifier.parseDeepLinkFromBundle(intent?.extras) ?: return
        PendingDeepLinkHolder.set(deepLink)
    }
}
