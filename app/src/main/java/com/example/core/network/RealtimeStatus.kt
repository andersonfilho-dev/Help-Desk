package com.example.core.network

enum class RealtimeStatus(val label: String) {
    DISCONNECTED("Desconectado"),
    CONNECTING("Conectando..."),
    CONNECTED("Tempo real ativo"),
    ERROR("Instável")
}
