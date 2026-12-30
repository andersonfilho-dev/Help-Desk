package com.example.core.format

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Utilitário seguro para API 24+ para formatação de timestamps ISO-8601 em padrão brasileiro (pt-BR).
 */
object DateFormatters {
    private val ptBrLocale = Locale.forLanguageTag("pt-BR")
    private val utcTz = TimeZone.getTimeZone("UTC")

    private val isoPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun parseIsoDate(raw: String?): Date? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null

        val normalized = clean.replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        for (pattern in isoPatterns) {
            val candidate = if (pattern.contains("XXX")) clean else normalized
            try {
                val parser = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'") || pattern.endsWith("HH:mm:ss")) {
                    parser.timeZone = utcTz
                }
                parser.isLenient = true
                val parsed = parser.parse(candidate)
                if (parsed != null) return parsed
            } catch (_: Exception) {
                // Tenta próximo formato
            }
        }
        return null
    }

    fun formatShortDate(raw: String?, fallback: String = "—"): String {
        val date = parseIsoDate(raw) ?: return raw?.takeIf { it.isNotBlank() }?.take(10) ?: fallback
        return SimpleDateFormat("dd/MM/yyyy", ptBrLocale).format(date)
    }

    fun formatDateTime(raw: String?, fallback: String = "—"): String {
        val date = parseIsoDate(raw) ?: return raw?.takeIf { it.isNotBlank() }?.take(16) ?: fallback
        return SimpleDateFormat("dd/MM · HH:mm", ptBrLocale).format(date)
    }

    fun formatRelative(
        raw: String?,
        nowMillis: Long = System.currentTimeMillis(),
        fallback: String = "—"
    ): String {
        val date = parseIsoDate(raw) ?: return raw?.takeIf { it.isNotBlank() }?.take(10) ?: fallback
        val diffMs = nowMillis - date.time
        if (diffMs in 0L until 60_000L) return "Agora"
        if (diffMs in 60_000L until 3_600_000L) {
            val mins = (diffMs / 60_000L).coerceAtLeast(1L)
            return "Há ${mins}min"
        }

        val calTarget = Calendar.getInstance().apply { time = date }
        val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val timeFmt = SimpleDateFormat("HH:mm", ptBrLocale).format(date)

        val sameYear = calTarget.get(Calendar.YEAR) == calNow.get(Calendar.YEAR)
        val sameDay = sameYear && calTarget.get(Calendar.DAY_OF_YEAR) == calNow.get(Calendar.DAY_OF_YEAR)
        if (sameDay) return "Hoje, $timeFmt"

        val calYesterday = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val isYesterday = calTarget.get(Calendar.YEAR) == calYesterday.get(Calendar.YEAR) &&
            calTarget.get(Calendar.DAY_OF_YEAR) == calYesterday.get(Calendar.DAY_OF_YEAR)
        if (isYesterday) return "Ontem, $timeFmt"

        return SimpleDateFormat("dd/MM · HH:mm", ptBrLocale).format(date)
    }
}
