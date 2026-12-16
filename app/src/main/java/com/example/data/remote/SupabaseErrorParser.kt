package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

/**
 * Extrai e traduz mensagens reais de erro do Supabase Auth (GoTrue), PostgREST e Edge Functions
 * para diagnósticos claros em português sem expor segredos ou tokens.
 */
object SupabaseErrorParser {

    private val mapAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    fun parse(code: Int, rawBody: String?, endpoint: String? = null): String {
        val detail = extractServerMessage(rawBody)
        val lower = (detail.ifBlank { rawBody.orEmpty() }).lowercase()
        if (code >= 400) {
            runCatching {
                android.util.Log.w(
                    "SupabaseErrorParser",
                    "HTTP $code endpoint=${endpoint ?: "rest"} detail=${detail.take(240)}"
                )
            }
        }

        return when {
            lower.contains("database error saving new user") ->
                "Erro no banco do Supabase ao salvar o novo perfil (HTTP $code). Execute as migrations 001 e 002 atualizadas no SQL Editor do Supabase."

            lower.contains("error sending confirmation email") ||
                lower.contains("error sending confirmation") ||
                lower.contains("smtp") ->
                "Erro ao enviar e-mail de confirmação no Supabase (HTTP $code). Verifique o SMTP ou desative 'Confirm email' em Authentication → Providers → Email."

            lower.contains("invalid login credentials") ->
                "E-mail ou senha incorretos."

            lower.contains("user already registered") || lower.contains("already been registered") ->
                "Este e-mail já está cadastrado. Tente entrar ou recuperar sua senha."

            lower.contains("email not confirmed") ->
                "E-mail ainda não confirmado. Verifique sua caixa de entrada ou desative 'Confirm email' no Supabase Auth."

            lower.contains("signups not allowed") ->
                "Novos cadastros estão desativados nas configurações do Supabase Auth."

            lower.contains("weak_password") || lower.contains("password should be at least") ->
                "A senha não atende aos requisitos mínimos de segurança do Supabase."

            lower.contains("same_password") || lower.contains("different from the old password") ->
                "A nova senha precisa ser diferente da senha atual."

            lower.contains("rate limit") || code == 429 ->
                "Muitas tentativas em sequência (HTTP 429). Aguarde alguns instantes e tente novamente."

            lower.contains("pgrst205") ||
                lower.contains("could not find the table") ||
                (lower.contains("relation") && lower.contains("does not exist")) ->
                "Tabela ainda não encontrada no Supabase (${detail.ifBlank { endpoint ?: "schema public" }}). Execute 001_initial_schema.sql e 002_rls_policies.sql no SQL Editor."

            lower.contains("permission denied for sequence") ->
                "Sem permissão na sequência de protocolos no banco. Reaplique a migration 001 atualizada."

            lower.contains("violates not-null constraint") || lower.contains("null value in column") ->
                formatNotNullConstraintError(lower)

            lower.contains("violates check constraint") ->
                "Um dos valores informados não está em um formato aceito. Revise os campos e tente novamente."

            lower.contains("violates foreign key constraint") ->
                "Um item vinculado (setor ou equipamento) não foi encontrado no servidor. Atualize os dados e tente novamente."

            lower.contains("duplicate key value violates unique constraint") || code == 409 ->
                "Registro duplicado (este dado ou protocolo já está cadastrado)."

            lower.contains("invalid input syntax") ->
                "Formato de dado inválido enviado ao servidor. Revise as informações preenchidas."

            lower.contains("row-level security") || code == 403 ->
                if (detail.isNotBlank()) "Acesso negado pelas políticas de segurança (RLS): $detail"
                else "Acesso negado pelas políticas de segurança do servidor (RLS)."

            code == 401 ->
                "Credenciais inválidas ou sessão expirada."

            code == 404 -> format404(detail, endpoint)

            detail.isNotBlank() ->
                "Erro do servidor (HTTP $code): ${detail.take(180)}"

            else ->
                "Falha na comunicação com o servidor (HTTP $code)."
        }
    }

    private fun formatNotNullConstraintError(lower: String): String = when {
        lower.contains("\"location\"") ->
            "Informe a localização do atendimento antes de enviar o chamado."
        lower.contains("\"sector\"") ->
            "Selecione o setor solicitante antes de continuar."
        lower.contains("\"title\"") ->
            "Informe um título objetivo para o chamado."
        lower.contains("\"description\"") ->
            "Informe a descrição detalhada do problema."
        lower.contains("\"protocol\"") ->
            "Não foi possível gerar o protocolo do chamado. Tente novamente."
        else ->
            "Faltam informações obrigatórias para concluir a solicitação. Revise os campos e tente novamente."
    }

    private fun format404(detail: String, endpoint: String?): String = when {
        detail.isNotBlank() && endpoint == "functions/admin-manage-user" ->
            "Edge Function 'admin-manage-user' não encontrada (HTTP 404): ${detail.take(160)}"
        endpoint == "functions/admin-manage-user" ->
            "Edge Function 'admin-manage-user' não publicada no Supabase (HTTP 404)."
        endpoint == "rest/profiles" ->
            if (detail.isNotBlank()) {
                "Tabela 'profiles' não encontrada no Supabase (HTTP 404): ${detail.take(160)}. Execute 001_initial_schema.sql no SQL Editor."
            } else {
                "Tabela 'profiles' não encontrada no Supabase (HTTP 404). Execute 001_initial_schema.sql e 002_rls_policies.sql no SQL Editor."
            }
        endpoint == "auth" ->
            if (detail.isNotBlank()) {
                "Endpoint de autenticação não encontrado (HTTP 404): ${detail.take(160)}. Verifique SUPABASE_URL nos Secrets."
            } else {
                "Endpoint de autenticação não encontrado (HTTP 404). Verifique se SUPABASE_URL está no formato https://<projeto>.supabase.co."
            }
        detail.isNotBlank() ->
            "Recurso não encontrado no Supabase (HTTP 404): ${detail.take(180)}"
        else ->
            "Recurso não encontrado no Supabase (HTTP 404${endpoint?.let { " • $it" }.orEmpty()})."
    }

    internal fun extractServerMessage(rawBody: String?): String {
        val trimmed = rawBody?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val map = mapAdapter.fromJson(trimmed) ?: return ""
            listOf("msg", "error_description", "message", "error", "details", "hint")
                .firstNotNullOfOrNull { key ->
                    val value = (map[key] as? String)?.trim().orEmpty()
                    if (value.isNotBlank() && value != "null") value else null
                }
                .orEmpty()
        }.getOrDefault("")
    }
}
