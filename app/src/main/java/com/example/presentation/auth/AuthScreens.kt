package com.example.presentation.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.designsystem.ConnectivityBanner
import com.example.core.designsystem.FirebaseAuthInfoCard
import com.example.core.designsystem.IconBadge
import com.example.core.designsystem.InlineErrorBanner
import com.example.core.designsystem.InlineInfoBanner
import com.example.core.designsystem.StatusPill
import com.example.core.designsystem.accountStatusColor
import com.example.core.firebase.GoogleSignInButton
import com.example.core.network.RealtimeStatus
import com.example.domain.model.AccountStatus
import com.example.domain.model.DeviceMetadata
import com.example.domain.model.UserProfile
import com.example.ui.theme.BrassGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.StatusResolved
import com.example.ui.theme.TechnicalCyan

@Composable
fun LoginScreen(
    isLoading: Boolean,
    isOnline: Boolean,
    rememberUser: Boolean = true,
    errorMessage: String?,
    infoMessage: String?,
    onRememberUserChange: (Boolean) -> Unit = {},
    onGoogleSignIn: (Boolean) -> Unit,
    onClearMessages: () -> Unit
) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Institutional Navy Hero Header with atmospheric glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(262.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_dsup_banner_1797359977098),
                contentDescription = stringResource(R.string.cd_hero_banner),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NavyHeroTop.copy(alpha = 0.62f),
                                NavyDeep.copy(alpha = 0.88f),
                                NavyDeep.copy(alpha = 0.97f)
                            )
                        )
                    )
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(TechnicalCyan.copy(alpha = 0.22f), Color.Transparent),
                                center = Offset(size.width * 0.88f, size.height * 0.22f),
                                radius = size.width * 0.45f
                            ),
                            radius = size.width * 0.45f,
                            center = Offset(size.width * 0.88f, size.height * 0.22f)
                        )
                    }
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 38.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = BrassGold.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.48f))
                ) {
                    Text(
                        text = "4º DEPÓSITO DE SUPRIMENTO • STI",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrassGold,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = NavyHeroTop,
                        border = BorderStroke(1.5.dp, BrassGold.copy(alpha = 0.72f)),
                        shadowElevation = 6.dp
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_launcher_emblem_1797359976982),
                            contentDescription = stringResource(R.string.cd_app_logo),
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "HELP DESK — 4º DSup",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TechnicalCyan
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .offset(y = (-24).dp)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Entrar no sistema",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Acesso com conta Google • Firebase Security Rules",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FirebaseAuthInfoCard()

                    if (!errorMessage.isNullOrBlank()) {
                        InlineErrorBanner(message = errorMessage)
                    }

                    if (!infoMessage.isNullOrBlank()) {
                        InlineInfoBanner(message = infoMessage)
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (rememberUser) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (rememberUser) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onRememberUserChange(!rememberUser) }
                            .testTag("login_remember_user_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = rememberUser,
                                onCheckedChange = onRememberUserChange,
                                modifier = Modifier.testTag("login_remember_user_checkbox")
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "Lembrar usuário",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (rememberUser) {
                                        "Manter minha conta Google conectada neste aparelho"
                                    } else {
                                        "Pedir login novamente ao fechar o aplicativo"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    GoogleSignInButton(
                        isLoading = isLoading,
                        enabled = isOnline,
                        onClick = {
                            onClearMessages()
                            onGoogleSignIn(rememberUser)
                        }
                    )

                    Text(
                        text = "Primeiro acesso? Ao entrar com sua conta Google, preencha sua identificação funcional para aprovação da STI. Contas migradas são vinculadas automaticamente pelo mesmo e-mail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            ConnectivityBanner(
                isOnline = isOnline,
                realtimeStatus = RealtimeStatus.DISCONNECTED,
                showRealtime = false
            )

            Text(
                text = "HELP DESK — 4º DSup · Versão ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            )
        }
    }
}

@Composable
fun DeviceTransparencyCard(deviceMetadata: DeviceMetadata?) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Identificação Técnica do Aparelho",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (deviceMetadata != null) {
                Text(
                    text = "${deviceMetadata.manufacturer} ${deviceMetadata.model} • Android ${deviceMetadata.androidVersion} (API ${deviceMetadata.apiLevel}) • App v${deviceMetadata.appVersion}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "UUID Instalação: ${deviceMetadata.installationUuid}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = StatusResolved
                )
                Text(
                    text = "Privacidade garantida: NÃO coletamos IMEI, IMSI, MAC, contatos ou arquivos pessoais.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusResolved
                )
            }
        }
    }
}

@Composable
fun AccountStatusGateScreen(
    profile: UserProfile,
    isLoading: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onRefreshStatus: () -> Unit,
    onLogout: () -> Unit
) {
    val icon = when (profile.status) {
        AccountStatus.PENDENTE -> Icons.Filled.CheckCircle
        AccountStatus.REJEITADO, AccountStatus.SUSPENSO -> Icons.Filled.WarningAmber
        AccountStatus.APROVADO -> Icons.Filled.CheckCircle
    }
    val headline = when (profile.status) {
        AccountStatus.PENDENTE -> "Cadastro enviado com sucesso!"
        AccountStatus.REJEITADO -> "Solicitação de Cadastro Rejeitada"
        AccountStatus.SUSPENSO -> "Conta Temporariamente Suspensa"
        AccountStatus.APROVADO -> "Conta Aprovada"
    }
    val description = when (profile.status) {
        AccountStatus.PENDENTE -> "Sua solicitação está aguardando aprovação da administração do HELP DESK — 4º DSup."
        AccountStatus.REJEITADO -> "Sua solicitação não foi aprovada pela equipe STI. Entre em contato com a seção de tecnologia da informação do 4º DSup."
        AccountStatus.SUSPENSO -> "Seu acesso ao HELP DESK — 4º DSup está suspenso. Procure um administrador STI para reativação."
        AccountStatus.APROVADO -> "Seu acesso já está liberado."
    }
    val statusBadgeText = if (profile.status == AccountStatus.PENDENTE) {
        "Aguardando aprovação"
    } else {
        profile.status.label
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, accountStatusColor(profile.status).copy(alpha = 0.45f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IconBadge(
                    icon = icon,
                    tint = if (profile.status == AccountStatus.PENDENTE) StatusResolved else accountStatusColor(profile.status),
                    containerSize = 72.dp,
                    iconSize = 36.dp,
                    shape = RoundedCornerShape(22.dp),
                    contentDescription = headline
                )
                StatusPill(
                    text = statusBadgeText,
                    color = accountStatusColor(profile.status)
                )
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!errorMessage.isNullOrBlank()) {
                    InlineErrorBanner(message = errorMessage)
                }
                if (!infoMessage.isNullOrBlank()) {
                    InlineInfoBanner(message = infoMessage)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(profile.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (!profile.fullName.equals(profile.displayName, ignoreCase = true)) {
                            Text(profile.fullName, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("${profile.bond.label} • ${profile.sector}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(profile.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = onRefreshStatus,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("gate_refresh_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Verificar Situação Agora")
                    }
                }
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("gate_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_logout))
                }
            }
        }
    }
}
