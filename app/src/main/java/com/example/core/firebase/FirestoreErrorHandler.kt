package com.example.core.firebase

import android.util.Log
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

object FirestoreErrorHandler {
    private const val TAG = "FirestoreAuthError"

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        auth: FirebaseAuth? = null
    ) {
        val currentUser = runCatching { auth?.currentUser }.getOrNull()
        val providerInfo = JSONArray().apply {
            currentUser?.providerData?.forEach { profile ->
                put(
                    JSONObject().apply {
                        put("providerId", profile.providerId)
                        put("displayName", profile.displayName)
                        put("email", profile.email)
                        put("photoUrl", profile.photoUrl?.toString())
                    }
                )
            }
        }
        val errPayload = JSONObject().apply {
            put("error", error.message ?: error.toString())
            put("operationType", operationType.name.lowercase())
            put("path", path)
            put(
                "authInfo",
                JSONObject().apply {
                    put("userId", currentUser?.uid)
                    put("email", currentUser?.email)
                    put("emailVerified", currentUser?.isEmailVerified)
                    put("isAnonymous", currentUser?.isAnonymous)
                    put("providerInfo", providerInfo)
                }
            )
        }
        Log.e(TAG, "Firestore Error [$operationType on $path]: $errPayload", error)
    }

    fun toUserMessage(error: Throwable, operationType: OperationType? = null): String {
        val raw = error.message.orEmpty()
        return when (error) {
            is FirebaseFirestoreException -> when (error.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Sem permissão para esta operação. Verifique seu perfil, status de aprovação ou autenticação Google."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Sessão expirada ou não autenticada. Faça login novamente com sua conta Google."
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Servidor Firebase temporariamente indisponível. Verifique sua conexão e tente novamente."
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "Registro não encontrado no servidor."
                FirebaseFirestoreException.Code.ALREADY_EXISTS ->
                    "Registro já existente no sistema."
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    "Limite de leitura ou tamanho excedido. Reduza o tamanho do conteúdo ou tente em instantes."
                FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                    if (raw.isNotBlank()) "Dados inválidos ou pré-condição não atendida: $raw"
                    else "Dados inválidos para esta operação."
                else -> raw.ifBlank { "Erro ao acessar o banco de dados Firestore (${error.code})." }
            }
            is FirebaseAuthException ->
                "Falha na autenticação Firebase (${error.errorCode}): ${raw.ifBlank { "tente novamente." }}"
            is FirebaseNetworkException ->
                "Sem conexão com a internet para acessar o Firebase."
            is FirebaseException ->
                raw.ifBlank { "Falha de comunicação com o Firebase." }
            is IllegalArgumentException ->
                raw.ifBlank { "Dados inválidos fornecidos para a operação." }
            else -> when {
                raw.contains("PERMISSION_DENIED", ignoreCase = true) ->
                    "Sem permissão para realizar esta operação no Firestore."
                raw.contains("UNAVAILABLE", ignoreCase = true) || raw.contains("network", ignoreCase = true) ->
                    "Falha de rede ao comunicar com o Firebase. Verifique sua conexão."
                raw.isNotBlank() -> raw
                else -> "Erro inesperado ao executar ${operationType?.name?.lowercase() ?: "operação"}."
            }
        }
    }
}
