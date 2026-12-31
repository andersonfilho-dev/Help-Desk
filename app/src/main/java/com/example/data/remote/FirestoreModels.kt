package com.example.data.remote

import androidx.annotation.Keep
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
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.IgnoreExtraProperties
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object FirestoreTime {
    fun formatTimestamp(ts: Timestamp?): String {
        if (ts == null) return ""
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(ts.toDate())
    }

    fun formatEstimate(snapshot: DocumentSnapshot, field: String): String {
        val ts = snapshot.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        return formatTimestamp(ts)
    }

    fun nowIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date())
    }

    fun emailSha256Hex(email: String): String {
        val clean = email.trim().lowercase(Locale.US)
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

@Keep
data class MigratedProfileDto(
    @DocumentId val id: String = "",
    val email: String = "",
    val legacyUserId: String = "",
    val fullName: String = "",
    val warName: String = "",
    val bondType: String = EmploymentBond.MILITAR.apiValue,
    val rankCode: String = MilitaryRank.SD_EV.code,
    val sector: String = "",
    val role: String = UserRole.USUARIO.apiValue,
    val status: String = AccountStatus.PENDENTE.apiValue,
    val claimed: Boolean = false
) {
    fun toUserProfile(newUid: String): UserProfile {
        val rank = MilitaryRank.fromApi(rankCode)
        val bond = EmploymentBond.fromApi(bondType, rank)
        return UserProfile(
            id = newUid,
            fullName = fullName,
            email = email,
            sector = sector,
            role = UserRole.fromApi(role),
            status = AccountStatus.fromApi(status),
            bond = bond,
            rank = rank,
            warName = warName
        )
    }
}

@Keep
@IgnoreExtraProperties
data class FirestoreProfileDoc(
    @DocumentId val id: String = "",
    val fullName: String = "",
    val warName: String = "",
    val email: String = "",
    val bondType: String = "",
    val rankCode: String = "",
    val sector: String = "",
    val role: String = UserRole.USUARIO.apiValue,
    val status: String = AccountStatus.PENDENTE.apiValue,
    val legacyUserId: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toDomain(snapshot: DocumentSnapshot? = null): UserProfile {
        val parsedRank = MilitaryRank.fromApi(rankCode)
        val parsedBond = EmploymentBond.fromApi(bondType, parsedRank)
        val created = snapshot?.let { FirestoreTime.formatEstimate(it, "createdAt") }
            ?.ifBlank { FirestoreTime.formatTimestamp(createdAt) }
            ?: FirestoreTime.formatTimestamp(createdAt)
        val updated = snapshot?.let { FirestoreTime.formatEstimate(it, "updatedAt") }
            ?.ifBlank { FirestoreTime.formatTimestamp(updatedAt) }
            ?: FirestoreTime.formatTimestamp(updatedAt)
        return UserProfile(
            id = id,
            fullName = fullName,
            email = email,
            sector = sector,
            role = UserRole.fromApi(role),
            status = AccountStatus.fromApi(status),
            bond = parsedBond,
            rank = parsedRank,
            warName = warName,
            createdAt = created,
            updatedAt = updated.ifBlank { created }
        )
    }
}

object FirestoreMappers {
    fun snapshotToProfile(snapshot: DocumentSnapshot): UserProfile? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val rank = MilitaryRank.fromApi(data["rankCode"] as? String)
        val bond = EmploymentBond.fromApi(data["bondType"] as? String, rank)
        val created = FirestoreTime.formatEstimate(snapshot, "createdAt")
        val updated = FirestoreTime.formatEstimate(snapshot, "updatedAt").ifBlank { created }
        return UserProfile(
            id = snapshot.id,
            fullName = (data["fullName"] as? String).orEmpty(),
            email = (data["email"] as? String).orEmpty(),
            sector = (data["sector"] as? String).orEmpty(),
            role = UserRole.fromApi(data["role"] as? String),
            status = AccountStatus.fromApi(data["status"] as? String),
            bond = bond,
            rank = rank,
            warName = (data["warName"] as? String).orEmpty(),
            createdAt = created,
            updatedAt = updated
        )
    }

    fun snapshotToMigratedProfile(snapshot: DocumentSnapshot): MigratedProfileDto? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return MigratedProfileDto(
            id = snapshot.id,
            email = (data["email"] as? String).orEmpty().trim().lowercase(Locale.US),
            legacyUserId = (data["legacyUserId"] as? String).orEmpty(),
            fullName = (data["fullName"] as? String).orEmpty(),
            warName = (data["warName"] as? String).orEmpty(),
            bondType = (data["bondType"] as? String).orEmpty(),
            rankCode = (data["rankCode"] as? String).orEmpty(),
            sector = (data["sector"] as? String).orEmpty(),
            role = (data["role"] as? String).orEmpty(),
            status = (data["status"] as? String).orEmpty(),
            claimed = (data["claimed"] as? Boolean) == true
        )
    }

    fun snapshotToTicket(snapshot: DocumentSnapshot): Ticket? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val rank = MilitaryRank.fromApi(data["requesterRankCode"] as? String)
        val priority = TicketPriority.fromApi(data["priority"] as? String)
        val openedAt = FirestoreTime.formatEstimate(snapshot, "openedAt")
            .ifBlank { FirestoreTime.nowIsoUtc() }
        val updatedAt = FirestoreTime.formatEstimate(snapshot, "updatedAt")
            .ifBlank { openedAt }
        val closedAt = FirestoreTime.formatEstimate(snapshot, "closedAt").ifBlank { null }
        val score = (data["queueScore"] as? Number)?.toInt()
            ?: TicketQueueSorter.computeQueueScore(rank, priority)
        return Ticket(
            id = snapshot.id,
            protocol = (data["protocol"] as? String).orEmpty(),
            requesterId = (data["requesterId"] as? String).orEmpty(),
            requesterName = (data["requesterName"] as? String).orEmpty(),
            requesterRank = rank,
            requesterRankLevel = (data["requesterRankLevel"] as? Number)?.toInt() ?: rank.level,
            sector = (data["sector"] as? String).orEmpty(),
            location = (data["location"] as? String).orEmpty().ifBlank { "Não informado" },
            title = (data["title"] as? String).orEmpty(),
            description = (data["description"] as? String).orEmpty(),
            category = TicketCategory.fromApi(data["category"] as? String),
            priority = priority,
            assetId = (data["assetId"] as? String)?.takeIf { it.isNotBlank() },
            assetLabel = (data["assetLabel"] as? String)?.takeIf { it.isNotBlank() },
            assignedTechnicianId = (data["assignedTechnicianId"] as? String)?.takeIf { it.isNotBlank() },
            assignedTechnicianName = (data["assignedTechnicianName"] as? String)?.takeIf { it.isNotBlank() },
            status = TicketStatus.fromApi(data["status"] as? String),
            slaDeadline = (data["slaDeadline"] as? String)?.takeIf { it.isNotBlank() },
            solutionApplied = (data["solutionApplied"] as? String)?.takeIf { it.isNotBlank() },
            openedAt = openedAt,
            closedAt = closedAt,
            updatedAt = updatedAt,
            queueScore = score
        )
    }

    fun snapshotToTicketComment(snapshot: DocumentSnapshot): TicketComment? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return TicketComment(
            id = snapshot.id,
            ticketId = (data["ticketId"] as? String).orEmpty(),
            authorId = (data["authorId"] as? String).orEmpty(),
            authorName = (data["authorName"] as? String).orEmpty(),
            authorRole = UserRole.fromApi(data["authorRole"] as? String),
            content = (data["content"] as? String).orEmpty(),
            isInternal = (data["internal"] as? Boolean) == true,
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToTicketHistory(snapshot: DocumentSnapshot): TicketHistoryEntry? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return TicketHistoryEntry(
            id = snapshot.id,
            ticketId = (data["ticketId"] as? String).orEmpty(),
            actorId = (data["actorId"] as? String).orEmpty(),
            actorName = (data["actorName"] as? String).orEmpty(),
            action = (data["action"] as? String).orEmpty(),
            previousValue = (data["previousValue"] as? String)?.takeIf { it.isNotBlank() },
            newValue = (data["newValue"] as? String)?.takeIf { it.isNotBlank() },
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToTicketAttachment(snapshot: DocumentSnapshot): TicketAttachment? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val inlineData = (data["inlineBase64"] as? String)?.takeIf { it.isNotBlank() }
        val rawPath = (data["storagePath"] as? String).orEmpty()
        return TicketAttachment(
            id = snapshot.id,
            ticketId = (data["ticketId"] as? String).orEmpty(),
            uploadedBy = (data["uploadedBy"] as? String).orEmpty(),
            fileName = (data["fileName"] as? String).orEmpty(),
            storagePath = if (rawPath.isNotBlank()) rawPath else (inlineData ?: "firestore://${snapshot.id}"),
            mimeType = (data["mimeType"] as? String).orEmpty(),
            sizeBytes = (data["sizeBytes"] as? Number)?.toLong() ?: 0L,
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToAsset(snapshot: DocumentSnapshot): Asset? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return Asset(
            id = snapshot.id,
            patrimonyCode = (data["patrimonyCode"] as? String).orEmpty(),
            identification = (data["identification"] as? String).orEmpty(),
            type = AssetType.fromApi(data["assetType"] as? String),
            manufacturer = (data["manufacturer"] as? String).orEmpty(),
            model = (data["model"] as? String).orEmpty(),
            serialNumber = (data["serialNumber"] as? String)?.takeIf { it.isNotBlank() },
            sector = (data["sector"] as? String).orEmpty(),
            location = (data["location"] as? String).orEmpty(),
            ipAddress = (data["ipAddress"] as? String).orEmpty(),
            responsibleName = (data["responsibleName"] as? String).orEmpty(),
            specsSummary = (data["specsSummary"] as? String).orEmpty(),
            conditionState = AssetCondition.fromApi(data["conditionState"] as? String),
            status = AssetStatus.fromApi(data["status"] as? String),
            warrantyUntil = (data["warrantyUntil"] as? String)?.takeIf { it.isNotBlank() },
            notes = (data["notes"] as? String).orEmpty(),
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToMaintenance(snapshot: DocumentSnapshot): MaintenanceRecord? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return MaintenanceRecord(
            id = snapshot.id,
            assetId = (data["assetId"] as? String).orEmpty(),
            assetPatrimony = (data["assetPatrimony"] as? String).orEmpty(),
            type = MaintenanceType.fromApi(data["maintenanceType"] as? String),
            description = (data["description"] as? String).orEmpty(),
            technicianId = (data["technicianId"] as? String).orEmpty(),
            technicianName = (data["technicianName"] as? String).orEmpty(),
            performedAt = FirestoreTime.formatEstimate(snapshot, "performedAt"),
            status = MaintenanceStatus.fromApi(data["status"] as? String),
            partsUsed = (data["partsUsed"] as? String).orEmpty(),
            observations = (data["observations"] as? String).orEmpty(),
            result = (data["result"] as? String).orEmpty()
        )
    }

    fun snapshotToChatRoom(snapshot: DocumentSnapshot): ChatRoom? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val created = FirestoreTime.formatEstimate(snapshot, "createdAt")
        val updated = FirestoreTime.formatEstimate(snapshot, "updatedAt").ifBlank { created }
        val lastAt = FirestoreTime.formatEstimate(snapshot, "lastMessageAt").ifBlank { updated }
        return ChatRoom(
            id = snapshot.id,
            channelType = ChatChannelType.fromApi(data["channelType"] as? String),
            title = (data["title"] as? String).orEmpty(),
            subtitle = (data["subtitle"] as? String).orEmpty(),
            sector = (data["sector"] as? String).orEmpty(),
            createdBy = (data["ownerUid"] as? String).orEmpty(),
            createdByName = (data["createdByName"] as? String).orEmpty(),
            assignedStaffId = (data["assignedStaffId"] as? String)?.takeIf { it.isNotBlank() },
            assignedStaffName = (data["assignedStaffName"] as? String)?.takeIf { it.isNotBlank() },
            status = ChatRoomStatus.fromApi(data["status"] as? String),
            lastMessagePreview = (data["lastMessagePreview"] as? String).orEmpty(),
            lastMessageSender = (data["lastMessageSender"] as? String).orEmpty(),
            lastMessageAt = lastAt,
            messageCount = (data["messageCount"] as? Number)?.toInt() ?: 0,
            createdAt = created,
            updatedAt = updated
        )
    }

    fun snapshotToChatMessage(snapshot: DocumentSnapshot): ChatMessage? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return ChatMessage(
            id = snapshot.id,
            roomId = (data["roomId"] as? String).orEmpty(),
            senderId = (data["senderUid"] as? String).orEmpty(),
            senderName = (data["senderName"] as? String).orEmpty(),
            senderRole = UserRole.fromApi(data["senderRole"] as? String),
            content = (data["body"] as? String).orEmpty(),
            isInternal = (data["internalNote"] as? Boolean) == true,
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToNotification(snapshot: DocumentSnapshot): AppNotification? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return AppNotification(
            id = snapshot.id,
            userId = (data["userId"] as? String).orEmpty(),
            title = (data["title"] as? String).orEmpty(),
            message = (data["message"] as? String).orEmpty(),
            eventType = (data["eventType"] as? String).orEmpty(),
            referenceId = (data["referenceId"] as? String)?.takeIf { it.isNotBlank() },
            isRead = (data["read"] as? Boolean) == true,
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToUserDevice(snapshot: DocumentSnapshot): UserDevice? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return UserDevice(
            id = snapshot.id,
            userId = (data["userId"] as? String).orEmpty(),
            installationUuid = (data["installationUuid"] as? String).orEmpty(),
            manufacturer = (data["manufacturer"] as? String).orEmpty(),
            model = (data["model"] as? String).orEmpty(),
            androidVersion = (data["androidVersion"] as? String).orEmpty(),
            apiLevel = (data["apiLevel"] as? Number)?.toInt() ?: 0,
            appVersion = (data["appVersion"] as? String).orEmpty(),
            isRevoked = (data["revoked"] as? Boolean) == true,
            firstRegisteredAt = FirestoreTime.formatEstimate(snapshot, "firstRegisteredAt"),
            lastSeenAt = FirestoreTime.formatEstimate(snapshot, "lastSeenAt")
        )
    }

    fun snapshotToAuditLog(snapshot: DocumentSnapshot): AuditLog? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return AuditLog(
            id = snapshot.id,
            actorId = (data["actorId"] as? String)?.takeIf { it.isNotBlank() },
            actorEmail = (data["actorEmail"] as? String).orEmpty(),
            action = (data["action"] as? String).orEmpty(),
            entityType = (data["entityType"] as? String).orEmpty(),
            entityId = (data["entityId"] as? String)?.takeIf { it.isNotBlank() },
            details = (data["details"] as? String).orEmpty(),
            createdAt = FirestoreTime.formatEstimate(snapshot, "createdAt")
        )
    }

    fun snapshotToSector(snapshot: DocumentSnapshot): SectorOption? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val name = (data["name"] as? String)?.trim().orEmpty()
        if (name.isBlank()) return null
        return SectorOption(
            id = snapshot.id,
            name = name,
            isActive = (data["active"] as? Boolean) ?: true
        )
    }

    fun snapshotToRankCatalog(snapshot: DocumentSnapshot): RankCatalogItem? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        val code = (data["code"] as? String)?.trim().orEmpty()
        if (code.isBlank()) return null
        val fallback = MilitaryRank.fromApi(code)
        return RankCatalogItem(
            code = code,
            label = (data["label"] as? String)?.takeIf { it.isNotBlank() } ?: fallback.fullName,
            shortTitle = (data["shortTitle"] as? String)?.takeIf { it.isNotBlank() } ?: fallback.shortTitle,
            category = (data["category"] as? String)?.takeIf { it.isNotBlank() } ?: fallback.group,
            rankLevel = (data["rankLevel"] as? Number)?.toInt() ?: fallback.level,
            isCommandPriority = (data["commandPriority"] as? Boolean) ?: fallback.isCommandPriority,
            isActive = (data["active"] as? Boolean) ?: true
        )
    }

    fun snapshotToAppRelease(snapshot: DocumentSnapshot): AppRelease? {
        if (!snapshot.exists()) return null
        val data = snapshot.data ?: return null
        return AppRelease(
            id = snapshot.id,
            versionCode = (data["versionCode"] as? Number)?.toInt() ?: 0,
            versionName = (data["versionName"] as? String).orEmpty(),
            downloadUrl = (data["downloadUrl"] as? String).orEmpty(),
            releaseNotes = (data["releaseNotes"] as? String).orEmpty(),
            isMandatory = (data["mandatory"] as? Boolean) == true,
            isPublished = (data["published"] as? Boolean) ?: true,
            sha256Checksum = (data["sha256Checksum"] as? String)?.takeIf { it.isNotBlank() },
            publishedAt = FirestoreTime.formatEstimate(snapshot, "publishedAt")
        )
    }
}
