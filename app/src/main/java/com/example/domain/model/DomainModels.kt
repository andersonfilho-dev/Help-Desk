package com.example.domain.model

enum class UserRole(val apiValue: String, val label: String) {
    SUPERADMIN("SUPERADMIN", "Superadmin"),
    ADMINISTRADOR("ADMINISTRADOR", "Administrador"),
    TECNICO("TECNICO", "Técnico STI"),
    USUARIO("USUARIO", "Usuário"),
    CONSULTA("CONSULTA", "Consulta");

    companion object {
        fun fromApi(value: String?): UserRole {
            val normalized = value?.trim()?.uppercase().orEmpty()
            return when (normalized) {
                "SUPERADMIN", "SUPER_ADMIN" -> SUPERADMIN
                "ADMINISTRADOR", "ADMIN" -> ADMINISTRADOR
                "TECNICO", "TÉCNICO", "TECH" -> TECNICO
                "CONSULTA", "READONLY", "VIEWER" -> CONSULTA
                else -> entries.firstOrNull { it.apiValue.equals(normalized, ignoreCase = true) } ?: USUARIO
            }
        }
    }
}

enum class AccountStatus(val apiValue: String, val label: String) {
    PENDENTE("PENDENTE", "Pendente de Aprovação"),
    APROVADO("APROVADO", "Aprovado"),
    REJEITADO("REJEITADO", "Rejeitado"),
    SUSPENSO("SUSPENSO", "Suspenso");

    companion object {
        fun fromApi(value: String?): AccountStatus {
            val normalized = value?.trim()?.uppercase().orEmpty()
            return when (normalized) {
                "APROVADO", "APPROVED", "ATIVO", "ACTIVE" -> APROVADO
                "REJEITADO", "REJECTED", "NEGADO" -> REJEITADO
                "SUSPENSO", "SUSPENDED", "BLOQUEADO", "BLOCKED", "INATIVO" -> SUSPENSO
                else -> entries.firstOrNull { it.apiValue.equals(normalized, ignoreCase = true) } ?: PENDENTE
            }
        }
    }
}

enum class EmploymentBond(
    val apiValue: String,
    val label: String,
    val description: String,
    val requiresMilitaryRank: Boolean
) {
    MILITAR(
        apiValue = "MILITAR",
        label = "Militar",
        description = "Militar da ativa ou reserva (com posto/graduação e nome de guerra)",
        requiresMilitaryRank = true
    ),
    SERVIDOR_CIVIL(
        apiValue = "SERVIDOR_CIVIL",
        label = "Servidor civil",
        description = "Servidor civil do Exército / 4º DSup (sem patente militar)",
        requiresMilitaryRank = false
    ),
    TERCEIRIZADO(
        apiValue = "TERCEIRIZADO",
        label = "Terceirizado",
        description = "Colaborador terceirizado ou prestador de serviço",
        requiresMilitaryRank = false
    );

    companion object {
        fun fromApi(value: String?, fallbackRank: MilitaryRank? = null): EmploymentBond {
            val normalized = value?.trim()?.uppercase().orEmpty()
            return when (normalized) {
                "MILITAR", "MIL" -> MILITAR
                "SERVIDOR_CIVIL", "SERVIDOR CIVIL", "CIVIL", "SC" -> SERVIDOR_CIVIL
                "TERCEIRIZADO", "TERC", "PRESTADOR" -> TERCEIRIZADO
                else -> when (fallbackRank) {
                    MilitaryRank.CIVIL -> SERVIDOR_CIVIL
                    MilitaryRank.TERCEIRIZADO -> TERCEIRIZADO
                    else -> MILITAR
                }
            }
        }
    }
}

