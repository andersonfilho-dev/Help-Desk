package com.example.data.remote

import com.example.domain.model.AccountStatus
import com.example.domain.model.AppNotification
import com.example.domain.model.AppRelease
import com.example.domain.model.Asset
import com.example.domain.model.AssetCondition
import com.example.domain.model.AssetStatus
import com.example.domain.model.AssetType
import com.example.domain.model.AuditLog
import com.example.domain.model.ChatChannelType
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRoom
import com.example.domain.model.ChatRoomStatus
import com.example.domain.model.EmploymentBond
import com.example.domain.model.MaintenanceRecord
import com.example.domain.model.MaintenanceStatus
import com.example.domain.model.MaintenanceType
import com.example.domain.model.MilitaryRank
import com.example.domain.model.RankCatalogItem
import com.example.domain.model.SectorOption
import com.example.domain.model.Ticket
import com.example.domain.model.TicketAttachment
import com.example.domain.model.TicketCategory
import com.example.domain.model.TicketComment
import com.example.domain.model.TicketHistoryEntry
import com.example.domain.model.TicketPriority
import com.example.domain.model.TicketQueueSorter
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserDevice
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class SignInRequest(
    val email: String,
    val password: String
)

@JsonClass(generateAdapter = true)
data class RefreshTokenRequest(
    @Json(name = "refresh_token") val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class SignUpRequest(
    val email: String,
    val password: String,
    val data: Map<String, String>
)

@JsonClass(generateAdapter = true)
data class RecoverPasswordRequest(
    val email: String
)

@JsonClass(generateAdapter = true)
data class UpdatePasswordRequest(
    val password: String
)

@JsonClass(generateAdapter = true)
data class AuthUserDto(
    val id: String,
    val email: String? = null,
    @Json(name = "user_metadata") val userMetadata: Map<String, Any?>? = null
)

@JsonClass(generateAdapter = true)
data class AuthResponseDto(
    val id: String? = null,
    val email: String? = null,
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "expires_in") val expiresIn: Long? = null,
    @Json(name = "expires_at") val expiresAt: Long? = null,
    val user: AuthUserDto? = null,
    val identities: List<Map<String, Any?>>? = null
)

@JsonClass(generateAdapter = true)
data class CreateProfileFallbackDto(
    val id: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "war_name") val warName: String = "",
    @Json(name = "bond_type") val bondType: String = EmploymentBond.MILITAR.apiValue,
    val email: String,
    val sector: String,
    @Json(name = "rank_code") val rankCode: String = MilitaryRank.SD_EV.code,
    val role: String = "USUARIO",
    val status: String = "PENDENTE"
)

@JsonClass(generateAdapter = true)
data class ProfileDto(
    val id: String,
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "war_name") val warName: String? = null,
    @Json(name = "bond_type") val bondType: String? = null,
    val email: String? = null,
    val sector: String? = null,
    @Json(name = "rank_code") val rankCode: String? = null,
    @Json(name = "rank_level") val rankLevel: Int? = null,
    val role: String? = null,
    val status: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toDomain(): UserProfile {
        val parsedRank = MilitaryRank.fromApi(rankCode)
        val parsedBond = EmploymentBond.fromApi(bondType, fallbackRank = parsedRank)
        return UserProfile(
            id = id,
            fullName = fullName.orEmpty().ifBlank { email.orEmpty().substringBefore("@").ifBlank { "Usuário STI" } },
            email = email.orEmpty(),
            sector = sector.orEmpty().ifBlank { "Não informado" },
            role = UserRole.fromApi(role),
            status = AccountStatus.fromApi(status),
            bond = parsedBond,
            rank = parsedRank,
            warName = warName.orEmpty().trim(),
            createdAt = createdAt.orEmpty(),
            updatedAt = updatedAt.orEmpty()
        )
    }
}

@JsonClass(generateAdapter = true)
data class SectorDto(
    val id: Any? = null,
    val name: String? = null,
    @Json(name = "is_active") val isActive: Boolean? = true
) {
    fun toDomain(): SectorOption? {
        val cleanName = name?.trim().orEmpty()
        if (cleanName.isBlank()) return null
        val idString = when (id) {
            is Number -> id.toLong().toString()
            else -> id?.toString().orEmpty().ifBlank { cleanName }
        }
        return SectorOption(
            id = idString,
            name = cleanName,
            isActive = isActive != false
        )
    }
}

