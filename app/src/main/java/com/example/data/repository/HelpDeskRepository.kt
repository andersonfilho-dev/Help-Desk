package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.R
import com.example.core.firebase.FirestoreErrorHandler
import com.example.core.firebase.OperationType
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.remote.FirestoreMappers
import com.example.data.remote.FirestoreTime
import com.example.data.remote.MigratedProfileDto
import com.example.domain.model.AccountStatus
import com.example.domain.model.AppNotification
import com.example.domain.model.AppRelease
import com.example.domain.model.AppUpdatePolicy
import com.example.domain.model.Asset
import com.example.domain.model.AssetCondition
import com.example.domain.model.AssetStatus
import com.example.domain.model.AssetType
import com.example.domain.model.AuditLog
import com.example.domain.model.AuthSession
import com.example.domain.model.ChatChannelType
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRoom
import com.example.domain.model.ChatRoomStatus
import com.example.domain.model.DashboardMetrics
import com.example.domain.model.DeviceMetadata
import com.example.domain.model.EmploymentBond
import com.example.domain.model.InstitutionalSector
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
import com.example.domain.policy.RbacPolicy
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.example.core.network.RealtimeStatus
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>()
    data class Error(val message: String, val isSessionExpired: Boolean = false) : AppResult<Nothing>()
}

sealed interface ResolvedGoogleAccount {
    data class ProfileReady(val session: AuthSession, val profile: UserProfile) : ResolvedGoogleAccount
    data class NeedsOnboarding(
        val uid: String,
        val email: String,
        val suggestedName: String
    ) : ResolvedGoogleAccount
}