enum class MilitaryRank(
    val code: String,
    val fullName: String,
    val shortTitle: String,
    val group: String,
    val level: Int,
    val isCommandPriority: Boolean = false
) {
    GEN_EX("GEN EX", "General de Exército", "Gen Ex", "Oficiais", 190, false),
    GEN_DIV("GEN DIV", "General de Divisão", "Gen Div", "Oficiais", 180, false),
    GEN_BDA("GEN BDA", "General de Brigada", "Gen Bda", "Oficiais", 170, false),
    CEL("CEL", "Coronel", "Cel", "Oficiais", 160, false),
    TC("TC", "Tenente-Coronel", "TC", "Oficiais", 150, true),
    MAJ("MAJ", "Major", "Maj", "Oficiais", 140, true),
    CAP("CAP", "Capitão", "Cap", "Oficiais", 120, false),
    TEN_1("1º TEN", "1º Tenente", "1º Ten", "Oficiais", 110, false),
    TEN_2("2º TEN", "2º Tenente", "2º Ten", "Oficiais", 100, false),
    ASP("ASP", "Aspirante-a-Oficial", "Asp", "Oficiais", 90, false),
    ST("ST", "Subtenente", "ST", "Praças", 80, false),
    SGT_1("1º SGT", "1º Sargento", "1º Sgt", "Praças", 70, false),
    SGT_2("2º SGT", "2º Sargento", "2º Sgt", "Praças", 60, false),
    SGT_3("3º SGT", "3º Sargento", "3º Sgt", "Praças", 50, false),
    CB("CB", "Cabo", "Cb", "Praças", 40, false),
    SD_EP("SD EP", "Soldado (Efetivo Profissional)", "Sd", "Praças", 30, false),
    SD_EV("SD EV", "Soldado (Efetivo Variável)", "Sd", "Praças", 20, false),
    CIVIL("CIVIL", "Servidor Civil", "SC", "Vínculo Civil", 10, false),
    TERCEIRIZADO("TERC", "Terceirizado", "Terc.", "Vínculo Civil", 5, false);

    val isMilitary: Boolean
        get() = this != CIVIL && this != TERCEIRIZADO

    val priorityBadgeLabel: String
        get() = when (this) {
            TC -> "01 • TC"
            MAJ -> "02 • MAJ"
            else -> code
        }

    companion object {
        val militaryEntries: List<MilitaryRank>
            get() = entries.filter { it.isMilitary }

        fun defaultForBond(bond: EmploymentBond): MilitaryRank = when (bond) {
            EmploymentBond.MILITAR -> SD_EV
            EmploymentBond.SERVIDOR_CIVIL -> CIVIL
            EmploymentBond.TERCEIRIZADO -> TERCEIRIZADO
        }

        fun fromApi(value: String?): MilitaryRank {
            val normalized = value
                ?.trim()
                ?.uppercase()
                ?.replace("°", "º")
                ?.replace(Regex("\\s+"), " ")
                .orEmpty()
            return when (normalized) {
                "GEN EX", "GEN_EX", "GENERAL DE EXERCITO", "GENERAL DE EXÉRCITO" -> GEN_EX
                "GEN DIV", "GEN_DIV", "GENERAL DE DIVISAO", "GENERAL DE DIVISÃO" -> GEN_DIV
                "GEN BDA", "GEN_BDA", "GENERAL DE BRIGADA" -> GEN_BDA
                "CEL", "CORONEL" -> CEL
                "TC", "01", "TEN CEL", "TEN-CEL", "TENENTE CORONEL", "TENENTE-CORONEL", "TENENTE-CORONEL (01)" -> TC
                "MAJ", "02", "MAJOR", "MAJOR (02)" -> MAJ
                "CAP", "CAPITAO", "CAPITÃO" -> CAP
                "1º TEN", "1 TEN", "1TEN", "1º TENENTE", "1 TENENTE" -> TEN_1
                "2º TEN", "2 TEN", "2TEN", "TEN", "2º TENENTE", "2 TENENTE" -> TEN_2
                "ASP", "ASPIRANTE", "ASP OF", "ASPIRANTE-A-OFICIAL" -> ASP
                "ST", "SUBTEN", "SUB TEN", "SUBTENENTE" -> ST
                "1º SGT", "1 SGT", "1SGT", "1º SARGENTO", "1 SARGENTO" -> SGT_1
                "2º SGT", "2 SGT", "2SGT", "2º SARGENTO", "2 SARGENTO" -> SGT_2
                "3º SGT", "3 SGT", "3SGT", "SGT", "3º SARGENTO", "3 SARGENTO" -> SGT_3
                "CB", "CABO" -> CB
                "SD EP", "SD_EP", "SD", "SOLDADO EP", "SOLDADO", "SOLDADO (EFETIVO PROFISSIONAL)" -> SD_EP
                "SD EV", "SD_EV", "SOLDADO EV", "SOLDADO (EFETIVO VARIÁVEL)" -> SD_EV
                "CIVIL", "SC", "SERVIDOR CIVIL", "SERVIDOR CIVIL / COLABORADOR" -> CIVIL
                "TERC", "TERCEIRIZADO" -> TERCEIRIZADO
                else -> entries.firstOrNull { it.code.equals(normalized, ignoreCase = true) } ?: SD_EV
            }
        }
    }
}