@JsonClass(generateAdapter = true)
data class MilitaryRankCatalogDto(
    val code: String,
    val label: String? = null,
    @Json(name = "short_title") val shortTitle: String? = null,
    val category: String? = null,
    @Json(name = "rank_level") val rankLevel: Int? = null,
    @Json(name = "is_command_priority") val isCommandPriority: Boolean? = null,
    @Json(name = "is_active") val isActive: Boolean? = true
) {
    fun toDomain(): RankCatalogItem {
        val fallback = MilitaryRank.fromApi(code)
        return RankCatalogItem(
            code = code,
            label = label.orEmpty().ifBlank { fallback.fullName },
            shortTitle = shortTitle.orEmpty().ifBlank { fallback.shortTitle },
            category = category.orEmpty().ifBlank { fallback.group },
            rankLevel = rankLevel ?: fallback.level,
            isCommandPriority = isCommandPriority ?: fallback.isCommandPriority,
            isActive = isActive != false
        )
    }
}

@JsonClass(generateAdapter = true)
data class UserDeviceUpsertDto(
    @Json(name = "user_id") val userId: String,
    @Json(name = "installation_uuid") val installationUuid: String,
    val manufacturer: String,
    val model: String,
    @Json(name = "android_version") val androidVersion: String,
    @Json(name = "api_level") val apiLevel: Int,
    @Json(name = "app_version") val appVersion: String,
    @Json(name = "last_seen_at") val lastSeenAt: String
)

