package com.example

import com.example.core.network.SupabaseConfig
import com.example.data.remote.SupabaseErrorParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseErrorParserUnitTest {

    @Test
    fun parseDatabaseTriggerErrorOnSignup() {
        val raw = """{"code":500,"error_code":"unexpected_failure","msg":"Database error saving new user"}"""
        val result = SupabaseErrorParser.parse(500, raw, "auth")
        assertTrue(result.contains("migrations 001 e 002", ignoreCase = true))
        assertTrue(result.contains("HTTP 500"))
    }

    @Test
    fun parseSmtpConfirmationEmailErrorOnSignup() {
        val raw = """{"code":500,"msg":"Error sending confirmation email"}"""
        val result = SupabaseErrorParser.parse(500, raw, "auth")
        assertTrue(result.contains("SMTP", ignoreCase = true))
        assertTrue(result.contains("Confirm email", ignoreCase = true))
    }

    @Test
    fun parsePostgrestMissingTable404() {
        val raw = """{"code":"PGRST205","message":"Could not find the table 'public.profiles' in the schema cache"}"""
        val result = SupabaseErrorParser.parse(404, raw, "rest/profiles")
        assertTrue(result.contains("profiles", ignoreCase = true))
        assertTrue(result.contains("001_initial_schema.sql", ignoreCase = true))
    }

    @Test
    fun parseEndpointAware404Errors() {
        val auth404 = SupabaseErrorParser.parse(404, "", "auth")
        assertTrue(auth404.contains("SUPABASE_URL"))

        val fn404 = SupabaseErrorParser.parse(404, "", "functions/admin-manage-user")
        assertTrue(fn404.contains("admin-manage-user"))
    }

    @Test
    fun parseInvalidCredentialsAndDuplicateEmail() {
        val invalid = SupabaseErrorParser.parse(400, """{"error_description":"Invalid login credentials"}""", "auth")
        assertTrue(invalid.contains("E-mail ou senha incorretos"))

        val duplicate = SupabaseErrorParser.parse(422, """{"msg":"User already registered"}""", "auth")
        assertTrue(duplicate.contains("já está cadastrado"))
    }

    @Test
    fun parseRateLimitAndRlsDenied() {
        val rateLimited = SupabaseErrorParser.parse(429, """{"msg":"Email rate limit exceeded"}""")
        assertTrue(rateLimited.contains("429"))

        val rls = SupabaseErrorParser.parse(403, """{"message":"new row violates row-level security policy for table tickets"}""")
        assertTrue(rls.contains("RLS"))
        assertTrue(rls.contains("tickets"))
    }

    @Test
    fun parseGenericJsonDetailAndMalformedFallback() {
        val generic = SupabaseErrorParser.parse(500, """{"message":"custom backend failure"}""")
        assertTrue(generic.contains("custom backend failure"))
        assertTrue(generic.contains("HTTP 500"))

        val malformed = SupabaseErrorParser.parse(502, "<html>bad gateway</html>")
        assertTrue(malformed.contains("HTTP 502"))
    }

    @Test
    fun normalizeSupabaseBaseUrls() {
        assertEquals(
            "https://abcdefghijkl.supabase.co",
            SupabaseConfig.normalizeBaseUrl("https://supabase.com/dashboard/project/abcdefghijkl")
        )
        assertEquals(
            "https://abcdefghijkl.supabase.co",
            SupabaseConfig.normalizeBaseUrl("https://supabase.com/dashboard/project/abcdefghijkl/editor/123")
        )
        assertEquals(
            "https://abcdefghijkl.supabase.co",
            SupabaseConfig.normalizeBaseUrl("  \"https://abcdefghijkl.supabase.co/rest/v1/\"  ")
        )
        assertEquals(
            "https://abcdefghijkl.supabase.co",
            SupabaseConfig.normalizeBaseUrl("abcdefghijkl.supabase.co")
        )
        assertEquals(
            "https://abcdefghijkl.supabase.co",
            SupabaseConfig.normalizeBaseUrl("https://abcdefghijkl.supabase.co/")
        )
    }

    @Test
    fun deserializeLegacyIntegerIdsAndJsonbDetails() {
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()

        val ticketJson = """{"id":42,"requester_id":7,"requester_auth_id":"11111111-1111-1111-1111-111111111111","title":"Impressora parada","status":"Aberto"}"""
        val ticket = moshi.adapter(com.example.data.remote.TicketDto::class.java).fromJson(ticketJson)!!.toDomain()
        assertEquals("42", ticket.id)
        assertEquals("11111111-1111-1111-1111-111111111111", ticket.requesterId)

        val auditJson = """{"id":9,"actor_id":1,"action":"LOGIN","details":{"ip":"10.0.0.1"}}"""
        val audit = moshi.adapter(com.example.data.remote.AuditLogDto::class.java).fromJson(auditJson)!!.toDomain()
        assertEquals("9", audit.id)
        assertEquals("1", audit.actorId)
        assertTrue(audit.details.contains("10.0.0.1"))
    }
}