data class SectorOption(
    val id: String,
    val name: String,
    val isActive: Boolean = true
)

data class RankCatalogItem(
    val code: String,
    val label: String,
    val shortTitle: String,
    val category: String,
    val rankLevel: Int,
    val isCommandPriority: Boolean,
    val isActive: Boolean = true
) {
    fun toMilitaryRank(): MilitaryRank = MilitaryRank.fromApi(code)
}

enum class PasswordStrength(val score: Int, val label: String) {
    EMPTY(0, ""),
    WEAK(1, "Fraca"),
    FAIR(2, "Razoável"),
    GOOD(3, "Boa"),
    STRONG(4, "Forte")
}

object RegistrationValidators {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

    fun evaluatePasswordStrength(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.EMPTY
        if (password.length < 8) return PasswordStrength.WEAK
        var points = 1
        val hasLower = password.any { it.isLowerCase() }
        val hasUpper = password.any { it.isUpperCase() }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }
        if (hasLower && hasUpper) points++
        if (hasDigit) points++
        if (hasSymbol || password.length >= 12) points++
        return when {
            points <= 1 -> PasswordStrength.WEAK
            points == 2 -> PasswordStrength.FAIR
            points == 3 -> PasswordStrength.GOOD
            else -> PasswordStrength.STRONG
        }
    }

    fun formatPrimaryIdentity(
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String
    ): String {
        val cleanWar = warName.trim()
        val cleanFull = fullName.trim()
        return if (bond == EmploymentBond.MILITAR && rank.isMilitary) {
            val base = cleanWar.ifBlank { cleanFull.substringBefore(" ").ifBlank { "Militar" } }
            val upperBase = base.uppercase()
            if (upperBase.startsWith("${rank.code} ") || upperBase.startsWith("${rank.shortTitle.uppercase()} ")) {
                base
            } else {
                "${rank.shortTitle} $base"
            }
        } else {
            cleanWar.ifBlank { cleanFull.ifBlank { bond.label } }
        }
    }
}

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAtEpochSec: Long
)

data class UserProfile(
    val id: String,
    val fullName: String,
    val email: String,
    val sector: String,
    val role: UserRole,
    val status: AccountStatus,
    val bond: EmploymentBond = EmploymentBond.MILITAR,
    val rank: MilitaryRank = MilitaryRank.SD_EV,
    val warName: String = "",
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val displayName: String
        get() = RegistrationValidators.formatPrimaryIdentity(bond, rank, warName, fullName)

    val identityDetail: String
        get() = if (bond == EmploymentBond.MILITAR && rank.isMilitary) {
            "${rank.fullName} • $sector"
        } else {
            "${bond.label} • $sector"
        }
}

data class DeviceMetadata(
    val installationUuid: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val appVersion: String
)

data class UserDevice(
    val id: String,
    val userId: String,
    val installationUuid: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val appVersion: String,
    val isRevoked: Boolean,
    val firstRegisteredAt: String,
    val lastSeenAt: String
)

