package com.example.core.network

import com.example.BuildConfig

object SupabaseConfig {

    private val dashboardUrlRegex = Regex(
        """^(?:https?://)?(?:app\.)?supabase\.com/(?:dashboard/)?project/([a-zA-Z0-9_-]+)(?:/.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val supabaseApiPathRegex = Regex(
        """^(https://[^/]+)(?:/(?:rest|auth|functions|storage|realtime)/v1(?:/.*)?)$""",
        RegexOption.IGNORE_CASE
    )
    private val bareSupabaseHostRegex = Regex(
        """^[a-zA-Z0-9_-]+\.supabase\.co(?:/.*)?$""",
        RegexOption.IGNORE_CASE
    )

    val baseUrl: String
        get() = normalizeBaseUrl(BuildConfig.SUPABASE_URL)

    val anonKey: String
        get() = normalizeSecret(BuildConfig.SUPABASE_ANON_KEY)

    val isConfigured: Boolean
        get() {
            val url = baseUrl
            val key = anonKey
            if (url.isBlank() || key.isBlank()) return false
            if (!url.startsWith("https://")) return false
            if (url.contains("placeholder.supabase.co", ignoreCase = true)) return false
            if (key.equals("MY_SUPABASE_ANON_KEY", ignoreCase = true)) return false
            return true
        }

    fun realtimeWebsocketUrl(): String {
        val host = baseUrl.removePrefix("https://").removePrefix("http://")
        return "wss://$host/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
    }

    internal fun normalizeSecret(raw: String): String =
        raw.trim().trim('"', '\'').trim()

    internal fun normalizeBaseUrl(raw: String): String {
        val cleaned = normalizeSecret(raw).trimEnd('/')
        if (cleaned.isBlank()) return ""

        // Converte automaticamente URL do painel web (supabase.com/dashboard/project/<ref>) para a API URL oficial
        dashboardUrlRegex.matchEntire(cleaned)?.let { match ->
            val ref = match.groupValues[1]
            return "https://$ref.supabase.co"
        }

        val withScheme = if (bareSupabaseHostRegex.matches(cleaned)) {
            "https://$cleaned"
        } else {
            cleaned
        }

        // Remove eventuais sufixos colados por engano (/rest/v1, /auth/v1, /functions/v1, etc.)
        supabaseApiPathRegex.matchEntire(withScheme)?.let { match ->
            return match.groupValues[1].trimEnd('/')
        }

        return withScheme.trimEnd('/')
    }
}