@JsonClass(generateAdapter = true)
data class UserDeviceDto(
    val id: String,
    @Json(name = "user_id") val userId: String,
    @Json(name = "installation_uuid") val installationUuid: String,
    val manufacturer: String,
    val model: String,
    @Json(name = "android_version") val androidVersion: String,
    @Json(name = "api_level") val apiLevel: Int,
    @Json(name = "app_version") val appVersion: String,
    @Json(name = "is_revoked") val isRevoked: Boolean = false,
    @Json(name = "first_registered_at") val firstRegisteredAt: String? = null,
    @Json(name = "last_seen_at") val lastSeenAt: String? = null
) {
    fun toDomain() = UserDevice(
        id = id,
        userId = userId,
        installationUuid = installationUuid,
        manufacturer = manufacturer,
        model = model,
        androidVersion = androidVersion,
        apiLevel = apiLevel,
        appVersion = appVersion,
        isRevoked = isRevoked,
        firstRegisteredAt = firstRegisteredAt.orEmpty(),
        lastSeenAt = lastSeenAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class DeviceTokenUpsertDto(
    @Json(name = "user_id") val userId: String,
    @Json(name = "installation_id") val installationId: String,
    @Json(name = "fcm_token") val fcmToken: String,
    @Json(name = "device_model") val deviceModel: String,
    val manufacturer: String,
    @Json(name = "android_version") val androidVersion: String,
    @Json(name = "app_version") val appVersion: String,
    val active: Boolean = true,
    @Json(name = "updated_at") val updatedAt: String,
    @Json(name = "last_seen_at") val lastSeenAt: String
)

@JsonClass(generateAdapter = true)
data class DeviceTokenDto(
    val id: String,
    @Json(name = "user_id") val userId: String,
    @Json(name = "installation_id") val installationId: String,
    @Json(name = "fcm_token") val fcmToken: String,
    val active: Boolean = true
)

@JsonClass(generateAdapter = true)
data class MarkNotificationOpenedRpcRequest(
    @Json(name = "p_notification_id") val notificationId: String
)

@JsonClass(generateAdapter = true)
data class TicketDto(
    val id: String,
    val protocol: String? = null,
    @Json(name = "requester_auth_id") val requesterAuthId: String? = null,
    @Json(name = "requester_id") val requesterId: String? = null,
    @Json(name = "requester_name") val requesterName: String? = null,
    @Json(name = "requester_rank_code") val requesterRankCode: String? = null,
    @Json(name = "requester_rank_level") val requesterRankLevel: Int? = null,
    @Json(name = "queue_score") val queueScore: Int? = null,
    val sector: String? = null,
    val location: String? = null,
    val title: String? = null,
    val description: String? = null,
    val category: String? = null,
    val priority: String? = null,
    @Json(name = "asset_id") val assetId: String? = null,
    @Json(name = "asset_label") val assetLabel: String? = null,
    @Json(name = "assigned_technician_auth_id") val assignedTechnicianAuthId: String? = null,
    @Json(name = "assigned_technician_id") val assignedTechnicianId: String? = null,
    @Json(name = "assigned_technician_name") val assignedTechnicianName: String? = null,
    val status: String? = null,
    @Json(name = "sla_deadline") val slaDeadline: String? = null,
    @Json(name = "solution_applied") val solutionApplied: String? = null,
    @Json(name = "opened_at") val openedAt: String? = null,
    @Json(name = "closed_at") val closedAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toDomain(): Ticket {
        val rank = MilitaryRank.fromApi(requesterRankCode)
        val parsedPriority = TicketPriority.fromApi(priority)
        return Ticket(
            id = id,
            protocol = protocol.orEmpty().ifBlank { "STI-${id.take(6).uppercase()}" },
            requesterId = (requesterAuthId ?: requesterId).orEmpty(),
            requesterName = requesterName.orEmpty().ifBlank { "Solicitante" },
            requesterRank = rank,
            requesterRankLevel = requesterRankLevel ?: rank.level,
            queueScore = queueScore ?: TicketQueueSorter.computeQueueScore(rank, parsedPriority),
            sector = sector.orEmpty().ifBlank { "Não informado" },
            location = location.orEmpty().ifBlank { "Não informado" },
            title = title.orEmpty().ifBlank { "(Sem título)" },
            description = description.orEmpty(),
            category = TicketCategory.fromApi(category),
            priority = parsedPriority,
            assetId = assetId,
            assetLabel = assetLabel,
            assignedTechnicianId = assignedTechnicianAuthId ?: assignedTechnicianId,
            assignedTechnicianName = assignedTechnicianName,
            status = TicketStatus.fromApi(status),
            slaDeadline = slaDeadline,
            solutionApplied = solutionApplied,
            openedAt = openedAt.orEmpty(),
            closedAt = closedAt,
            updatedAt = updatedAt ?: openedAt.orEmpty()
        )
    }
}

@JsonClass(generateAdapter = true)
data class CreateTicketDto(
    val protocol: String,
    @Json(name = "requester_auth_id") val requesterId: String,
    @Json(name = "requester_name") val requesterName: String,
    @Json(name = "requester_rank_code") val requesterRankCode: String,
    @Json(name = "requester_rank_level") val requesterRankLevel: Int,
    val sector: String,
    val location: String,
    val title: String,
    val description: String,
    val category: String,
    val priority: String,
    @Json(name = "asset_id") val assetId: String? = null,
    @Json(name = "asset_label") val assetLabel: String? = null
)

@JsonClass(generateAdapter = true)
data class TicketCommentDto(
    val id: String,
    @Json(name = "ticket_id") val ticketId: String? = null,
    @Json(name = "author_auth_id") val authorAuthId: String? = null,
    @Json(name = "author_id") val authorId: String? = null,
    @Json(name = "author_name") val authorName: String? = null,
    @Json(name = "author_role") val authorRole: String? = null,
    val content: String? = null,
    @Json(name = "is_internal") val isInternal: Boolean? = false,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = TicketComment(
        id = id,
        ticketId = ticketId.orEmpty(),
        authorId = (authorAuthId ?: authorId).orEmpty(),
        authorName = authorName.orEmpty().ifBlank { "Usuário" },
        authorRole = UserRole.fromApi(authorRole),
        content = content.orEmpty(),
        isInternal = isInternal == true,
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateTicketCommentDto(
    @Json(name = "ticket_id") val ticketId: String,
    @Json(name = "author_auth_id") val authorId: String,
    @Json(name = "author_name") val authorName: String,
    @Json(name = "author_role") val authorRole: String,
    val content: String,
    @Json(name = "is_internal") val isInternal: Boolean = false
)

@JsonClass(generateAdapter = true)
data class TicketAttachmentDto(
    val id: String,
    @Json(name = "ticket_id") val ticketId: String,
    @Json(name = "uploaded_by") val uploadedBy: String,
    @Json(name = "file_name") val fileName: String,
    @Json(name = "storage_path") val storagePath: String,
    @Json(name = "mime_type") val mimeType: String,
    @Json(name = "size_bytes") val sizeBytes: Long,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = TicketAttachment(
        id = id,
        ticketId = ticketId,
        uploadedBy = uploadedBy,
        fileName = fileName,
        storagePath = storagePath,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateTicketAttachmentDto(
    @Json(name = "ticket_id") val ticketId: String,
    @Json(name = "uploaded_by") val uploadedBy: String,
    @Json(name = "file_name") val fileName: String,
    @Json(name = "storage_path") val storagePath: String,
    @Json(name = "mime_type") val mimeType: String,
    @Json(name = "size_bytes") val sizeBytes: Long
)

@JsonClass(generateAdapter = true)
data class TicketHistoryDto(
    val id: String,
    @Json(name = "ticket_id") val ticketId: String? = null,
    @Json(name = "actor_auth_id") val actorAuthId: String? = null,
    @Json(name = "actor_id") val actorId: String? = null,
    @Json(name = "actor_name") val actorName: String? = null,
    val action: String? = null,
    @Json(name = "previous_value") val previousValue: String? = null,
    @Json(name = "new_value") val newValue: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = TicketHistoryEntry(
        id = id,
        ticketId = ticketId.orEmpty(),
        actorId = (actorAuthId ?: actorId).orEmpty(),
        actorName = actorName.orEmpty().ifBlank { "Sistema" },
        action = action.orEmpty().ifBlank { "Atualização" },
        previousValue = previousValue,
        newValue = newValue,
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateTicketHistoryDto(
    @Json(name = "ticket_id") val ticketId: String,
    @Json(name = "actor_auth_id") val actorId: String,
    @Json(name = "actor_name") val actorName: String,
    val action: String,
    @Json(name = "previous_value") val previousValue: String? = null,
    @Json(name = "new_value") val newValue: String? = null
)

@JsonClass(generateAdapter = true)
data class AssetDto(
    val id: String,
    @Json(name = "patrimony_code") val patrimonyCode: String? = null,
    val identification: String? = null,
    @Json(name = "asset_type") val assetType: String? = null,
    val manufacturer: String? = "",
    val model: String? = "",
    @Json(name = "serial_number") val serialNumber: String? = null,
    val location: String? = null,
    @Json(name = "responsible_name") val responsibleName: String? = "",
    @Json(name = "condition_state") val conditionState: String? = "Bom",
    val status: String? = "Ativo",
    @Json(name = "warranty_until") val warrantyUntil: String? = null,
    val notes: String? = "",
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = Asset(
        id = id,
        patrimonyCode = patrimonyCode.orEmpty().ifBlank { "PAT-${id.take(6).uppercase()}" },
        identification = identification.orEmpty().ifBlank { "Equipamento" },
        type = AssetType.fromApi(assetType),
        manufacturer = manufacturer.orEmpty(),
        model = model.orEmpty(),
        serialNumber = serialNumber,
        location = location.orEmpty().ifBlank { "Não informado" },
        responsibleName = responsibleName.orEmpty(),
        conditionState = AssetCondition.fromApi(conditionState),
        status = AssetStatus.fromApi(status),
        warrantyUntil = warrantyUntil,
        notes = notes.orEmpty(),
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateAssetDto(
    @Json(name = "patrimony_code") val patrimonyCode: String,
    val identification: String,
    @Json(name = "asset_type") val assetType: String,
    val manufacturer: String,
    val model: String,
    @Json(name = "serial_number") val serialNumber: String? = null,
    val location: String,
    @Json(name = "responsible_name") val responsibleName: String,
    @Json(name = "condition_state") val conditionState: String,
    val status: String,
    @Json(name = "warranty_until") val warrantyUntil: String? = null,
    val notes: String = ""
)

@JsonClass(generateAdapter = true)
data class MaintenanceRecordDto(
    val id: String,
    @Json(name = "asset_id") val assetId: String? = null,
    @Json(name = "asset_patrimony") val assetPatrimony: String? = null,
    @Json(name = "maintenance_type") val maintenanceType: String? = null,
    val description: String? = null,
    @Json(name = "technician_auth_id") val technicianAuthId: String? = null,
    @Json(name = "technician_id") val technicianId: String? = null,
    @Json(name = "technician_name") val technicianName: String? = null,
    @Json(name = "performed_at") val performedAt: String? = null,
    val status: String? = null,
    @Json(name = "parts_used") val partsUsed: String? = "",
    val observations: String? = "",
    val result: String? = ""
) {
    fun toDomain() = MaintenanceRecord(
        id = id,
        assetId = assetId.orEmpty(),
        assetPatrimony = assetPatrimony.orEmpty(),
        type = MaintenanceType.fromApi(maintenanceType),
        description = description.orEmpty(),
        technicianId = (technicianAuthId ?: technicianId).orEmpty(),
        technicianName = technicianName.orEmpty().ifBlank { "Técnico STI" },
        performedAt = performedAt.orEmpty(),
        status = MaintenanceStatus.fromApi(status),
        partsUsed = partsUsed.orEmpty(),
        observations = observations.orEmpty(),
        result = result.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateMaintenanceDto(
    @Json(name = "asset_id") val assetId: String,
    @Json(name = "asset_patrimony") val assetPatrimony: String,
    @Json(name = "maintenance_type") val maintenanceType: String,
    val description: String,
    @Json(name = "technician_auth_id") val technicianId: String,
    @Json(name = "technician_name") val technicianName: String,
    val status: String,
    @Json(name = "parts_used") val partsUsed: String,
    val observations: String,
    val result: String
)

@JsonClass(generateAdapter = true)
data class NotificationDto(
    val id: String,
    @Json(name = "user_id") val userId: String,
    val title: String,
    val message: String,
    @Json(name = "event_type") val eventType: String,
    @Json(name = "reference_id") val referenceId: String? = null,
    @Json(name = "is_read") val isRead: Boolean = false,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = AppNotification(
        id = id,
        userId = userId,
        title = title,
        message = message,
        eventType = eventType,
        referenceId = referenceId,
        isRead = isRead,
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class AuditLogDto(
    val id: String,
    @Json(name = "actor_auth_id") val actorAuthId: String? = null,
    @Json(name = "actor_id") val actorId: String? = null,
    @Json(name = "actor_email") val actorEmail: String? = null,
    val action: String? = null,
    @Json(name = "entity_type") val entityType: String? = null,
    @Json(name = "entity_id") val entityId: String? = null,
    val details: Any? = null,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = AuditLog(
        id = id,
        actorId = actorAuthId ?: actorId,
        actorEmail = actorEmail.orEmpty().ifBlank { "sistema" },
        action = action.orEmpty().ifBlank { "EVENTO" },
        entityType = entityType.orEmpty().ifBlank { "sistema" },
        entityId = entityId,
        details = details?.toString().orEmpty(),
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class AdminUserActionRequest(
    val action: String,
    @Json(name = "target_user_id") val targetUserId: String,
    @Json(name = "new_role") val newRole: String? = null,
    @Json(name = "device_id") val deviceId: String? = null,
    val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminManageUserRpcRequest(
    @Json(name = "p_action") val action: String,
    @Json(name = "p_target_user_id") val targetUserId: String,
    @Json(name = "p_new_role") val newRole: String? = null,
    @Json(name = "p_device_id") val deviceId: String? = null,
    @Json(name = "p_reason") val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class SendAdminNotificationRpcRequest(
    @Json(name = "p_title") val title: String,
    @Json(name = "p_message") val message: String,
    @Json(name = "p_target_scope") val targetScope: String,
    @Json(name = "p_target_user_id") val targetUserId: String? = null
)

@JsonClass(generateAdapter = true)
data class SendAdminNotificationRpcResponse(
    val ok: Boolean = false,
    @Json(name = "sent_count") val sentCount: Int = 0,
    val scope: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminUpdateUserRankRpcRequest(
    @Json(name = "p_target_user_id") val targetUserId: String,
    @Json(name = "p_new_rank_code") val newRankCode: String
)

@JsonClass(generateAdapter = true)
data class AdminManageSectorRpcRequest(
    @Json(name = "p_action") val action: String,
    @Json(name = "p_name") val name: String? = null,
    @Json(name = "p_sector_id") val sectorId: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminToggleRankRpcRequest(
    @Json(name = "p_rank_code") val rankCode: String,
    @Json(name = "p_is_active") val isActive: Boolean
)

@JsonClass(generateAdapter = true)
data class AppReleaseDto(
    val id: String,
    @Json(name = "version_code") val versionCode: Int,
    @Json(name = "version_name") val versionName: String,
    @Json(name = "download_url") val downloadUrl: String,
    @Json(name = "release_notes") val releaseNotes: String? = "",
    @Json(name = "is_mandatory") val isMandatory: Boolean? = false,
    @Json(name = "sha256_checksum") val sha256Checksum: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null
) {
    fun toDomain() = AppRelease(
        id = id,
        versionCode = versionCode,
        versionName = versionName,
        downloadUrl = downloadUrl,
        releaseNotes = releaseNotes.orEmpty(),
        isMandatory = isMandatory == true,
        sha256Checksum = sha256Checksum,
        publishedAt = publishedAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class AdminPublishAppReleaseRpcRequest(
    @Json(name = "p_version_code") val versionCode: Int,
    @Json(name = "p_version_name") val versionName: String,
    @Json(name = "p_download_url") val downloadUrl: String,
    @Json(name = "p_release_notes") val releaseNotes: String = "",
    @Json(name = "p_is_mandatory") val isMandatory: Boolean = false,
    @Json(name = "p_sha256_checksum") val sha256Checksum: String? = null
)

@JsonClass(generateAdapter = true)
data class UpdateOwnProfileRpcRequest(
    @Json(name = "p_full_name") val fullName: String,
    @Json(name = "p_war_name") val warName: String,
    @Json(name = "p_sector") val sector: String
)

@JsonClass(generateAdapter = true)
data class ChatRoomDto(
    val id: String,
    @Json(name = "channel_type") val channelType: String? = "SUPPORT_DESK",
    val title: String? = "",
    val subtitle: String? = "",
    val sector: String? = "",
    @Json(name = "created_by") val createdBy: String? = "",
    @Json(name = "created_by_name") val createdByName: String? = "",
    @Json(name = "assigned_staff_id") val assignedStaffId: String? = null,
    @Json(name = "assigned_staff_name") val assignedStaffName: String? = null,
    val status: String? = "OPEN",
    @Json(name = "last_message_preview") val lastMessagePreview: String? = "",
    @Json(name = "last_message_sender") val lastMessageSender: String? = "",
    @Json(name = "last_message_at") val lastMessageAt: String? = null,
    @Json(name = "message_count") val messageCount: Int? = 0,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toDomain() = ChatRoom(
        id = id,
        channelType = ChatChannelType.fromApi(channelType),
        title = title.orEmpty().ifBlank { "Conversa STI" },
        subtitle = subtitle.orEmpty(),
        sector = sector.orEmpty(),
        createdBy = createdBy.orEmpty(),
        createdByName = createdByName.orEmpty().ifBlank { "Usuário" },
        assignedStaffId = assignedStaffId,
        assignedStaffName = assignedStaffName,
        status = ChatRoomStatus.fromApi(status),
        lastMessagePreview = lastMessagePreview.orEmpty(),
        lastMessageSender = lastMessageSender.orEmpty(),
        lastMessageAt = lastMessageAt.orEmpty().ifBlank { updatedAt.orEmpty().ifBlank { createdAt.orEmpty() } },
        messageCount = messageCount ?: 0,
        createdAt = createdAt.orEmpty(),
        updatedAt = updatedAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateChatRoomDto(
    @Json(name = "channel_type") val channelType: String,
    val title: String,
    val subtitle: String = "",
    val sector: String = "",
    @Json(name = "created_by") val createdBy: String,
    @Json(name = "created_by_name") val createdByName: String,
    val status: String = "OPEN"
)

@JsonClass(generateAdapter = true)
data class ChatMessageDto(
    val id: String,
    @Json(name = "room_id") val roomId: String,
    @Json(name = "sender_id") val senderId: String? = "",
    @Json(name = "sender_name") val senderName: String? = "",
    @Json(name = "sender_role") val senderRole: String? = "USUARIO",
    val content: String? = "",
    @Json(name = "is_internal") val isInternal: Boolean? = false,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = ChatMessage(
        id = id,
        roomId = roomId,
        senderId = senderId.orEmpty(),
        senderName = senderName.orEmpty().ifBlank { "Usuário" },
        senderRole = UserRole.fromApi(senderRole),
        content = content.orEmpty(),
        isInternal = isInternal == true,
        createdAt = createdAt.orEmpty()
    )
}

@JsonClass(generateAdapter = true)
data class CreateChatMessageDto(
    @Json(name = "room_id") val roomId: String,
    @Json(name = "sender_id") val senderId: String,
    @Json(name = "sender_name") val senderName: String,
    @Json(name = "sender_role") val senderRole: String,
    val content: String,
    @Json(name = "is_internal") val isInternal: Boolean = false
)