enum class TicketCategory(val apiValue: String, val label: String) {
    HARDWARE("Hardware", "Hardware"),
    SOFTWARE("Software", "Software"),
    REDE("Rede", "Rede"),
    IMPRESSORAS("Impressoras", "Impressoras"),
    SISTEMAS("Sistemas", "Sistemas"),
    ACESSO_E_CONTAS("Acesso e contas", "Acesso e contas"),
    TELEFONIA("Telefonia", "Telefonia"),
    OUTROS("Outros", "Outros");

    companion object {
        fun fromApi(value: String?): TicketCategory =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: OUTROS
    }
}

enum class TicketPriority(val apiValue: String, val label: String) {
    BAIXA("Baixa", "Baixa"),
    MEDIA("Media", "Média"),
    ALTA("Alta", "Alta"),
    CRITICA("Critica", "Crítica");

    companion object {
        fun fromApi(value: String?): TicketPriority =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: MEDIA
    }
}

enum class TicketStatus(val apiValue: String, val label: String) {
    ABERTO("Aberto", "Aberto"),
    AGUARDANDO_ATENDIMENTO("Aguardando atendimento", "Aguardando atendimento"),
    EM_ANDAMENTO("Em andamento", "Em andamento"),
    AGUARDANDO_USUARIO("Aguardando usuario", "Aguardando usuário"),
    AGUARDANDO_TERCEIRO("Aguardando terceiro", "Aguardando terceiro"),
    RESOLVIDO("Resolvido", "Resolvido"),
    ENCERRADO("Encerrado", "Encerrado"),
    CANCELADO("Cancelado", "Cancelado");

    val isClosedOrDone: Boolean
        get() = this == RESOLVIDO || this == ENCERRADO || this == CANCELADO

    companion object {
        fun fromApi(value: String?): TicketStatus =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: ABERTO
    }
}

data class Ticket(
    val id: String,
    val protocol: String,
    val requesterId: String,
    val requesterName: String,
    val requesterRank: MilitaryRank = MilitaryRank.SD_EV,
    val requesterRankLevel: Int = requesterRank.level,
    val sector: String,
    val location: String = "Não informado",
    val title: String,
    val description: String,
    val category: TicketCategory,
    val priority: TicketPriority,
    val assetId: String? = null,
    val assetLabel: String? = null,
    val assignedTechnicianId: String? = null,
    val assignedTechnicianName: String? = null,
    val status: TicketStatus,
    val slaDeadline: String? = null,
    val solutionApplied: String? = null,
    val openedAt: String,
    val closedAt: String? = null,
    val updatedAt: String = openedAt,
    val queueScore: Int = TicketQueueSorter.computeQueueScore(requesterRank, priority)
)

object TicketQueueSorter {
    private fun TicketPriority.commandBonus(): Int = when (this) {
        TicketPriority.CRITICA -> 40
        TicketPriority.ALTA -> 30
        TicketPriority.MEDIA -> 20
        TicketPriority.BAIXA -> 10
    }

    private fun TicketPriority.mergedWeight(): Int = when (this) {
        TicketPriority.CRITICA -> 320
        TicketPriority.ALTA -> 240
        TicketPriority.MEDIA -> 160
        TicketPriority.BAIXA -> 80
    }

    /**
     * Pontuação unificada (idêntica à função SQL public.compute_ticket_queue_score):
     * - 01 (TC): 1010..1040 (sempre na frente de todos)
     * - 02 (MAJ): 910..940 (sempre logo após o 01 e na frente de todos os demais)
     * - Demais patentes: mescla prioridade técnica (80..320) + nível hierárquico (10..190)
     */
    fun computeQueueScore(rank: MilitaryRank, priority: TicketPriority): Int = when (rank) {
        MilitaryRank.TC -> 1000 + priority.commandBonus()
        MilitaryRank.MAJ -> 900 + priority.commandBonus()
        else -> priority.mergedWeight() + rank.level
    }

