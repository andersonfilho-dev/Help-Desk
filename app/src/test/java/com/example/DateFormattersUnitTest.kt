package com.example

import com.example.core.format.DateFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class DateFormattersUnitTest {

    @Test
    fun parseIsoDate_handlesUtcAndOffsetFormatsGracefully() {
        assertNotNull(DateFormatters.parseIsoDate("2026-12-30T14:25:10.123Z"))
        assertNotNull(DateFormatters.parseIsoDate("2026-12-30T14:25:10Z"))
        assertNotNull(DateFormatters.parseIsoDate("2026-12-30T11:25:10-03:00"))
        assertNotNull(DateFormatters.parseIsoDate("2026-12-30"))
        assertNull(DateFormatters.parseIsoDate(null))
        assertNull(DateFormatters.parseIsoDate("   "))
    }

    @Test
    fun formatShortDate_returnsBrazilianDayMonthYear() {
        val prevTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            assertEquals("30/12/2026", DateFormatters.formatShortDate("2026-12-30T14:25:10Z"))
            assertEquals("—", DateFormatters.formatShortDate(""))
        } finally {
            TimeZone.setDefault(prevTz)
        }
    }

    @Test
    fun formatRelative_formatsRecentMinutesAndTodayCorrectly() {
        val base = DateFormatters.parseIsoDate("2026-12-30T15:00:00Z")!!.time
        assertEquals("Agora", DateFormatters.formatRelative("2026-12-30T14:59:35Z", nowMillis = base))
        assertEquals("Há 12min", DateFormatters.formatRelative("2026-12-30T14:48:00Z", nowMillis = base))
        val todayStr = DateFormatters.formatRelative("2026-12-30T10:00:00Z", nowMillis = base)
        assertTrue(todayStr.startsWith("Hoje, ") || todayStr.contains("/"))
    }
}
