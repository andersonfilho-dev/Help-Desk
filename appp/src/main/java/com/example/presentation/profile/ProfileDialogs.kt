package com.example.presentation.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.PasswordStrength
import com.example.domain.model.RegistrationValidators
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.StatusWaiting
import com.example.ui.theme.TechnicalCyan

object PasswordChangeValidator {
    fun validate(newPassword: String, confirmPassword: String): String? {
        val clean = newPassword.trim()
        return when {
            clean.length < 8 -> "A nova senha deve ter pelo menos 8 caracteres."
            clean != confirmPassword.trim() -> "A confirmação não confere com a nova senha."
            else -> null
        }
    }
}

@Composable
fun ChangePasswordDialog(
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val strength = remember(newPassword) {
        RegistrationValidators.evaluatePasswordStrength(newPassword)
    }
    val strengthColor = when (strength) {
        PasswordStrength.EMPTY, PasswordStrength.WEAK -> StatusCritical
        PasswordStrength.FAIR -> StatusWaiting
        PasswordStrength.GOOD -> TechnicalCyan
        PasswordStrength.STRONG -> StatusResolved
    }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = { Text("Alterar senha", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Escolha uma senha forte com no mínimo 8 caracteres combinando letras e números.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        validationError = null
                    },
                    label = { Text("Nova senha") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Ocultar senha" else "Mostrar senha"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_password_new_input")
                )

                if (newPassword.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { strength.score / 4f },
                        color = strengthColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Força da senha: ${strength.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = strengthColor
                    )
                }

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        validationError = null
                    },
                    label = { Text("Confirmar nova senha") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_password_confirm_input")
                )

                validationError?.let { err ->
                    Text(
                        text = err,
                        color = StatusCritical,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = PasswordChangeValidator.validate(newPassword, confirmPassword)
                    if (err != null) {
                        validationError = err
                    } else {
                        onSubmit(newPassword.trim())
                    }
                },
                enabled = !isLoading,
                modifier = Modifier.testTag("change_password_submit_button")
            ) {
                Text(if (isLoading) "Salvando..." else "Salvar senha")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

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
        São permitidos apenas arquivos técnicos relacionados ao atendimento (imagens JPG, PNG, WEBP e documentos PDF de até 10 MB). É vedado o envio de material sigiloso sem autorização ou conteúdo estranho ao serviço.
    """.trimIndent()

    val PRIVACY_POLICY = """
        Política de Privacidade — HELP DESK — 4º DSup

        1. Dados Coletados
        Para operação do suporte técnico são armazenados: nome completo, nome de guerra, posto/graduação ou vínculo, setor, e-mail institucional, histórico de chamados e metadados básicos do dispositivo vinculado.

        2. Uso das Informações
        Os dados são utilizados exclusivamente para identificação do solicitante, direcionamento da equipe STI, notificações de acompanhamento e auditoria institucional.

        3. Segurança e Armazenamento
        A sessão do aplicativo é armazenada localmente com criptografia Android Keystore (AES-256-GCM) e todas as comunicações utilizam HTTPS com controle de acesso por linha (RLS) no servidor.

        4. Controle pelo Usuário
        Você pode atualizar seus dados cadastrais permitidos, alterar sua senha, revogar dispositivos vinculados e gerenciar permissões de notificação diretamente nas configurações do aplicativo.
    """.trimIndent()
}