class HelpDeskRepository(
    private val context: Context,
    private val sessionStore: SecureSessionStore,
    private val deviceProvider: DeviceIdentifierProvider,
    private val authProvider: () -> FirebaseAuth = { Firebase.auth },
    private val firestoreProvider: () -> FirebaseFirestore = {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }
) {
    private val auth: FirebaseAuth by lazy { authProvider() }
    private val db: FirebaseFirestore by lazy { firestoreProvider() }

    private val allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf")
    private val maxInlineBytes = 550 * 1024 // < 1 MB limit after Base64 encoding

    private val _realtimeSyncHealth = MutableStateFlow(RealtimeStatus.CONNECTING)
    val realtimeSyncHealth: StateFlow<RealtimeStatus> = _realtimeSyncHealth.asStateFlow()

    private fun updateSyncHealth(
        isFromCache: Boolean,
        hasPendingWrites: Boolean,
        hasError: Boolean
    ) {
        _realtimeSyncHealth.value = when {
            hasError -> RealtimeStatus.ERROR
            hasPendingWrites -> RealtimeStatus.CONNECTING
            isFromCache -> RealtimeStatus.CONNECTING
            else -> RealtimeStatus.CONNECTED
        }
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Usuário não autenticado no Firebase.")

    private fun requireEmail(): String =
        auth.currentUser?.email?.trim()?.lowercase(Locale.US)
            ?: throw IllegalStateException("E-mail Google não disponível na sessão atual.")

    private fun isStaffRole(role: UserRole): Boolean =
        role in setOf(UserRole.TECNICO, UserRole.CONSULTA, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)

    private fun isAdminRole(role: UserRole): Boolean =
        role == UserRole.ADMINISTRADOR || role == UserRole.SUPERADMIN

    suspend fun getDeviceMetadata(): DeviceMetadata = deviceProvider.collectMetadata()

    suspend fun setRememberUser(enabled: Boolean) {
        sessionStore.setRememberUser(enabled)
    }

    fun currentFirebaseUser(): FirebaseUser? = auth.currentUser

    suspend fun buildAuthSession(user: FirebaseUser): AuthSession {
        val tokenResult = runCatching { user.getIdToken(false).await() }.getOrNull()
        val nowSec = System.currentTimeMillis() / 1000L
        val expSec = (tokenResult?.expirationTimestamp ?: ((nowSec + 3600L) * 1000L)) / 1000L
        return AuthSession(
            accessToken = tokenResult?.token.orEmpty().ifBlank { user.uid },
            refreshToken = user.uid,
            userId = user.uid,
            email = user.email?.trim()?.lowercase(Locale.US).orEmpty(),
            expiresAtEpochSec = expSec
        )
    }

    suspend fun resolveOrClaimSignedInUser(
        firebaseUser: FirebaseUser,
        rememberUser: Boolean? = null
    ): AppResult<ResolvedGoogleAccount> = withContext(Dispatchers.IO) {
        val uid = firebaseUser.uid
        val email = firebaseUser.email?.trim()?.lowercase(Locale.US).orEmpty()
        if (email.isBlank()) {
            return@withContext AppResult.Error("Sua conta Google não informou um endereço de e-mail válido.")
        }

        val rememberOverride = rememberUser
        val session = buildAuthSession(firebaseUser)
        sessionStore.saveSession(session, rememberUserOverride = rememberOverride)

        val profileSnap = try {
            db.collection("profiles").document(uid).get().await()
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "profiles/$uid", auth)
            return@withContext AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.GET))
        }

        val existing = FirestoreMappers.snapshotToProfile(profileSnap)
        if (existing != null) {
            ensureRoleRegistryConsistent(uid, existing)
            claimLegacyOwnershipIfNeeded(uid, email)
            sessionStore.saveCachedProfile(existing, rememberUserOverride = rememberOverride)
            registerCurrentDevice(uid)
            return@withContext AppResult.Success(ResolvedGoogleAccount.ProfileReady(session, existing))
        }

        // Verifica se existe pré-migração vinda do Supabase pelo SHA-256 do e-mail
        val emailHash = FirestoreTime.emailSha256Hex(email)
        val migratedSnap = runCatching {
            db.collection("migrated_profiles").document(emailHash).get().await()
        }.getOrNull()
        val migrated = migratedSnap?.let { FirestoreMappers.snapshotToMigratedProfile(it) }
        if (migrated != null && !migrated.claimed && firebaseUser.isEmailVerified) {
            val claimRes = claimMigratedProfileTransaction(uid, email, emailHash, migrated)
            if (claimRes is AppResult.Success) {
                val claimedProfile = claimRes.data
                ensureRoleRegistryConsistent(uid, claimedProfile)
                claimLegacyOwnershipIfNeeded(uid, email)
                sessionStore.saveCachedProfile(claimedProfile, rememberUserOverride = rememberOverride)
                registerCurrentDevice(uid)
                return@withContext AppResult.Success(ResolvedGoogleAccount.ProfileReady(session, claimedProfile))
            }
        }

        AppResult.Success(
            ResolvedGoogleAccount.NeedsOnboarding(
                uid = uid,
                email = email,
                suggestedName = firebaseUser.displayName?.trim().orEmpty()
            )
        )
    }

    private suspend fun claimMigratedProfileTransaction(
        uid: String,
        email: String,
        emailHash: String,
        migrated: MigratedProfileDto
    ): AppResult<UserProfile> = try {
        val rank = MilitaryRank.fromApi(migrated.rankCode)
        val bond = EmploymentBond.fromApi(migrated.bondType, rank)
        val parsedRole = UserRole.fromApi(migrated.role)
        val parsedStatus = AccountStatus.fromApi(migrated.status)

        val profileData = mutableMapOf<String, Any?>(
            "fullName" to migrated.fullName.ifBlank { email.substringBefore("@") },
            "warName" to migrated.warName,
            "email" to email,
            "bondType" to bond.apiValue,
            "rankCode" to rank.code,
            "sector" to migrated.sector.ifBlank { InstitutionalSector.OUTRO.label },
            "role" to parsedRole.apiValue,
            "status" to parsedStatus.apiValue,
            "legacyUserId" to migrated.legacyUserId.takeIf { it.isNotBlank() },
            "migratedEmailHash" to emailHash,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        val batch = db.batch()
        batch.set(db.collection("profiles").document(uid), profileData)
        batch.update(
            db.collection("migrated_profiles").document(emailHash),
            mapOf(
                "claimed" to true,
                "claimedByUid" to uid,
                "claimedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()

        val fresh = db.collection("profiles").document(uid).get().await()
        val domain = FirestoreMappers.snapshotToProfile(fresh)
            ?: migrated.toUserProfile(uid)
        AppResult.Success(domain)
    } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "profiles/$uid", auth)
        AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
    }

    private suspend fun ensureRoleRegistryConsistent(uid: String, profile: UserProfile) {
        if (profile.status != AccountStatus.APROVADO) return
        if (isStaffRole(profile.role)) {
            runCatching {
                db.collection("staff").document(uid).set(
                    mapOf(
                        "userId" to uid,
                        "role" to profile.role.apiValue,
                        "operational" to (profile.role != UserRole.CONSULTA),
                        "grantedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
        if (isAdminRole(profile.role)) {
            runCatching {
                db.collection("admins").document(uid).set(
                    mapOf(
                        "userId" to uid,
                        "role" to profile.role.apiValue,
                        "grantedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    private suspend fun claimLegacyOwnershipIfNeeded(uid: String, email: String) {
        runCatching {
            val ticketsSnap = db.collection("tickets")
                .whereEqualTo("requesterEmail", email)
                .get()
                .await()
            if (!ticketsSnap.isEmpty) {
                val batch = db.batch()
                var changed = 0
                ticketsSnap.documents.forEach { doc ->
                    if (doc.getString("requesterId") != uid) {
                        batch.update(doc.reference, mapOf("requesterId" to uid, "updatedAt" to FieldValue.serverTimestamp()))
                        changed++
                    }
                }
                if (changed > 0) batch.commit().await()
            }
        }
        runCatching {
            val roomsSnap = db.collection("chat_rooms")
                .whereEqualTo("ownerEmail", email)
                .whereIn("channelType", listOf(ChatChannelType.SUPPORT_DESK.apiValue, ChatChannelType.TICKET.apiValue))
                .get()
                .await()
            if (!roomsSnap.isEmpty) {
                val batch = db.batch()
                var changed = 0
                roomsSnap.documents.forEach { doc ->
                    val members = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    if (doc.getString("ownerUid") != uid || uid !in members) {
                        val updatedMembers = (members + uid).distinct().take(20)
                        batch.update(
                            doc.reference,
                            mapOf(
                                "ownerUid" to uid,
                                "memberUids" to updatedMembers,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        changed++
                    }
                }
                if (changed > 0) batch.commit().await()
            }
        }
        runCatching {
            val notifSnap = db.collection("notifications")
                .whereEqualTo("userEmail", email)
                .get()
                .await()
            if (!notifSnap.isEmpty) {
                val batch = db.batch()
                var changed = 0
                notifSnap.documents.forEach { doc ->
                    if (doc.getString("userId") != uid) {
                        batch.update(doc.reference, mapOf("userId" to uid, "updatedAt" to FieldValue.serverTimestamp()))
                        changed++
                    }
                }
                if (changed > 0) batch.commit().await()
            }
        }
    }

    suspend fun completeGoogleOnboarding(
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String,
        sector: String,
        rememberUser: Boolean = true
    ): AppResult<Pair<AuthSession, UserProfile>> = withContext(Dispatchers.IO) {
        val user = auth.currentUser
            ?: return@withContext AppResult.Error("Sessão Google não encontrada. Faça login novamente.")
        val uid = user.uid
        val email = user.email?.trim()?.lowercase(Locale.US)
            ?: return@withContext AppResult.Error("E-mail da conta Google inválido.")

        val cleanName = fullName.trim()
        val cleanWar = warName.trim()
        val cleanSector = sector.trim().ifBlank { InstitutionalSector.OUTRO.label }
        val effectiveRank = if (bond == EmploymentBond.MILITAR) rank else MilitaryRank.defaultForBond(bond)

        val isBootstrapAdmin = email == BOOTSTRAP_SUPERADMIN_EMAIL && user.isEmailVerified
        val initialRole = if (isBootstrapAdmin) UserRole.SUPERADMIN else UserRole.USUARIO
        val initialStatus = if (isBootstrapAdmin) AccountStatus.APROVADO else AccountStatus.PENDENTE

        val profileData = mutableMapOf<String, Any?>(
            "fullName" to cleanName,
            "warName" to cleanWar,
            "email" to email,
            "bondType" to bond.apiValue,
            "rankCode" to effectiveRank.code,
            "sector" to cleanSector,
            "role" to initialRole.apiValue,
            "status" to initialStatus.apiValue,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            db.collection("profiles").document(uid).set(profileData).await()
            val profileSnap = db.collection("profiles").document(uid).get().await()
            val created = FirestoreMappers.snapshotToProfile(profileSnap)
                ?: UserProfile(
                    id = uid,
                    fullName = cleanName,
                    email = email,
                    sector = cleanSector,
                    role = initialRole,
                    status = initialStatus,
                    bond = bond,
                    rank = effectiveRank,
                    warName = cleanWar
                )
            ensureRoleRegistryConsistent(uid, created)
            val session = buildAuthSession(user)
            sessionStore.saveSession(session, rememberUserOverride = rememberUser)
            sessionStore.saveCachedProfile(created, rememberUserOverride = rememberUser)
            registerCurrentDevice(uid)
            AppResult.Success(session to created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "profiles/$uid", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    suspend fun clearDevicePushOnSignOut() = withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid
        val meta = runCatching { deviceProvider.collectMetadata() }.getOrNull()
        if (!uid.isNullOrBlank() && meta != null) {
            val docId = "${uid}_${meta.installationUuid}"
            runCatching {
                db.collection("user_devices").document(docId).set(
                    mapOf(
                        "fcmToken" to FieldValue.delete(),
                        "lastSeenAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            }
        }
        sessionStore.clearSession()
    }

    suspend fun registerCurrentDevice(uid: String = requireUserId()): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val meta = deviceProvider.collectMetadata()
            val fcmToken = sessionStore.readFcmToken()
            upsertUserDeviceInternal(uid, meta, fcmToken)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "user_devices", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    suspend fun registerFcmDeviceToken(uid: String, fcmToken: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = fcmToken.trim()
        if (cleanToken.isBlank() || uid.isBlank()) return@withContext AppResult.Success(Unit)
        try {
            val meta = deviceProvider.collectMetadata()
            upsertUserDeviceInternal(uid, meta, cleanToken)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "user_devices", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    private suspend fun upsertUserDeviceInternal(uid: String, meta: DeviceMetadata, fcmToken: String?) {
        val docId = "${uid}_${meta.installationUuid}"
        val ref = db.collection("user_devices").document(docId)
        val existingSnap = runCatching { ref.get().await() }.getOrNull()
        if (existingSnap != null && existingSnap.exists()) {
            val patch = mutableMapOf<String, Any?>(
                "manufacturer" to meta.manufacturer,
                "model" to meta.model,
                "androidVersion" to meta.androidVersion,
                "apiLevel" to meta.apiLevel,
                "appVersion" to meta.appVersion,
                "fcmToken" to fcmToken?.takeIf { it.isNotBlank() },
                "lastSeenAt" to FieldValue.serverTimestamp()
            ).toFirestoreFields()
            ref.update(patch).await()
        } else {
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "installationUuid" to meta.installationUuid,
                "manufacturer" to meta.manufacturer,
                "model" to meta.model,
                "androidVersion" to meta.androidVersion,
                "apiLevel" to meta.apiLevel,
                "appVersion" to meta.appVersion,
                "fcmToken" to fcmToken?.takeIf { it.isNotBlank() },
                "revoked" to false,
                "firstRegisteredAt" to FieldValue.serverTimestamp(),
                "lastSeenAt" to FieldValue.serverTimestamp()
            ).toFirestoreFields()
            ref.set(payload).await()
        }
    }

    suspend fun fetchOwnProfile(uid: String = requireUserId()): AppResult<UserProfile> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("profiles").document(uid).get().await()
            val profile = FirestoreMappers.snapshotToProfile(snap)
                ?: return@withContext AppResult.Error("Perfil não encontrado. Conclua seu cadastro.")
            AppResult.Success(profile)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "profiles/$uid", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.GET))
        }
    }

    // --- REALTIME OBSERVERS ---
    fun observeOwnProfile(uid: String): Flow<UserProfile?> = callbackFlow {
        val reg = db.collection("profiles").document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) {
                    updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                    FirestoreErrorHandler.handleFirestoreError(error, OperationType.GET, "profiles/$uid", auth)
                    close(error)
                    return@addSnapshotListener
                }
                if (snap != null && snap.exists()) {
                    updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
                    trySend(FirestoreMappers.snapshotToProfile(snap))
                }
            }
        awaitClose { reg.remove() }
    }

    fun observeTickets(profile: UserProfile): Flow<List<Ticket>> = callbackFlow {
        val query: Query = if (RbacPolicy.canViewAllTickets(profile)) {
            db.collection("tickets")
        } else {
            db.collection("tickets").whereEqualTo("requesterId", profile.id)
        }
        val reg = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "tickets", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty().mapNotNull { FirestoreMappers.snapshotToTicket(it) }
            trySend(TicketQueueSorter.sortByHierarchyAndPriority(list))
        }
        awaitClose { reg.remove() }
    }

    fun observeAssets(): Flow<List<Asset>> = callbackFlow {
        val reg = db.collection("assets").addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "assets", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToAsset(it) }
                .sortedBy { (it.patrimonyCode.ifBlank { it.identification }).lowercase(Locale.US) }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeMaintenanceRecords(): Flow<List<MaintenanceRecord>> = callbackFlow {
        val reg = db.collection("maintenance_records").addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "maintenance_records", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToMaintenance(it) }
                .sortedByDescending { it.performedAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> = callbackFlow {
        val reg = db.collection("notifications")
            .whereEqualTo("userId", userId)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) {
                    updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                    FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "notifications", auth)
                    close(error)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
                }
                val list = snap?.documents.orEmpty()
                    .mapNotNull { FirestoreMappers.snapshotToNotification(it) }
                    .sortedByDescending { it.createdAt }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeChatRooms(profile: UserProfile): Flow<List<ChatRoom>> = callbackFlow {
        val query: Query = if (RbacPolicy.canViewAllTickets(profile)) {
            db.collection("chat_rooms")
        } else {
            db.collection("chat_rooms").whereArrayContains("memberUids", profile.id)
        }
        val reg = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "chat_rooms", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToChatRoom(it) }
                .sortedByDescending { it.lastMessageAt.ifBlank { it.updatedAt } }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeChatMessages(roomId: String, profile: UserProfile): Flow<List<ChatMessage>> = callbackFlow {
        val base = db.collection("chat_rooms").document(roomId).collection("messages")
        val query: Query = if (RbacPolicy.canViewAllTickets(profile)) {
            base
        } else {
            base.whereArrayContains("memberUids", profile.id)
        }
        val reg = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "chat_rooms/$roomId/messages", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToChatMessage(it) }
                .filter { !it.isInternal || RbacPolicy.canAttendTickets(profile) }
                .sortedBy { it.createdAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeTicketComments(ticketId: String, profile: UserProfile): Flow<List<TicketComment>> = callbackFlow {
        val base = db.collection("tickets").document(ticketId).collection("comments")
        val query: Query = if (RbacPolicy.canViewAllTickets(profile)) {
            base
        } else {
            base.whereEqualTo("internal", false)
        }
        val reg = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "tickets/$ticketId/comments", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToTicketComment(it) }
                .sortedBy { it.createdAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeAllProfiles(): Flow<List<UserProfile>> = callbackFlow {
        val reg = db.collection("profiles").addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "profiles", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToProfile(it) }
                .sortedByDescending { it.createdAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeDevices(profile: UserProfile): Flow<List<UserDevice>> = callbackFlow {
        val query: Query = if (RbacPolicy.canAccessAdminPanel(profile)) {
            db.collection("user_devices")
        } else {
            db.collection("user_devices").whereEqualTo("userId", profile.id)
        }
        val reg = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "user_devices", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToUserDevice(it) }
                .sortedByDescending { it.lastSeenAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeAuditLogs(): Flow<List<AuditLog>> = callbackFlow {
        val reg = db.collection("audit_logs").addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "audit_logs", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToAuditLog(it) }
                .sortedByDescending { it.createdAt }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeAppReleases(): Flow<List<AppRelease>> = callbackFlow {
        val reg = db.collection("app_releases").addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) {
                updateSyncHealth(isFromCache = false, hasPendingWrites = false, hasError = true)
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "app_releases", auth)
                close(error)
                return@addSnapshotListener
            }
            if (snap != null) {
                updateSyncHealth(snap.metadata.isFromCache, snap.metadata.hasPendingWrites(), false)
            }
            val list = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToAppRelease(it) }
                .sortedByDescending { it.versionCode }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeSectorsCatalog(): Flow<List<SectorOption>> = callbackFlow {
        val fallback = InstitutionalSector.entries.map {
            SectorOption(id = it.name, name = it.label, isActive = true)
        }
        val reg = db.collection("sectors").addSnapshotListener { snap, error ->
            if (error != null) {
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "sectors", auth)
                close(error)
                return@addSnapshotListener
            }
            val items = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToSector(it) }
                .sortedBy { it.name.lowercase(Locale.US) }
            trySend(if (items.isNotEmpty()) items else fallback)
        }
        awaitClose { reg.remove() }
    }

    fun observeRanksCatalog(): Flow<List<RankCatalogItem>> = callbackFlow {
        val fallback = MilitaryRank.entries.map {
            RankCatalogItem(
                code = it.code,
                label = it.fullName,
                shortTitle = it.shortTitle,
                category = it.group,
                rankLevel = it.level,
                isCommandPriority = it.isCommandPriority,
                isActive = true
            )
        }
        val reg = db.collection("military_ranks").addSnapshotListener { snap, error ->
            if (error != null) {
                FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "military_ranks", auth)
                close(error)
                return@addSnapshotListener
            }
            val items = snap?.documents.orEmpty()
                .mapNotNull { FirestoreMappers.snapshotToRankCatalog(it) }
                .sortedByDescending { it.rankLevel }
            trySend(if (items.isNotEmpty()) items else fallback)
        }
        awaitClose { reg.remove() }
    }

    // --- CATALOGS ---
    suspend fun fetchSectorsCatalog(): List<SectorOption> = withContext(Dispatchers.IO) {
        val fallback = InstitutionalSector.entries.map {
            SectorOption(id = it.name, name = it.label, isActive = true)
        }
        runCatching {
            val snap = db.collection("sectors").get().await()
            val items = snap.documents.mapNotNull { FirestoreMappers.snapshotToSector(it) }
                .sortedBy { it.name.lowercase(Locale.US) }
            if (items.isNotEmpty()) items else fallback
        }.getOrDefault(fallback)
    }

    suspend fun fetchRanksCatalog(): List<RankCatalogItem> = withContext(Dispatchers.IO) {
        val fallback = MilitaryRank.entries.map {
            RankCatalogItem(
                code = it.code,
                label = it.fullName,
                shortTitle = it.shortTitle,
                category = it.group,
                rankLevel = it.level,
                isCommandPriority = it.isCommandPriority,
                isActive = true
            )
        }
        runCatching {
            val snap = db.collection("military_ranks").get().await()
            val items = snap.documents.mapNotNull { FirestoreMappers.snapshotToRankCatalog(it) }
                .sortedByDescending { it.rankLevel }
            if (items.isNotEmpty()) items else fallback
        }.getOrDefault(fallback)
    }

    // --- DEVICES ---
    suspend fun fetchDevices(profile: UserProfile): AppResult<List<UserDevice>> = withContext(Dispatchers.IO) {
        try {
            val snap = if (RbacPolicy.canAccessAdminPanel(profile)) {
                db.collection("user_devices").get().await()
            } else {
                db.collection("user_devices").whereEqualTo("userId", profile.id).get().await()
            }
            AppResult.Success(snap.documents.mapNotNull { FirestoreMappers.snapshotToUserDevice(it) })
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "user_devices", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun revokeOwnDevice(deviceId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            db.collection("user_devices").document(deviceId).update(
                mapOf(
                    "revoked" to true,
                    "fcmToken" to FieldValue.delete(),
                    "lastSeenAt" to FieldValue.serverTimestamp()
                )
            ).await()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "user_devices/$deviceId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    // --- TICKETS ---
    suspend fun fetchTickets(profile: UserProfile): AppResult<List<Ticket>> = withContext(Dispatchers.IO) {
        try {
            val snap = if (RbacPolicy.canViewAllTickets(profile)) {
                db.collection("tickets").get().await()
            } else {
                db.collection("tickets").whereEqualTo("requesterId", profile.id).get().await()
            }
            val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToTicket(it) }
            AppResult.Success(TicketQueueSorter.sortByHierarchyAndPriority(list))
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "tickets", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun fetchTicketById(ticketId: String): AppResult<Ticket?> = withContext(Dispatchers.IO) {
        val cleanId = ticketId.trim()
        if (cleanId.isBlank()) return@withContext AppResult.Success(null)
        try {
            val snap = db.collection("tickets").document(cleanId).get().await()
            AppResult.Success(FirestoreMappers.snapshotToTicket(snap))
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "tickets/$cleanId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.GET))
        }
    }

    suspend fun createTicket(
        profile: UserProfile,
        title: String,
        description: String,
        category: TicketCategory,
        priority: TicketPriority,
        sector: String,
        location: String,
        asset: Asset?,
        clientProtocol: String? = null
    ): AppResult<Ticket> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada. Faça login novamente.", isSessionExpired = true)

        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        val cleanSector = sector.trim()
        val cleanLocation = location.trim()
        if (cleanTitle.length < 4) return@withContext AppResult.Error("Informe um título objetivo com pelo menos 4 caracteres.")
        if (cleanDesc.length < 8) return@withContext AppResult.Error("Descreva o problema com pelo menos 8 caracteres.")
        if (cleanSector.isBlank()) return@withContext AppResult.Error("Selecione o setor solicitante.")
        if (cleanLocation.isBlank()) return@withContext AppResult.Error("Informe a localização do atendimento antes de enviar.")

        val effectivePriority = if (profile.rank.isCommandPriority && priority in setOf(TicketPriority.BAIXA, TicketPriority.MEDIA)) {
            TicketPriority.ALTA
        } else {
            priority
        }
        val protocol = clientProtocol?.trim()?.takeIf { it.isNotBlank() } ?: run {
            val yearStr = SimpleDateFormat("yyyy", Locale.US).format(Date())
            val uniqueSuffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
            "STI-$yearStr-$uniqueSuffix"
        }
        val queueScore = TicketQueueSorter.computeQueueScore(profile.rank, effectivePriority)
        val ticketRef = db.collection("tickets").document()
        val payload = mutableMapOf<String, Any?>(
            "protocol" to protocol,
            "requesterId" to uid,
            "requesterEmail" to profile.email,
            "requesterName" to profile.displayName,
            "requesterRankCode" to profile.rank.code,
            "requesterRankLevel" to profile.rank.level,
            "sector" to cleanSector,
            "location" to cleanLocation,
            "title" to cleanTitle,
            "description" to cleanDesc,
            "category" to category.apiValue,
            "priority" to effectivePriority.apiValue,
            "assetId" to asset?.id,
            "assetLabel" to asset?.let {
                listOfNotNull(it.patrimonyCode.takeIf { p -> p.isNotBlank() }, it.identification).joinToString(" — ")
            },
            "status" to TicketStatus.ABERTO.apiValue,
            "queueScore" to queueScore,
            "openedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            ticketRef.set(payload).await()
            val histRef = ticketRef.collection("history").document()
            runCatching {
                histRef.set(
                    mapOf(
                        "ticketId" to ticketRef.id,
                        "requesterId" to uid,
                        "actorId" to uid,
                        "actorName" to profile.displayName,
                        "action" to "Chamado aberto",
                        "newValue" to TicketStatus.ABERTO.label,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val createdSnap = ticketRef.get().await()
            val created = FirestoreMappers.snapshotToTicket(createdSnap)
                ?: Ticket(
                    id = ticketRef.id,
                    protocol = protocol,
                    requesterId = uid,
                    requesterName = profile.displayName,
                    requesterRank = profile.rank,
                    requesterRankLevel = profile.rank.level,
                    sector = cleanSector,
                    location = cleanLocation,
                    title = cleanTitle,
                    description = cleanDesc,
                    category = category,
                    priority = effectivePriority,
                    assetId = asset?.id,
                    assetLabel = asset?.let {
                        listOfNotNull(it.patrimonyCode.takeIf { p -> p.isNotBlank() }, it.identification).joinToString(" — ")
                    },
                    status = TicketStatus.ABERTO,
                    openedAt = FirestoreTime.nowIsoUtc(),
                    queueScore = queueScore
                )
            notifyOperationalStaffOnNewTicket(created)
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "tickets", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    private suspend fun notifyOperationalStaffOnNewTicket(ticket: Ticket) {
        if (auth.currentUser == null) return
        // Staff can receive notifications when another staff member acts; for self-created ticket,
        // regular users are only allowed to notify themselves under strict notification create rules.
        // We emit a local confirmation notification so requester sees it in Alertas.
        runCatching {
            createNotificationInternal(
                userId = ticket.requesterId,
                userEmail = null,
                title = "Chamado ${ticket.protocol} registrado",
                message = "${ticket.title} foi encaminhado para a fila da STI.",
                eventType = "TICKET_CREATED",
                referenceId = ticket.id
            )
        }
    }

    suspend fun updateTicketStatus(
        profile: UserProfile,
        ticket: Ticket,
        newStatus: TicketStatus,
        solutionApplied: String? = null
    ): AppResult<Ticket> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        val ticketRef = db.collection("tickets").document(ticket.id)
        val patch = mutableMapOf<String, Any?>(
            "status" to newStatus.apiValue,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (!solutionApplied.isNullOrBlank()) {
            patch["solutionApplied"] = solutionApplied.trim()
        }
        if (newStatus == TicketStatus.RESOLVIDO || newStatus == TicketStatus.ENCERRADO) {
            patch["closedAt"] = FieldValue.serverTimestamp()
        } else if (newStatus == TicketStatus.ABERTO && !ticket.closedAt.isNullOrBlank()) {
            patch["closedAt"] = FieldValue.delete()
        }

        try {
            ticketRef.update(patch.toFirestoreFields()).await()
            runCatching {
                ticketRef.collection("history").document().set(
                    mapOf(
                        "ticketId" to ticket.id,
                        "requesterId" to ticket.requesterId,
                        "actorId" to uid,
                        "actorName" to profile.displayName,
                        "action" to "Status atualizado",
                        "previousValue" to ticket.status.label,
                        "newValue" to newStatus.label,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (ticket.requesterId != uid && RbacPolicy.canAttendTickets(profile)) {
                runCatching {
                    createNotificationInternal(
                        userId = ticket.requesterId,
                        userEmail = null,
                        title = "Chamado ${ticket.protocol}: ${newStatus.label}",
                        message = solutionApplied?.takeIf { it.isNotBlank() }
                            ?: "${profile.displayName} atualizou o status do chamado.",
                        eventType = "TICKET_STATUS_CHANGED",
                        referenceId = ticket.id
                    )
                }
            }
            val assignedTechId = ticket.assignedTechnicianId
            if (!assignedTechId.isNullOrBlank() &&
                assignedTechId != uid &&
                assignedTechId != ticket.requesterId &&
                RbacPolicy.canAttendTickets(profile)
            ) {
                runCatching {
                    createNotificationInternal(
                        userId = assignedTechId,
                        userEmail = null,
                        title = "Chamado ${ticket.protocol}: ${newStatus.label}",
                        message = "${profile.displayName} atualizou o status de um chamado atribuído a você.",
                        eventType = "TICKET_STATUS_CHANGED",
                        referenceId = ticket.id
                    )
                }
            }
            val updated = FirestoreMappers.snapshotToTicket(ticketRef.get().await())
                ?: ticket.copy(status = newStatus, solutionApplied = solutionApplied ?: ticket.solutionApplied)
            AppResult.Success(updated)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "tickets/${ticket.id}", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun assignTechnician(
        actor: UserProfile,
        ticket: Ticket,
        technicianId: String,
        technicianName: String
    ): AppResult<Ticket> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        val nextStatus = if (ticket.status == TicketStatus.ABERTO || ticket.status == TicketStatus.AGUARDANDO_ATENDIMENTO) {
            TicketStatus.EM_ANDAMENTO
        } else {
            ticket.status
        }
        val ticketRef = db.collection("tickets").document(ticket.id)
        try {
            ticketRef.update(
                mapOf(
                    "assignedTechnicianId" to technicianId,
                    "assignedTechnicianName" to technicianName,
                    "status" to nextStatus.apiValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                ticketRef.collection("history").document().set(
                    mapOf(
                        "ticketId" to ticket.id,
                        "requesterId" to ticket.requesterId,
                        "actorId" to uid,
                        "actorName" to actor.displayName,
                        "action" to "Técnico atribuído",
                        "previousValue" to (ticket.assignedTechnicianName ?: "Não atribuído"),
                        "newValue" to technicianName,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (ticket.requesterId != uid) {
                runCatching {
                    createNotificationInternal(
                        userId = ticket.requesterId,
                        userEmail = null,
                        title = "Chamado ${ticket.protocol} atribuído",
                        message = "$technicianName assumiu o atendimento do seu chamado.",
                        eventType = "TICKET_ASSIGNED",
                        referenceId = ticket.id
                    )
                }
            }
            if (technicianId != uid && technicianId != ticket.requesterId) {
                runCatching {
                    createNotificationInternal(
                        userId = technicianId,
                        userEmail = null,
                        title = "Chamado ${ticket.protocol} atribuído a você",
                        message = "${actor.displayName} atribuiu: ${ticket.title}",
                        eventType = "TICKET_ASSIGNED",
                        referenceId = ticket.id
                    )
                }
            }
            val updated = FirestoreMappers.snapshotToTicket(ticketRef.get().await())
                ?: ticket.copy(
                    assignedTechnicianId = technicianId,
                    assignedTechnicianName = technicianName,
                    status = nextStatus
                )
            AppResult.Success(updated)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "tickets/${ticket.id}", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun attachAssetToTicket(
        actor: UserProfile,
        ticket: Ticket,
        asset: Asset
    ): AppResult<Ticket> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        val label = listOfNotNull(
            asset.patrimonyCode.takeIf { it.isNotBlank() },
            asset.identification
        ).joinToString(" — ")
        val ticketRef = db.collection("tickets").document(ticket.id)
        try {
            ticketRef.update(
                mapOf(
                    "assetId" to asset.id,
                    "assetLabel" to label,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                ticketRef.collection("history").document().set(
                    mapOf(
                        "ticketId" to ticket.id,
                        "requesterId" to ticket.requesterId,
                        "actorId" to uid,
                        "actorName" to actor.displayName,
                        "action" to "Equipamento vinculado via QR",
                        "previousValue" to (ticket.assetLabel ?: "Não vinculado"),
                        "newValue" to label.take(200),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val updated = FirestoreMappers.snapshotToTicket(ticketRef.get().await())
                ?: ticket.copy(assetId = asset.id, assetLabel = label)
            AppResult.Success(updated)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "tickets/${ticket.id}", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun deleteTicket(ticketId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            db.collection("tickets").document(ticketId).delete().await()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "tickets/$ticketId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.DELETE))
        }
    }

    suspend fun fetchTicketComments(ticketId: String, profile: UserProfile): AppResult<List<TicketComment>> =
        withContext(Dispatchers.IO) {
            try {
                val base = db.collection("tickets").document(ticketId).collection("comments")
                val snap = if (RbacPolicy.canViewAllTickets(profile)) {
                    base.get().await()
                } else {
                    base.whereEqualTo("internal", false).get().await()
                }
                val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToTicketComment(it) }
                    .sortedBy { it.createdAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "tickets/$ticketId/comments", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun addTicketComment(
        profile: UserProfile,
        ticketId: String,
        ticketRequesterId: String,
        content: String,
        isInternal: Boolean
    ): AppResult<TicketComment> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) {
            return@withContext AppResult.Error("Digite uma mensagem para enviar.")
        }
        val ref = db.collection("tickets").document(ticketId).collection("comments").document()
        val payload = mapOf(
            "ticketId" to ticketId,
            "requesterId" to ticketRequesterId,
            "authorId" to uid,
            "authorName" to profile.displayName,
            "authorRole" to profile.role.apiValue,
            "content" to cleanContent.take(2000),
            "internal" to isInternal,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            ref.set(payload).await()
            if (!isInternal && ticketRequesterId != uid && RbacPolicy.canAttendTickets(profile)) {
                runCatching {
                    createNotificationInternal(
                        userId = ticketRequesterId,
                        userEmail = null,
                        title = "Nova resposta da STI no chamado",
                        message = "${profile.displayName}: ${cleanContent.take(200)}",
                        eventType = "TICKET_COMMENT",
                        referenceId = ticketId
                    )
                }
            }
            val snap = ref.get().await()
            val created = FirestoreMappers.snapshotToTicketComment(snap)
                ?: TicketComment(
                    id = ref.id,
                    ticketId = ticketId,
                    authorId = uid,
                    authorName = profile.displayName,
                    authorRole = profile.role,
                    content = cleanContent,
                    isInternal = isInternal,
                    createdAt = FirestoreTime.nowIsoUtc()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "tickets/$ticketId/comments", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    suspend fun fetchTicketHistory(ticketId: String, profile: UserProfile): AppResult<List<TicketHistoryEntry>> =
        withContext(Dispatchers.IO) {
            try {
                val base = db.collection("tickets").document(ticketId).collection("history")
                val snap = base.get().await()
                val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToTicketHistory(it) }
                    .sortedBy { it.createdAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "tickets/$ticketId/history", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun fetchTicketAttachments(ticketId: String, profile: UserProfile): AppResult<List<TicketAttachment>> =
        withContext(Dispatchers.IO) {
            try {
                val base = db.collection("tickets").document(ticketId).collection("attachments")
                val snap = base.get().await()
                val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToTicketAttachment(it) }
                    .sortedBy { it.createdAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "tickets/$ticketId/attachments", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun uploadTicketAttachment(
        profile: UserProfile,
        ticketId: String,
        ticketRequesterId: String,
        originalFileName: String,
        mimeType: String,
        bytes: ByteArray
    ): AppResult<TicketAttachment> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        if (mimeType !in allowedMimeTypes) {
            return@withContext AppResult.Error("Tipo de arquivo não permitido. Use JPG, PNG, WEBP ou PDF.")
        }
        if (bytes.isEmpty()) {
            return@withContext AppResult.Error("O arquivo selecionado está vazio.")
        }

        val (finalBytes, finalMime) = if (mimeType.startsWith("image/")) {
            compressImageForFirestore(bytes, mimeType)
        } else {
            bytes to mimeType
        }

        if (finalBytes.size > maxInlineBytes) {
            return@withContext AppResult.Error(
                "Arquivo excede o limite de 550 KB para armazenamento seguro no chamado."
            )
        }

        val encoded = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
        val dataUri = "data:$finalMime;base64,$encoded"
        val cleanName = originalFileName.ifBlank { "anexo" }.take(120)
        val ref = db.collection("tickets").document(ticketId).collection("attachments").document()

        val payload = mapOf(
            "ticketId" to ticketId,
            "requesterId" to ticketRequesterId,
            "uploadedBy" to uid,
            "fileName" to cleanName,
            "storagePath" to "inline://$ticketId/${ref.id}",
            "mimeType" to finalMime,
            "sizeBytes" to finalBytes.size.toLong(),
            "inlineBase64" to dataUri,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            ref.set(payload).await()
            val snap = ref.get().await()
            val created = FirestoreMappers.snapshotToTicketAttachment(snap)
                ?: TicketAttachment(
                    id = ref.id,
                    ticketId = ticketId,
                    uploadedBy = uid,
                    fileName = cleanName,
                    storagePath = dataUri,
                    mimeType = finalMime,
                    sizeBytes = finalBytes.size.toLong(),
                    createdAt = FirestoreTime.nowIsoUtc()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "tickets/$ticketId/attachments", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    private fun compressImageForFirestore(rawBytes: ByteArray, mimeType: String): Pair<ByteArray, String> {
        if (rawBytes.size <= maxInlineBytes) return rawBytes to mimeType
        val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes to mimeType
        val maxDim = 1280f
        val scale = minOf(maxDim / bitmap.width.coerceAtLeast(1), maxDim / bitmap.height.coerceAtLeast(1), 1f)
        val target = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        var quality = 82
        var outBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            target.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            outBytes = baos.toByteArray()
            quality -= 12
        } while (outBytes.size > maxInlineBytes && quality >= 30)
        return outBytes to "image/jpeg"
    }

    // --- ASSETS & MAINTENANCE ---
    suspend fun fetchAssets(): AppResult<List<Asset>> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("assets").get().await()
            val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToAsset(it) }
                .sortedBy { (it.patrimonyCode.ifBlank { it.identification }).lowercase(Locale.US) }
            AppResult.Success(list)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "assets", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun createAsset(
        patrimonyCode: String,
        identification: String,
        type: AssetType,
        manufacturer: String,
        model: String,
        serialNumber: String?,
        sector: String,
        location: String,
        ipAddress: String,
        responsibleName: String,
        specsSummary: String,
        condition: AssetCondition,
        status: AssetStatus,
        warrantyUntil: String?,
        notes: String
    ): AppResult<Asset> = withContext(Dispatchers.IO) {
        val cleanPatrimony = patrimonyCode.trim()
        val cleanId = identification.trim()
        val cleanMfg = manufacturer.trim()
        val cleanMod = model.trim()
        val cleanSerial = serialNumber?.trim().orEmpty()
        val cleanSector = sector.trim()
        val cleanLocation = location.trim()
        val cleanIp = ipAddress.trim()
        val cleanResp = responsibleName.trim()
        val cleanSpecs = specsSummary.trim()
        val cleanWarranty = warrantyUntil?.trim().orEmpty()
        val cleanNotes = notes.trim()

        val ref = db.collection("assets").document()
        val payload = mutableMapOf<String, Any?>(
            "patrimonyCode" to cleanPatrimony.ifBlank { null },
            "identification" to cleanId,
            "assetType" to type.apiValue,
            "manufacturer" to cleanMfg.ifBlank { null },
            "model" to cleanMod.ifBlank { null },
            "serialNumber" to cleanSerial.ifBlank { null },
            "sector" to cleanSector.ifBlank { null },
            "location" to cleanLocation.ifBlank { null },
            "ipAddress" to cleanIp.ifBlank { null },
            "responsibleName" to cleanResp.ifBlank { null },
            "specsSummary" to cleanSpecs.ifBlank { null },
            "conditionState" to condition.apiValue,
            "status" to status.apiValue,
            "warrantyUntil" to cleanWarranty.ifBlank { null },
            "notes" to cleanNotes.ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            ref.set(payload).await()
            val snap = ref.get().await()
            val created = FirestoreMappers.snapshotToAsset(snap)
                ?: Asset(
                    id = ref.id,
                    patrimonyCode = cleanPatrimony,
                    identification = cleanId,
                    type = type,
                    manufacturer = cleanMfg,
                    model = cleanMod,
                    serialNumber = cleanSerial.ifBlank { null },
                    sector = cleanSector,
                    location = cleanLocation,
                    ipAddress = cleanIp,
                    responsibleName = cleanResp,
                    specsSummary = cleanSpecs,
                    conditionState = condition,
                    status = status,
                    warrantyUntil = cleanWarranty.ifBlank { null },
                    notes = cleanNotes,
                    createdAt = FirestoreTime.nowIsoUtc()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "assets", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    suspend fun updateAsset(
        assetId: String,
        patrimonyCode: String,
        identification: String,
        type: AssetType,
        manufacturer: String,
        model: String,
        serialNumber: String?,
        sector: String,
        location: String,
        ipAddress: String,
        responsibleName: String,
        specsSummary: String,
        condition: AssetCondition,
        status: AssetStatus,
        warrantyUntil: String?,
        notes: String
    ): AppResult<Asset> = withContext(Dispatchers.IO) {
        val ref = db.collection("assets").document(assetId)
        val updates = mapOf<String, Any>(
            "patrimonyCode" to (patrimonyCode.trim().ifBlank { null } ?: FieldValue.delete()),
            "identification" to identification.trim(),
            "assetType" to type.apiValue,
            "manufacturer" to (manufacturer.trim().ifBlank { null } ?: FieldValue.delete()),
            "model" to (model.trim().ifBlank { null } ?: FieldValue.delete()),
            "serialNumber" to (serialNumber?.trim()?.ifBlank { null } ?: FieldValue.delete()),
            "sector" to (sector.trim().ifBlank { null } ?: FieldValue.delete()),
            "location" to (location.trim().ifBlank { null } ?: FieldValue.delete()),
            "ipAddress" to (ipAddress.trim().ifBlank { null } ?: FieldValue.delete()),
            "responsibleName" to (responsibleName.trim().ifBlank { null } ?: FieldValue.delete()),
            "specsSummary" to (specsSummary.trim().ifBlank { null } ?: FieldValue.delete()),
            "conditionState" to condition.apiValue,
            "status" to status.apiValue,
            "warrantyUntil" to (warrantyUntil?.trim()?.ifBlank { null } ?: FieldValue.delete()),
            "notes" to (notes.trim().ifBlank { null } ?: FieldValue.delete()),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            ref.update(updates).await()
            val updated = FirestoreMappers.snapshotToAsset(ref.get().await())
                ?: return@withContext AppResult.Error("Equipamento não encontrado após atualização.")
            AppResult.Success(updated)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "assets/$assetId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun updateAssetStatus(
        assetId: String,
        status: AssetStatus,
        condition: AssetCondition
    ): AppResult<Asset> = withContext(Dispatchers.IO) {
        val ref = db.collection("assets").document(assetId)
        try {
            ref.update(
                mapOf(
                    "status" to status.apiValue,
                    "conditionState" to condition.apiValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val updated = FirestoreMappers.snapshotToAsset(ref.get().await())
                ?: return@withContext AppResult.Error("Equipamento não encontrado após atualização.")
            AppResult.Success(updated)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "assets/$assetId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun fetchMaintenanceRecords(assetId: String? = null): AppResult<List<MaintenanceRecord>> =
        withContext(Dispatchers.IO) {
            try {
                val snap = if (!assetId.isNullOrBlank()) {
                    db.collection("maintenance_records").whereEqualTo("assetId", assetId).get().await()
                } else {
                    db.collection("maintenance_records").get().await()
                }
                val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToMaintenance(it) }
                    .sortedByDescending { it.performedAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "maintenance_records", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun createMaintenanceRecord(
        technician: UserProfile,
        asset: Asset,
        type: MaintenanceType,
        description: String,
        status: MaintenanceStatus,
        partsUsed: String,
        observations: String,
        result: String
    ): AppResult<MaintenanceRecord> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull() ?: technician.id
        val ref = db.collection("maintenance_records").document()
        val assetLabelForMaint = asset.patrimonyCode.trim().takeIf { it.length >= 2 }
            ?: asset.identification.trim().take(60).ifBlank { "Equipamento" }
        val payload = mutableMapOf<String, Any?>(
            "assetId" to asset.id,
            "assetPatrimony" to assetLabelForMaint,
            "maintenanceType" to type.apiValue,
            "description" to description.trim(),
            "technicianId" to uid,
            "technicianName" to technician.fullName,
            "status" to status.apiValue,
            "partsUsed" to partsUsed.trim().ifBlank { null },
            "observations" to observations.trim().ifBlank { null },
            "result" to result.trim().ifBlank { null },
            "performedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            ref.set(payload).await()
            val snap = ref.get().await()
            val created = FirestoreMappers.snapshotToMaintenance(snap)
                ?: MaintenanceRecord(
                    id = ref.id,
                    assetId = asset.id,
                    assetPatrimony = assetLabelForMaint,
                    type = type,
                    description = description.trim(),
                    technicianId = uid,
                    technicianName = technician.fullName,
                    performedAt = FirestoreTime.nowIsoUtc(),
                    status = status,
                    partsUsed = partsUsed.trim(),
                    observations = observations.trim(),
                    result = result.trim()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "maintenance_records", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    // --- NOTIFICATIONS ---
    suspend fun fetchNotifications(userId: String = requireUserId()): AppResult<List<AppNotification>> =
        withContext(Dispatchers.IO) {
            try {
                val snap = db.collection("notifications")
                    .whereEqualTo("userId", userId)
                    .get()
                    .await()
                val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToNotification(it) }
                    .sortedByDescending { it.createdAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "notifications", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun markNotificationRead(id: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            db.collection("notifications").document(id).update(
                mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "notifications/$id", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun markNotificationOpened(notificationId: String): AppResult<Unit> =
        markNotificationRead(notificationId.trim())

    suspend fun markAllNotificationsRead(userId: String = requireUserId()): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val snap = db.collection("notifications")
                    .whereEqualTo("userId", userId)
                    .get()
                    .await()
                val unread = snap.documents.filter { it.getBoolean("read") != true }
                if (unread.isNotEmpty()) {
                    val batch = db.batch()
                    unread.forEach { doc ->
                        batch.update(doc.reference, mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                    batch.commit().await()
                }
                AppResult.Success(Unit)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "notifications", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
            }
        }

    suspend fun clearReadNotifications(userId: String = requireUserId()): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val snap = db.collection("notifications")
                    .whereEqualTo("userId", userId)
                    .get()
                    .await()
                val readDocs = snap.documents.filter { it.getBoolean("read") == true }
                if (readDocs.isNotEmpty()) {
                    val batch = db.batch()
                    readDocs.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
                AppResult.Success(Unit)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "notifications", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.DELETE))
            }
        }

    suspend fun sendAdminNotification(
        actor: UserProfile,
        title: String,
        message: String,
        targetScope: String,
        targetUserId: String? = null
    ): AppResult<Int> = withContext(Dispatchers.IO) {
        if (!RbacPolicy.canAccessAdminPanel(actor)) {
            return@withContext AppResult.Error("Acesso negado para envio de notificações administrativas.")
        }
        val cleanTitle = title.trim()
        val cleanMessage = message.trim()
        if (cleanTitle.isBlank() || cleanMessage.isBlank()) {
            return@withContext AppResult.Error("Preencha título e mensagem da notificação.")
        }
        try {
            val profilesSnap = db.collection("profiles").get().await()
            val all = profilesSnap.documents.mapNotNull { FirestoreMappers.snapshotToProfile(it) }
            val scope = targetScope.trim().uppercase(Locale.US)
            val recipients = when (scope) {
                "USER" -> all.filter { it.id == targetUserId }
                "STAFF", "TECNICOS" -> all.filter {
                    it.status == AccountStatus.APROVADO &&
                        it.role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
                }
                "ADMINS" -> all.filter {
                    it.status == AccountStatus.APROVADO &&
                        it.role in setOf(UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
                }
                "USERS", "USUARIOS" -> all.filter { it.status == AccountStatus.APROVADO && it.role == UserRole.USUARIO }
                else -> all.filter { it.status == AccountStatus.APROVADO }
            }
            if (recipients.isEmpty()) return@withContext AppResult.Success(0)

            recipients.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { dest ->
                    val ref = db.collection("notifications").document()
                    batch.set(
                        ref,
                        mapOf(
                            "userId" to dest.id,
                            "userEmail" to dest.email,
                            "title" to cleanTitle.take(140),
                            "message" to cleanMessage.take(600),
                            "eventType" to "ADMIN_ANNOUNCEMENT",
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }

            appendAuditLog(
                actor = actor,
                action = "SEND_NOTIFICATION",
                entityType = "notifications",
                entityId = targetUserId,
                details = "Envio administrativo ($scope) para ${recipients.size} usuário(s): $cleanTitle"
            )
            AppResult.Success(recipients.size)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "notifications", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    private suspend fun createNotificationInternal(
        userId: String,
        userEmail: String?,
        title: String,
        message: String,
        eventType: String,
        referenceId: String?
    ) {
        val payload = mutableMapOf<String, Any?>(
            "userId" to userId,
            "userEmail" to userEmail?.takeIf { it.isNotBlank() },
            "title" to title.take(140),
            "message" to message.take(600),
            "eventType" to eventType,
            "referenceId" to referenceId?.takeIf { it.isNotBlank() },
            "read" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()
        db.collection("notifications").document().set(payload).await()
    }

    // --- ADMIN & AUDIT ---
    suspend fun fetchAllProfiles(): AppResult<List<UserProfile>> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("profiles").get().await()
            val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToProfile(it) }
                .sortedByDescending { it.createdAt }
            AppResult.Success(list)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "profiles", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun fetchAuditLogs(): AppResult<List<AuditLog>> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("audit_logs").get().await()
            val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToAuditLog(it) }
                .sortedByDescending { it.createdAt }
            AppResult.Success(list)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "audit_logs", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun executeAdminAction(
        actor: UserProfile,
        action: String,
        targetUserId: String,
        newRole: UserRole? = null,
        deviceId: String? = null,
        reason: String? = null
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val targetSnap = db.collection("profiles").document(targetUserId).get().await()
            val target = FirestoreMappers.snapshotToProfile(targetSnap)
                ?: return@withContext AppResult.Error("Usuário alvo não encontrado.")

            when (action.uppercase(Locale.US)) {
                "REVOKE_DEVICE" -> {
                    val devId = deviceId?.takeIf { it.isNotBlank() }
                        ?: return@withContext AppResult.Error("Dispositivo inválido.")
                    if (target.id != actor.id && !RbacPolicy.canManageUser(actor, target)) {
                        return@withContext AppResult.Error("Sem permissão para revogar este dispositivo.")
                    }
                    db.collection("user_devices").document(devId).update(
                        mapOf(
                            "revoked" to true,
                            "fcmToken" to FieldValue.delete(),
                            "lastSeenAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    appendAuditLog(actor, "REVOKE_DEVICE", "user_devices", devId, "Dispositivo revogado de ${target.email}")
                    return@withContext AppResult.Success(Unit)
                }
                "DELETE_USER" -> {
                    if (!RbacPolicy.canDeleteUser(actor, target)) {
                        return@withContext AppResult.Error("Sem permissão para excluir ${target.fullName}.")
                    }
                    val batch = db.batch()
                    batch.delete(db.collection("profiles").document(targetUserId))
                    batch.delete(db.collection("staff").document(targetUserId))
                    batch.delete(db.collection("admins").document(targetUserId))
                    val devSnap = db.collection("user_devices").whereEqualTo("userId", targetUserId).get().await()
                    devSnap.documents.forEach { batch.delete(it.reference) }
                    val notifSnap = db.collection("notifications").whereEqualTo("userId", targetUserId).get().await()
                    notifSnap.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                    appendAuditLog(
                        actor,
                        "DELETE_USER",
                        "profiles",
                        targetUserId,
                        "Conta excluída (${target.email}). Motivo: ${reason ?: "Não especificado"}"
                    )
                    return@withContext AppResult.Success(Unit)
                }
            }

            if (!RbacPolicy.canManageUser(actor, target)) {
                return@withContext AppResult.Error("Sem permissão para gerenciar ${target.fullName}.")
            }

            var updatedStatus = target.status
            var updatedRole = target.role
            var auditDetails = ""
            var notifTitle = ""
            var notifBody = ""

            when (action.uppercase(Locale.US)) {
                "APPROVE" -> {
                    updatedStatus = AccountStatus.APROVADO
                    auditDetails = "Cadastro aprovado para ${target.email}"
                    notifTitle = "Cadastro aprovado"
                    notifBody = "Sua conta no HELP DESK — 4º DSup foi aprovada pela STI."
                }
                "REJECT" -> {
                    updatedStatus = AccountStatus.REJEITADO
                    auditDetails = "Cadastro rejeitado para ${target.email}: ${reason ?: "Sem motivo"}"
                    notifTitle = "Cadastro rejeitado"
                    notifBody = reason ?: "Seu cadastro não foi aprovado pela administração STI."
                }
                "SUSPEND" -> {
                    updatedStatus = AccountStatus.SUSPENSO
                    auditDetails = "Conta suspensa para ${target.email}: ${reason ?: "Sem motivo"}"
                    notifTitle = "Conta suspensa"
                    notifBody = reason ?: "Seu acesso ao aplicativo foi suspenso temporariamente."
                }
                "REACTIVATE" -> {
                    updatedStatus = AccountStatus.APROVADO
                    auditDetails = "Conta reativada para ${target.email}"
                    notifTitle = "Conta reativada"
                    notifBody = "Seu acesso ao HELP DESK — 4º DSup foi reativado."
                }
                "CHANGE_ROLE" -> {
                    val requestedRole = newRole
                        ?: return@withContext AppResult.Error("Informe o novo perfil desejado.")
                    if (!RbacPolicy.canAssignRole(actor, requestedRole)) {
                        return@withContext AppResult.Error("Sem permissão para atribuir o perfil ${requestedRole.label}.")
                    }
                    updatedRole = requestedRole
                    auditDetails = "Perfil alterado de ${target.role.label} para ${requestedRole.label} em ${target.email}"
                    notifTitle = "Perfil atualizado"
                    notifBody = "Seu perfil de acesso foi atualizado para ${requestedRole.label}."
                }
                else -> return@withContext AppResult.Error("Ação administrativa desconhecida: $action")
            }

            db.collection("profiles").document(targetUserId).update(
                mapOf(
                    "status" to updatedStatus.apiValue,
                    "role" to updatedRole.apiValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            syncRoleRegistries(targetUserId, updatedRole, updatedStatus)
            appendAuditLog(actor, action.uppercase(Locale.US), "profiles", targetUserId, auditDetails)
            if (notifTitle.isNotBlank()) {
                runCatching {
                    createNotificationInternal(targetUserId, target.email, notifTitle, notifBody, "ADMIN_ACTION", targetUserId)
                }
            }
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "profiles/$targetUserId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    private suspend fun syncRoleRegistries(targetUserId: String, role: UserRole, status: AccountStatus) {
        val batch = db.batch()
        val staffRef = db.collection("staff").document(targetUserId)
        val adminRef = db.collection("admins").document(targetUserId)
        if (status == AccountStatus.APROVADO && isStaffRole(role)) {
            batch.set(
                staffRef,
                mapOf(
                    "userId" to targetUserId,
                    "role" to role.apiValue,
                    "operational" to (role != UserRole.CONSULTA),
                    "grantedAt" to FieldValue.serverTimestamp()
                )
            )
        } else {
            batch.delete(staffRef)
        }
        if (status == AccountStatus.APROVADO && isAdminRole(role)) {
            batch.set(
                adminRef,
                mapOf(
                    "userId" to targetUserId,
                    "role" to role.apiValue,
                    "grantedAt" to FieldValue.serverTimestamp()
                )
            )
        } else {
            batch.delete(adminRef)
        }
        batch.commit().await()
    }

    suspend fun updateUserRank(
        actor: UserProfile,
        targetUserId: String,
        newRank: MilitaryRank
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("profiles").document(targetUserId).get().await()
            val target = FirestoreMappers.snapshotToProfile(snap)
                ?: return@withContext AppResult.Error("Usuário não encontrado.")
            if (!RbacPolicy.canManageUserRank(actor, target)) {
                return@withContext AppResult.Error("Sem permissão para alterar a patente de ${target.fullName}.")
            }
            val newBond = if (newRank.isMilitary) EmploymentBond.MILITAR else target.bond
            db.collection("profiles").document(targetUserId).update(
                mapOf(
                    "rankCode" to newRank.code,
                    "bondType" to newBond.apiValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(
                actor,
                "UPDATE_RANK",
                "profiles",
                targetUserId,
                "Patente de ${target.email} alterada para ${newRank.code}"
            )
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "profiles/$targetUserId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    suspend fun manageSector(
        actor: UserProfile,
        action: String,
        name: String? = null,
        sectorId: String? = null
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!RbacPolicy.canAccessAdminPanel(actor)) {
            return@withContext AppResult.Error("Acesso restrito a administradores.")
        }
        try {
            when (action.uppercase(Locale.US)) {
                "ADD" -> {
                    val clean = name?.trim().orEmpty()
                    if (clean.length < 2) return@withContext AppResult.Error("Informe o nome do setor.")
                    val docId = clean.uppercase(Locale.US)
                        .replace(Regex("[^A-Z0-9]+"), "_")
                        .trim('_')
                        .take(64)
                        .ifBlank { UUID.randomUUID().toString() }
                    db.collection("sectors").document(docId).set(
                        mapOf("name" to clean.take(80), "active" to true)
                    ).await()
                }
                "TOGGLE" -> {
                    val id = sectorId ?: return@withContext AppResult.Error("Setor inválido.")
                    val ref = db.collection("sectors").document(id)
                    val snap = ref.get().await()
                    val currentActive = snap.getBoolean("active") ?: true
                    ref.update("active", !currentActive).await()
                }
                "DELETE" -> {
                    val id = sectorId ?: return@withContext AppResult.Error("Setor inválido.")
                    db.collection("sectors").document(id).delete().await()
                }
            }
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "sectors", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    suspend fun toggleRankActive(
        actor: UserProfile,
        rank: RankCatalogItem,
        isActive: Boolean
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!RbacPolicy.canAccessAdminPanel(actor)) {
            return@withContext AppResult.Error("Acesso restrito a administradores.")
        }
        val docId = rank.toMilitaryRank().name
        try {
            db.collection("military_ranks").document(docId).set(
                mapOf(
                    "code" to rank.code,
                    "label" to rank.label,
                    "shortTitle" to rank.shortTitle,
                    "category" to rank.category,
                    "rankLevel" to rank.rankLevel,
                    "commandPriority" to rank.isCommandPriority,
                    "active" to isActive
                )
            ).await()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "military_ranks/$docId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    // --- APP UPDATES ---
    suspend fun fetchLatestAppRelease(): AppResult<AppRelease?> = withContext(Dispatchers.IO) {
        if (auth.currentUser == null) return@withContext AppResult.Success(null)
        try {
            val snap = db.collection("app_releases").get().await()
            val latest = snap.documents
                .mapNotNull { FirestoreMappers.snapshotToAppRelease(it) }
                .filter { it.isPublished }
                .maxByOrNull { it.versionCode }
            AppResult.Success(latest)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "app_releases", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun publishAppRelease(
        actor: UserProfile,
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        sha256Checksum: String? = null,
        publishImmediately: Boolean = true
    ): AppResult<Int> = withContext(Dispatchers.IO) {
        if (!RbacPolicy.canAccessAdminPanel(actor)) {
            return@withContext AppResult.Error("Apenas Administradores podem publicar atualizações.")
        }
        val cleanUrl = downloadUrl.trim()
        if (!AppUpdatePolicy.isSafeDownloadUrl(cleanUrl)) {
            return@withContext AppResult.Error("Informe um link HTTPS válido para o APK.")
        }
        val cleanVersionName = versionName.trim()
        val cleanNotes = releaseNotes.trim().take(1000)
        val ref = db.collection("app_releases").document("v_$versionCode")
        val payload = mutableMapOf<String, Any?>(
            "versionCode" to versionCode,
            "versionName" to cleanVersionName,
            "downloadUrl" to cleanUrl,
            "releaseNotes" to cleanNotes.ifBlank { null },
            "mandatory" to isMandatory,
            "published" to publishImmediately,
            "sha256Checksum" to sha256Checksum?.trim()?.ifBlank { null },
            "publishedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            ref.set(payload).await()

            var notifiedCount = 0
            if (publishImmediately) {
                val profilesSnap = db.collection("profiles")
                    .whereEqualTo("status", AccountStatus.APROVADO.apiValue)
                    .get()
                    .await()
                val recipients = profilesSnap.documents
                    .mapNotNull { FirestoreMappers.snapshotToProfile(it) }
                    .filter { it.id != actor.id }

                val notifTitle = if (isMandatory) {
                    "Atualização obrigatória v$cleanVersionName disponível"
                } else {
                    "Nova versão v$cleanVersionName do Help Desk disponível"
                }
                val notifMessage = buildString {
                    append("Versão v$cleanVersionName (build $versionCode)")
                    if (isMandatory) {
                        append(" — atualização obrigatória para continuar utilizando o app.")
                    } else {
                        append(" já disponível. Toque para atualizar quando desejar.")
                    }
                    if (cleanNotes.isNotBlank()) {
                        append(" Novidades: ")
                        append(cleanNotes.take(260))
                    }
                }.take(600)

                recipients.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { dest ->
                        val notifRef = db.collection("notifications").document()
                        batch.set(
                            notifRef,
                            mutableMapOf<String, Any?>(
                                "userId" to dest.id,
                                "userEmail" to dest.email.takeIf { it.isNotBlank() },
                                "title" to notifTitle.take(140),
                                "message" to notifMessage,
                                "eventType" to "APP_UPDATE",
                                "referenceId" to ref.id,
                                "read" to false,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            ).toFirestoreFields()
                        )
                    }
                    batch.commit().await()
                }
                notifiedCount = recipients.size
            }

            appendAuditLog(
                actor,
                if (publishImmediately) "PUBLISH_RELEASE" else "STAGE_RELEASE",
                "app_releases",
                ref.id,
                if (publishImmediately) {
                    "Versão v$cleanVersionName (build $versionCode) publicada para $notifiedCount usuário(s)"
                } else {
                    "Rascunho v$cleanVersionName (build $versionCode) salvo aguardando publicação"
                }
            )
            AppResult.Success(notifiedCount)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "app_releases", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    suspend fun updateOwnProfile(
        fullName: String,
        warName: String,
        sector: String
    ): AppResult<UserProfile> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull()
            ?: return@withContext AppResult.Error("Sessão expirada.", isSessionExpired = true)
        val cleanName = fullName.trim()
        val cleanWar = warName.trim()
        val cleanSector = sector.trim()
        if (cleanName.length < 2) {
            return@withContext AppResult.Error("Informe o nome completo com pelo menos 2 caracteres.")
        }
        try {
            db.collection("profiles").document(uid).update(
                mapOf(
                    "fullName" to cleanName,
                    "warName" to cleanWar,
                    "sector" to cleanSector,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            fetchOwnProfile(uid)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "profiles/$uid", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
        }
    }

    // --- UNIFIED REALTIME CHAT OPERATIONS ---
    suspend fun fetchChatRooms(profile: UserProfile): AppResult<List<ChatRoom>> = withContext(Dispatchers.IO) {
        try {
            val snap = if (RbacPolicy.canViewAllTickets(profile)) {
                db.collection("chat_rooms").get().await()
            } else {
                db.collection("chat_rooms").whereArrayContains("memberUids", profile.id).get().await()
            }
            val list = snap.documents.mapNotNull { FirestoreMappers.snapshotToChatRoom(it) }
                .sortedByDescending { it.lastMessageAt.ifBlank { it.updatedAt } }
            AppResult.Success(list)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "chat_rooms", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
        }
    }

    suspend fun fetchChatRoomById(roomId: String): AppResult<ChatRoom?> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("chat_rooms").document(roomId).get().await()
            AppResult.Success(FirestoreMappers.snapshotToChatRoom(snap))
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "chat_rooms/$roomId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.GET))
        }
    }

    suspend fun ensureDefaultStiTeamRoom(profile: UserProfile): AppResult<ChatRoom> = withContext(Dispatchers.IO) {
        if (profile.role !in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)) {
            return@withContext AppResult.Error("Acesso restrito à equipe técnica e administrativa.")
        }
        val fixedRoomId = "sti_team_default"
        val ref = db.collection("chat_rooms").document(fixedRoomId)
        try {
            val snap = ref.get().await()
            val existing = FirestoreMappers.snapshotToChatRoom(snap)
            if (existing != null) return@withContext AppResult.Success(existing)

            val payload = mapOf(
                "ownerUid" to profile.id,
                "ownerEmail" to profile.email,
                "createdByName" to profile.displayName,
                "channelType" to ChatChannelType.STI_TEAM.apiValue,
                "title" to "Plantão Geral — Equipe STI",
                "subtitle" to "Canal interno para coordenação de atendimentos e passagem de serviço",
                "sector" to "STI — Tecnologia da Informação",
                "status" to ChatRoomStatus.OPEN.apiValue,
                "memberUids" to listOf(profile.id),
                "messageCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            val createdSnap = ref.get().await()
            val created = FirestoreMappers.snapshotToChatRoom(createdSnap)
                ?: ChatRoom(
                    id = fixedRoomId,
                    channelType = ChatChannelType.STI_TEAM,
                    title = "Plantão Geral — Equipe STI",
                    subtitle = "Canal interno para coordenação de atendimentos e passagem de serviço",
                    sector = "STI — Tecnologia da Informação",
                    createdBy = profile.id,
                    createdByName = profile.displayName,
                    status = ChatRoomStatus.OPEN
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "chat_rooms/$fixedRoomId", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.WRITE))
        }
    }

    suspend fun createChatRoom(
        profile: UserProfile,
        channelType: ChatChannelType,
        title: String,
        subtitle: String
    ): AppResult<ChatRoom> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 3) {
            return@withContext AppResult.Error("Informe um assunto com pelo menos 3 caracteres.")
        }
        val ref = db.collection("chat_rooms").document()
        val payload = mutableMapOf<String, Any?>(
            "ownerUid" to profile.id,
            "ownerEmail" to profile.email,
            "createdByName" to profile.displayName,
            "channelType" to channelType.apiValue,
            "title" to cleanTitle.take(120),
            "subtitle" to subtitle.trim().take(180).ifBlank { null },
            "sector" to profile.sector,
            "status" to ChatRoomStatus.OPEN.apiValue,
            "memberUids" to listOf(profile.id),
            "messageCount" to 0,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()

        try {
            ref.set(payload).await()
            val created = FirestoreMappers.snapshotToChatRoom(ref.get().await())
                ?: ChatRoom(
                    id = ref.id,
                    channelType = channelType,
                    title = cleanTitle.take(120),
                    subtitle = subtitle.trim().take(180),
                    sector = profile.sector,
                    createdBy = profile.id,
                    createdByName = profile.displayName,
                    status = ChatRoomStatus.OPEN,
                    createdAt = FirestoreTime.nowIsoUtc(),
                    updatedAt = FirestoreTime.nowIsoUtc()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "chat_rooms", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    suspend fun updateChatRoomStatus(roomId: String, status: ChatRoomStatus): AppResult<ChatRoom> =
        withContext(Dispatchers.IO) {
            val ref = db.collection("chat_rooms").document(roomId)
            try {
                ref.update(
                    mapOf(
                        "status" to status.apiValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val updated = FirestoreMappers.snapshotToChatRoom(ref.get().await())
                    ?: return@withContext AppResult.Error("Sala de chat não encontrada.")
                AppResult.Success(updated)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "chat_rooms/$roomId", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
            }
        }

    suspend fun assignChatRoomStaff(roomId: String, staff: UserProfile): AppResult<ChatRoom> =
        withContext(Dispatchers.IO) {
            val ref = db.collection("chat_rooms").document(roomId)
            try {
                val roomSnap = ref.get().await()
                val members = (roomSnap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val updatedMembers = (members + staff.id).distinct().take(20)
                ref.update(
                    mapOf(
                        "assignedStaffId" to staff.id,
                        "assignedStaffName" to staff.displayName,
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val updated = FirestoreMappers.snapshotToChatRoom(ref.get().await())
                    ?: return@withContext AppResult.Error("Sala de chat não encontrada.")
                AppResult.Success(updated)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "chat_rooms/$roomId", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.UPDATE))
            }
        }

    suspend fun fetchChatMessages(roomId: String, profile: UserProfile): AppResult<List<ChatMessage>> =
        withContext(Dispatchers.IO) {
            try {
                val base = db.collection("chat_rooms").document(roomId).collection("messages")
                val snap = if (RbacPolicy.canViewAllTickets(profile)) {
                    base.get().await()
                } else {
                    base.whereArrayContains("memberUids", profile.id).get().await()
                }
                val list = snap.documents
                    .mapNotNull { FirestoreMappers.snapshotToChatMessage(it) }
                    .filter { !it.isInternal || RbacPolicy.canAttendTickets(profile) }
                    .sortedBy { it.createdAt }
                AppResult.Success(list)
            } catch (e: Exception) {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "chat_rooms/$roomId/messages", auth)
                AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.LIST))
            }
        }

    suspend fun sendChatMessage(
        profile: UserProfile,
        roomId: String,
        content: String,
        isInternal: Boolean = false
    ): AppResult<ChatMessage> = withContext(Dispatchers.IO) {
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) {
            return@withContext AppResult.Error("Digite uma mensagem para enviar.")
        }
        val roomRef = db.collection("chat_rooms").document(roomId)
        val msgRef = roomRef.collection("messages").document()
        try {
            val roomSnap = roomRef.get().await()
            val roomMembers = (roomSnap.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            val msgMembers = if (isInternal) {
                listOf(profile.id)
            } else {
                (roomMembers + profile.id).distinct().take(20)
            }

            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "roomId" to roomId,
                    "senderUid" to profile.id,
                    "senderName" to profile.displayName,
                    "senderRole" to profile.role.apiValue,
                    "body" to cleanContent.take(1500),
                    "internalNote" to isInternal,
                    "memberUids" to msgMembers,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (!isInternal) {
                val currentCount = (roomSnap.get("messageCount") as? Number)?.toInt() ?: 0
                batch.update(
                    roomRef,
                    mapOf(
                        "lastMessagePreview" to cleanContent.take(180),
                        "lastMessageSender" to profile.displayName,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "messageCount" to currentCount + 1,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()

            if (!isInternal && RbacPolicy.canAttendTickets(profile)) {
                val roomOwnerUid = roomSnap.getString("ownerUid")
                val roomTitle = roomSnap.getString("title")?.takeIf { it.isNotBlank() } ?: "Chat STI"
                val assignedStaffId = roomSnap.getString("assignedStaffId")
                val recipients = buildSet {
                    if (!roomOwnerUid.isNullOrBlank() && roomOwnerUid != profile.id) add(roomOwnerUid)
                    if (!assignedStaffId.isNullOrBlank() && assignedStaffId != profile.id) add(assignedStaffId)
                }
                recipients.forEach { recipientUid ->
                    runCatching {
                        createNotificationInternal(
                            userId = recipientUid,
                            userEmail = null,
                            title = roomTitle,
                            message = "${profile.displayName}: ${cleanContent.take(200)}",
                            eventType = "CHAT_MESSAGE",
                            referenceId = roomId
                        )
                    }
                }
            }

            val created = FirestoreMappers.snapshotToChatMessage(msgRef.get().await())
                ?: ChatMessage(
                    id = msgRef.id,
                    roomId = roomId,
                    senderId = profile.id,
                    senderName = profile.displayName,
                    senderRole = profile.role,
                    content = cleanContent.take(1500),
                    isInternal = isInternal,
                    createdAt = FirestoreTime.nowIsoUtc()
                )
            AppResult.Success(created)
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "chat_rooms/$roomId/messages", auth)
            AppResult.Error(FirestoreErrorHandler.toUserMessage(e, OperationType.CREATE))
        }
    }

    private suspend fun appendAuditLog(
        actor: UserProfile,
        action: String,
        entityType: String,
        entityId: String?,
        details: String
    ) {
        val uid = auth.currentUser?.uid ?: actor.id
        val payload = mutableMapOf<String, Any?>(
            "actorId" to uid,
            "actorEmail" to actor.email,
            "action" to action,
            "entityType" to entityType,
            "entityId" to entityId?.takeIf { it.isNotBlank() },
            "details" to details.take(1000),
            "createdAt" to FieldValue.serverTimestamp()
        ).toFirestoreFields()
        runCatching {
            db.collection("audit_logs").document().set(payload).await()
        }
    }

    fun computeDashboardMetrics(
        tickets: List<Ticket>,
        assets: List<Asset>,
        profiles: List<UserProfile>
    ): DashboardMetrics {
        val nowIso = FirestoreTime.nowIsoUtc()
        val overdue = tickets.count { t ->
            !t.status.isClosedOrDone && !t.slaDeadline.isNullOrBlank() && t.slaDeadline < nowIso
        }
        return DashboardMetrics(
            totalTickets = tickets.size,
            openTickets = tickets.count { it.status == TicketStatus.ABERTO },
            inProgressTickets = tickets.count { it.status == TicketStatus.EM_ANDAMENTO },
            waitingTickets = tickets.count {
                it.status in setOf(
                    TicketStatus.AGUARDANDO_ATENDIMENTO,
                    TicketStatus.AGUARDANDO_USUARIO,
                    TicketStatus.AGUARDANDO_TERCEIRO
                )
            },
            resolvedTickets = tickets.count { it.status == TicketStatus.RESOLVIDO || it.status == TicketStatus.ENCERRADO },
            overdueTickets = overdue,
            totalAssets = assets.size,
            assetsInMaintenance = assets.count { it.status == AssetStatus.EM_MANUTENCAO },
            activeUsers = profiles.count { it.status == AccountStatus.APROVADO },
            availableTechnicians = profiles.count {
                it.status == AccountStatus.APROVADO &&
                    it.role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
            },
            byCategory = tickets.groupingBy { it.category.label }.eachCount(),
            byPriority = tickets.groupingBy { it.priority.label }.eachCount(),
            byStatus = tickets.groupingBy { it.status.label }.eachCount(),
            byTechnician = tickets
                .map { it.assignedTechnicianName ?: "Não atribuído" }
                .groupingBy { it }
                .eachCount()
        )
    }

    private fun Map<String, Any?>.toFirestoreFields(): Map<String, Any> =
        buildMap(size) {
            for ((key, value) in this@toFirestoreFields) {
                if (value != null) put(key, value)
            }
        }

    companion object {
        const val BOOTSTRAP_SUPERADMIN_EMAIL = "anderbloxbr@gmail.com"
    }
}