    fun sortByHierarchyAndPriority(tickets: List<Ticket>): List<Ticket> =
        tickets.sortedWith(
            compareBy<Ticket> { it.status.isClosedOrDone }
                .thenByDescending { computeQueueScore(it.requesterRank, it.priority) }
                .thenByDescending { it.openedAt }
        )
}

data class TicketComment(
    val id: String,
    val ticketId: String,
    val authorId: String,
    val authorName: String,
    val authorRole: UserRole,
    val content: String,
    val isInternal: Boolean = false,
    val createdAt: String
)

data class TicketAttachment(
    val id: String,
    val ticketId: String,
    val uploadedBy: String,
    val fileName: String,
    val storagePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: String
)

data class TicketHistoryEntry(
    val id: String,
    val ticketId: String,
    val actorId: String,
    val actorName: String,
    val action: String,
    val previousValue: String? = null,
    val newValue: String? = null,
    val createdAt: String
)

enum class AssetType(
    val apiValue: String,
    val label: String,
    val supportsNetworkIp: Boolean,
    val identificationLabel: String,
    val identificationHint: String,
    val responsibleLabel: String,
    val specsLabel: String,
    val specsHint: String
) {
    DESKTOP(
        apiValue = "Desktop",
        label = "Desktop",
        supportsNetworkIp = true,
        identificationLabel = "Nome da máquina / Hostname *",
        identificationHint = "Ex.: PC-S4-01 ou Estação Protocolo",
        responsibleLabel = "Com quem está (militar/servidor)",
        specsLabel = "Configuração (SO / CPU / RAM / SSD)",
        specsHint = "Ex.: Win 11 • i5 • 16GB • SSD 512GB"
    ),
    NOTEBOOK(
        apiValue = "Notebook",
        label = "Notebook",
        supportsNetworkIp = true,
        identificationLabel = "Nome do notebook / Hostname *",
        identificationHint = "Ex.: NB-CMT-01 ou Notebook STI",
        responsibleLabel = "Com quem está (militar/servidor)",
        specsLabel = "Configuração (SO / CPU / RAM / SSD)",
        specsHint = "Ex.: Win 11 • i7 • 16GB • SSD 512GB"
    ),
    MONITOR(
        apiValue = "Monitor",
        label = "Monitor",
        supportsNetworkIp = false,
        identificationLabel = "Identificação do monitor *",
        identificationHint = "Ex.: Monitor Dell 24\" Mesa 2",
        responsibleLabel = "Com quem está (militar/servidor)",
        specsLabel = "Tamanho e entradas",
        specsHint = "Ex.: 24\" • HDMI / DisplayPort"
    ),
    IMPRESSORA(
        apiValue = "Impressora",
        label = "Impressora",
        supportsNetworkIp = true,
        identificationLabel = "Identificação da impressora *",
        identificationHint = "Ex.: HP LaserJet Almoxarifado",
        responsibleLabel = "Responsável pelo setor/equipamento",
        specsLabel = "Conexão / Suprimento",
        specsHint = "Ex.: Rede Ethernet • Toner 58A"
    ),
    ROTEADOR(
        apiValue = "Roteador",
        label = "Roteador",
        supportsNetworkIp = true,
        identificationLabel = "Identificação do roteador *",
        identificationHint = "Ex.: RTR-S3-WiFi ou MikroTik Borda",
        responsibleLabel = "Responsável técnico",
        specsLabel = "Banda / Firmware / Observação",
        specsHint = "Ex.: Dual Band • SSID 4DSup-Intranet"
    ),
    SWITCH(
        apiValue = "Switch",
        label = "Switch",
        supportsNetworkIp = true,
        identificationLabel = "Identificação do switch *",
        identificationHint = "Ex.: SW-RACK-PRINCIPAL-01",
        responsibleLabel = "Responsável técnico",
        specsLabel = "Portas / PoE / Rack",
        specsHint = "Ex.: 24 portas Gigabit PoE • Rack STI"
    ),
    PERIFERICO(
        apiValue = "Periférico",
        label = "Periférico",
        supportsNetworkIp = false,
        identificationLabel = "Identificação do periférico *",
        identificationHint = "Ex.: Nobreak SMS 1200VA ou Scanner",
        responsibleLabel = "Com quem está (militar/servidor)",
        specsLabel = "Especificação técnica",
        specsHint = "Ex.: 1200VA Bivolt / USB"
    ),
    OUTRO(
        apiValue = "Outro",
        label = "Outros",
        supportsNetworkIp = true,
        identificationLabel = "Identificação do equipamento *",
        identificationHint = "Ex.: Servidor NAS ou Projetor Auditório",
        responsibleLabel = "Com quem está / Responsável",
        specsLabel = "Especificações técnicas",
        specsHint = "Detalhes principais do equipamento"
    );

    companion object {
        fun fromApi(value: String?): AssetType =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: OUTRO
    }
}

