package com.example.presentation.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

@Composable
fun InstitutionalPolicyDialog(
    title: String,
    content: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Entendi")
            }
        }
    )
}

object InstitutionalLegalTexts {
    val TERMS_OF_USE = """
        HELP DESK — 4º DSup (Seção de Tecnologia da Informação)

        1. Finalidade
        Este aplicativo destina-se exclusivamente à abertura, acompanhamento e gestão de solicitações de suporte técnico institucional no âmbito do 4º Depósito de Suprimento (4º DSup).

        2. Acesso e Responsabilidade
        O acesso é individual, autenticado e sujeito à aprovação administrativa. O usuário compromete-se a zelar pela confidencialidade de suas credenciais e a utilizar o canal apenas para demandas institucionais legítimas.

        3. Registros e Auditoria
        Todas as ações realizadas em chamados, comentários e anexos são registradas com identificação do autor e data/hora para rastreabilidade técnica e controle de qualidade do atendimento.

        4. Anexos
        São permitidos apenas arquivos técnicos relacionados ao atendimento (imagens JPG, PNG e WEBP comprimidas com segurança). É vedado o envio de material sigiloso sem autorização ou conteúdo estranho ao serviço.
    """.trimIndent()

    val PRIVACY_POLICY = """
        Política de Privacidade — HELP DESK — 4º DSup

        1. Dados Coletados
        Para operação do suporte técnico são armazenados: nome completo, nome de guerra, posto/graduação ou vínculo, setor, e-mail autenticado via Google, histórico de chamados e metadados básicos do dispositivo vinculado.

        2. Uso das Informações
        Os dados são utilizados exclusivamente para identificação do solicitante, direcionamento da equipe STI, notificações de acompanhamento e auditoria institucional.

        3. Segurança e Armazenamento
        A sessão do aplicativo utiliza Google Credential Manager e Firebase Auth, com preferências protegidas por criptografia Android Keystore (AES-256-GCM) e controle de acesso rigoroso via Firebase Security Rules no Cloud Firestore.

        4. Controle pelo Usuário
        Você pode atualizar seus dados cadastrais permitidos, revogar dispositivos vinculados e gerenciar permissões de notificação diretamente nas configurações do aplicativo.
    """.trimIndent()
}