enum class AssetCondition(val apiValue: String) {
    NOVO("Novo"),
    BOM("Bom"),
    REGULAR("Regular"),
    DESGASTADO("Desgastado"),
    INSERVIVEL("Inservível");

    companion object {
        fun fromApi(value: String?): AssetCondition =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: BOM
    }
}

enum class AssetStatus(val apiValue: String) {
    ATIVO("Ativo"),
    EM_MANUTENCAO("Em Manutenção"),
    RESERVA("Reserva"),
    BAIXADO("Baixado");

    companion object {
        fun fromApi(value: String?): AssetStatus =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: ATIVO
    }
}

data class Asset(
    val id: String,
    val patrimonyCode: String = "",
    val identification: String,
    val type: AssetType,
    val manufacturer: String = "",
    val model: String = "",
    val serialNumber: String? = null,
    val sector: String = "",
    val location: String = "",
    val ipAddress: String = "",
    val responsibleName: String = "",
    val specsSummary: String = "",
    val conditionState: AssetCondition = AssetCondition.BOM,
    val status: AssetStatus = AssetStatus.ATIVO,
    val warrantyUntil: String? = null,
    val notes: String = "",
    val createdAt: String = ""
) {
    val displayPatrimony: String
        get() = patrimonyCode.ifBlank { "Sem patrimônio" }

    val displayPlace: String
        get() = listOf(sector.trim(), location.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")
            .ifBlank { "Seção não informada" }
}

enum class MaintenanceType(val apiValue: String) {
    PREVENTIVA("Preventiva"),
    CORRETIVA("Corretiva"),
    UPGRADE("Upgrade"),
    INSPECAO("Inspeção");

    companion object {
        fun fromApi(value: String?): MaintenanceType =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: CORRETIVA
    }
}

enum class MaintenanceStatus(val apiValue: String) {
    AGENDADA("Agendada"),
    EM_ANDAMENTO("Em andamento"),
    CONCLUIDA("Concluída"),
    CANCELADA("Cancelada");

    companion object {
        fun fromApi(value: String?): MaintenanceStatus =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: EM_ANDAMENTO
    }
}

data class MaintenanceRecord(
    val id: String,
    val assetId: String,
    val assetPatrimony: String,
    val type: MaintenanceType,
    val description: String,
    val technicianId: String,
    val technicianName: String,
    val performedAt: String,
    val status: MaintenanceStatus,
    val partsUsed: String = "",
    val observations: String = "",
    val result: String = ""
)

data class AppNotification(
    val id: String,
    val userId: String,
    val title: String,
    val message: String,
    val eventType: String,
    val referenceId: String? = null,
    val isRead: Boolean,
    val createdAt: String
)

data class AuditLog(
    val id: String,
    val actorId: String?,
    val actorEmail: String,
    val action: String,
    val entityType: String,
    val entityId: String?,
    val details: String,
    val createdAt: String
)

data class DashboardMetrics(
    val totalTickets: Int = 0,
    val openTickets: Int = 0,
    val inProgressTickets: Int = 0,
    val waitingTickets: Int = 0,
    val resolvedTickets: Int = 0,
    val overdueTickets: Int = 0,
    val totalAssets: Int = 0,
    val assetsInMaintenance: Int = 0,
    val activeUsers: Int = 0,
    val availableTechnicians: Int = 0,
    val byCategory: Map<String, Int> = emptyMap(),
    val byPriority: Map<String, Int> = emptyMap(),
    val byStatus: Map<String, Int> = emptyMap(),
    val byTechnician: Map<String, Int> = emptyMap()
)

enum class InstitutionalSector(val label: String) {
    STI("STI — Tecnologia da Informação"),
    COMANDO("Comando / Subcomando"),
    S1_PESSOAL("1ª Seção — Pessoal (S1)"),
    S2_INTELIGENCIA("2ª Seção — Inteligência (S2)"),
    S3_OPERACOES("3ª Seção — Operações (S3)"),
    S4_LOGISTICA("4ª Seção — Logística / Suprimento (S4)"),
    SALC("SALC — Aquisições e Licitações"),
    FISCALIZACAO("Fiscalização Administrativa"),
    TESOURARIA("Tesouraria / Contabilidade"),
    ALMOXARIFADO("Almoxarifado / Depósitos"),
    SAUDE("Seção de Saúde"),
    OUTRO("Outro Setor");
}

data class AppRelease(
    val id: String,
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String = "",
    val isMandatory: Boolean = false,
    val isPublished: Boolean = true,
    val sha256Checksum: String? = null,
    val publishedAt: String = ""
)

object AppUpdatePolicy {
    fun isUpdateAvailable(currentVersionCode: Int, latest: AppRelease?): Boolean {
        if (latest == null || !latest.isPublished) return false
        return latest.versionCode > currentVersionCode && isSafeDownloadUrl(latest.downloadUrl)
    }

    fun isAdminCandidateAvailable(
        currentVersionCode: Int,
        latestPublished: AppRelease?,
        pendingDraft: AppRelease?
    ): Boolean {
        val publishedCode = latestPublished?.versionCode ?: 0
        if (pendingDraft != null && !pendingDraft.isPublished && pendingDraft.versionCode > publishedCode) {
            return true
        }
        return latestPublished != null && currentVersionCode > publishedCode
    }

    fun isSafeDownloadUrl(url: String?): Boolean {
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        return clean.length > 12 && !clean.contains(" ")
    }
}

enum class ChatChannelType(val apiValue: String, val label: String) {
    TICKET("TICKET", "Chat do Chamado"),
    SUPPORT_DESK("SUPPORT_DESK", "Plantão STI"),
    STI_TEAM("STI_TEAM", "Equipe STI");

    companion object {
        fun fromApi(value: String?): ChatChannelType =
            entries.firstOrNull { it.apiValue.equals(value?.trim(), ignoreCase = true) } ?: SUPPORT_DESK
    }
}

enum class ChatRoomStatus(val apiValue: String, val label: String) {
    OPEN("OPEN", "Aberto"),
    CLOSED("CLOSED", "Encerrado");

    companion object {
        fun fromApi(value: String?): ChatRoomStatus =
            entries.firstOrNull { it.apiValue.equals(value?.trim(), ignoreCase = true) } ?: OPEN
    }
}

data class ChatRoom(
    val id: String,
    val channelType: ChatChannelType,
    val title: String,
    val subtitle: String = "",
    val sector: String = "",
    val createdBy: String,
    val createdByName: String,
    val assignedStaffId: String? = null,
    val assignedStaffName: String? = null,
    val status: ChatRoomStatus = ChatRoomStatus.OPEN,
    val lastMessagePreview: String = "",
    val lastMessageSender: String = "",
    val lastMessageAt: String = "",
    val messageCount: Int = 0,
    val createdAt: String = "",
    val updatedAt: String = ""
)

data class ChatMessage(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: UserRole = UserRole.USUARIO,
    val content: String,
    val isInternal: Boolean = false,
    val createdAt: String = ""
)

