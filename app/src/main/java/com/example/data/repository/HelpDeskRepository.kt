package com.example.data.repository

import com.example.core.network.SupabaseConfig
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.data.remote.AdminManageSectorRpcRequest
import com.example.data.remote.AdminManageUserRpcRequest
import com.example.data.remote.AdminPublishAppReleaseRpcRequest
import com.example.data.remote.AdminToggleRankRpcRequest
import com.example.data.remote.AdminUpdateUserRankRpcRequest
import com.example.data.remote.AdminUserActionRequest
import com.example.data.remote.CreateAssetDto
import com.example.data.remote.CreateChatMessageDto
import com.example.data.remote.CreateChatRoomDto
import com.example.data.remote.CreateMaintenanceDto
import com.example.data.remote.CreateProfileFallbackDto
import com.example.data.remote.CreateTicketAttachmentDto
import com.example.data.remote.CreateTicketCommentDto
import com.example.data.remote.CreateTicketDto
import com.example.data.remote.CreateTicketHistoryDto
import com.example.data.remote.DeviceTokenUpsertDto
import com.example.data.remote.MarkNotificationOpenedRpcRequest
import com.example.data.remote.RecoverPasswordRequest
import com.example.data.remote.RefreshTokenRequest
import com.example.data.remote.SendAdminNotificationRpcRequest
import com.example.data.remote.SignInRequest
import com.example.data.remote.SignUpRequest
import com.example.data.remote.SupabaseApiService
import com.example.data.remote.SupabaseErrorParser
import com.example.data.remote.UpdateOwnProfileRpcRequest
import com.example.data.remote.UpdatePasswordRequest
import com.example.data.remote.UserDeviceUpsertDto
import kotlinx.coroutines.delay
import com.example.domain.model.AppNotification
import com.example.domain.model.AppRelease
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

sealed class AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>()
    data class Error(val message: String, val isSessionExpired: Boolean = false) : AppResult<Nothing>()
}

class HelpDeskRepository(
    private val api: SupabaseApiService,
    private val sessionStore: SecureSessionStore,
    private val deviceProvider: DeviceIdentifierProvider,
    private val isBackendConfigured: () -> Boolean = { SupabaseConfig.isConfigured }
) {
    private val allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf")
    private val maxAttachmentBytes = 10L * 1024L * 1024L

    suspend fun getDeviceMetadata(): DeviceMetadata = deviceProvider.collectMetadata()

    suspend fun setRememberUser(enabled: Boolean) {
        sessionStore.setRememberUser(enabled)
    }

    suspend fun keepSessionAlive(forceRefresh: Boolean = false): AppResult<AuthSession?> = withContext(Dispatchers.IO) {
        if (!isBackendConfigured()) return@withContext AppResult.Success(null)
        val saved = sessionStore.readSession() ?: return@withContext AppResult.Success(null)
        when (val outcome = ensureValidSession(saved, forceRefresh = forceRefresh)) {
            is SessionRefreshOutcome.Valid -> AppResult.Success(outcome.session)
            is SessionRefreshOutcome.TransientFailure -> AppResult.Error(outcome.message, isSessionExpired = false)
            is SessionRefreshOutcome.InvalidSession -> {
                sessionStore.clearSession()
                AppResult.Error(outcome.message, isSessionExpired = true)
            }
        }
    }

    suspend fun restoreSessionAndProfile(): AppResult<Pair<AuthSession, UserProfile>?> = withContext(Dispatchers.IO) {
        if (!isBackendConfigured()) return@withContext AppResult.Success(null)
        val saved = sessionStore.readSession() ?: return@withContext AppResult.Success(null)
        val rememberEnabled = sessionStore.isRememberUserEnabled()
        val cachedProfile = sessionStore.readCachedProfile()

        val activeSession = when (val outcome = ensureValidSession(saved)) {
            is SessionRefreshOutcome.Valid -> outcome.session
            is SessionRefreshOutcome.InvalidSession -> {
                sessionStore.clearSession()
                return@withContext AppResult.Error(outcome.message, isSessionExpired = true)
            }
            is SessionRefreshOutcome.TransientFailure -> {
                if (rememberEnabled && cachedProfile != null) {
                    return@withContext AppResult.Success(saved to cachedProfile)
                }
                return@withContext AppResult.Error(outcome.message, isSessionExpired = false)
            }
        }

        var profileRes = fetchOwnProfile(activeSession)
        if (profileRes is AppResult.Error && profileRes.isSessionExpired) {
            when (val retryOutcome = ensureValidSession(activeSession, forceRefresh = true)) {
                is SessionRefreshOutcome.Valid -> {
                    profileRes = fetchOwnProfile(retryOutcome.session)
                    if (profileRes is AppResult.Success) {
                        sessionStore.saveCachedProfile(profileRes.data)
                        registerCurrentDevice(retryOutcome.session)
                        return@withContext AppResult.Success(retryOutcome.session to profileRes.data)
                    }
                }
                is SessionRefreshOutcome.InvalidSession -> {
                    sessionStore.clearSession()
                    return@withContext AppResult.Error(retryOutcome.message, isSessionExpired = true)
                }
                is SessionRefreshOutcome.TransientFailure -> {
                    if (rememberEnabled && cachedProfile != null) {
                        return@withContext AppResult.Success(activeSession to cachedProfile)
                    }
                    return@withContext AppResult.Error(retryOutcome.message, isSessionExpired = false)
                }
            }
        }

        when (val finalRes = profileRes) {
            is AppResult.Success -> {
                sessionStore.saveCachedProfile(finalRes.data)
                registerCurrentDevice(activeSession)
                AppResult.Success(activeSession to finalRes.data)
            }
            is AppResult.Error -> {
                if (finalRes.isSessionExpired) {
                    sessionStore.clearSession()
                    finalRes
                } else if (rememberEnabled && cachedProfile != null) {
                    AppResult.Success(activeSession to cachedProfile)
                } else {
                    finalRes
                }
            }
        }
    }

    suspend fun signIn(
        email: String,
        password: String,
        rememberUser: Boolean = true
    ): AppResult<Pair<AuthSession, UserProfile>> =
        withContext(Dispatchers.IO) {
            if (!SupabaseConfig.isConfigured) {
                return@withContext AppResult.Error("Supabase ainda não configurado. Informe SUPABASE_URL e SUPABASE_ANON_KEY no painel Secrets.")
            }
            safeApiCall {
                val resp = api.signIn(SignInRequest(email.trim().lowercase(), password))
                if (!resp.isSuccessful) {
                    return@safeApiCall AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "auth"))
                }
                val body = resp.body()
                val token = body?.accessToken
                val refresh = body?.refreshToken
                val userId = body?.user?.id
                if (token.isNullOrBlank() || refresh.isNullOrBlank() || userId.isNullOrBlank()) {
                    return@safeApiCall AppResult.Error("Resposta de autenticação inválida do servidor.")
                }
                val resolvedEmail = (body.user.email ?: email).trim().lowercase()
                val expiresAt = body.expiresAt ?: (System.currentTimeMillis() / 1000L + (body.expiresIn ?: 3600L))
                val session = AuthSession(token, refresh, userId, resolvedEmail, expiresAt)
                sessionStore.saveSession(session, rememberUserOverride = rememberUser)

                var profileRes = fetchOwnProfile(session)
                if (profileRes is AppResult.Error && profileRes.message.contains("Perfil não encontrado")) {
                    val meta = body.user.userMetadata.orEmpty()
                    val fallbackName = (meta["full_name"] as? String)?.trim().orEmpty()
                        .ifBlank { resolvedEmail.substringBefore("@").ifBlank { "Usuário STI" } }
                    val fallbackWarName = (meta["war_name"] as? String)?.trim().orEmpty()
                    val fallbackSector = (meta["sector"] as? String)?.trim().orEmpty()
                        .ifBlank { "Não informado" }
                    val fallbackRank = MilitaryRank.fromApi(meta["rank_code"] as? String)
                    val fallbackBond = EmploymentBond.fromApi(meta["bond_type"] as? String, fallbackRank)
                    runCatching {
                        api.createOwnPendingProfile(
                            bearer = "Bearer ${session.accessToken}",
                            body = CreateProfileFallbackDto(
                                id = session.userId,
                                fullName = fallbackName,
                                warName = fallbackWarName,
                                bondType = fallbackBond.apiValue,
                                email = resolvedEmail,
                                sector = fallbackSector,
                                rankCode = fallbackRank.code
                            )
                        )
                    }
                    profileRes = fetchOwnProfile(session)
                }
                if (profileRes is AppResult.Error) {
                    sessionStore.clearSession()
                    return@safeApiCall profileRes
                }
                val profile = (profileRes as AppResult.Success).data
                sessionStore.saveCachedProfile(profile, rememberUserOverride = rememberUser)
                registerCurrentDevice(session)
                AppResult.Success(session to profile)
            }
        }

    suspend fun signUp(
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String,
        email: String,
        password: String,
        sector: String,
        termsAccepted: Boolean
    ): AppResult<Pair<AuthSession?, UserProfile?>> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) {
            return@withContext AppResult.Error("Supabase ainda não configurado. Informe SUPABASE_URL e SUPABASE_ANON_KEY no painel Secrets.")
        }
        safeApiCall {
            val normalizedEmail = email.trim().lowercase()
            val trimmedName = fullName.trim()
            val trimmedWarName = warName.trim()
            val trimmedSector = sector.trim()
            val effectiveRank = if (bond == EmploymentBond.MILITAR) rank else MilitaryRank.defaultForBond(bond)
            val resp = api.signUp(
                SignUpRequest(
                    email = normalizedEmail,
                    password = password,
                    data = mapOf(
                        "bond_type" to bond.apiValue,
                        "rank_code" to effectiveRank.code,
                        "war_name" to trimmedWarName,
                        "full_name" to trimmedName,
                        "sector" to trimmedSector,
                        "terms_accepted" to termsAccepted.toString()
                    )
                )
            )
            if (!resp.isSuccessful) {
                return@safeApiCall AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "auth"))
            }
            val body = resp.body()
            // Quando 'Confirm email' está ativo e o e-mail já existe, GoTrue retorna 200 com identities=[]
            if (body?.accessToken.isNullOrBlank() && body?.identities != null && body.identities.isEmpty()) {
                return@safeApiCall AppResult.Error("Este e-mail já está cadastrado. Tente entrar ou recuperar sua senha.")
            }

            val token = body?.accessToken
            val refresh = body?.refreshToken
            val userId = body?.user?.id ?: body?.id
            if (!token.isNullOrBlank() && !refresh.isNullOrBlank() && !userId.isNullOrBlank()) {
                val expiresAt = body.expiresAt ?: (System.currentTimeMillis() / 1000L + (body.expiresIn ?: 3600L))
                val session = AuthSession(token, refresh, userId, normalizedEmail, expiresAt)
                sessionStore.saveSession(session)

                var profileRes = fetchOwnProfile(session)
                if (profileRes is AppResult.Error) {
                    delay(350)
                    // Tenta fallback seguro (sempre role=USUARIO e status=PENDENTE, validado por RLS)
                    runCatching {
                        api.createOwnPendingProfile(
                            bearer = "Bearer ${session.accessToken}",
                            body = CreateProfileFallbackDto(
                                id = session.userId,
                                fullName = trimmedName,
                                warName = trimmedWarName,
                                bondType = bond.apiValue,
                                email = normalizedEmail,
                                sector = trimmedSector,
                                rankCode = effectiveRank.code
                            )
                        )
                    }
                    profileRes = fetchOwnProfile(session)
                }

                if (profileRes is AppResult.Success) {
                    sessionStore.saveCachedProfile(profileRes.data)
                    registerCurrentDevice(session)
                    AppResult.Success(session to profileRes.data)
                } else {
                    sessionStore.clearSession()
                    profileRes as AppResult.Error
                }
            } else {
                AppResult.Success(null to null)
            }
        }
    }

    suspend fun fetchSectorsCatalog(): List<SectorOption> = withContext(Dispatchers.IO) {
        val fallback = InstitutionalSector.entries.map {
            SectorOption(id = it.name, name = it.label, isActive = true)
        }
        if (!SupabaseConfig.isConfigured) return@withContext fallback
        runCatching {
            val resp = api.getSectors()
            if (resp.isSuccessful) {
                val items = resp.body().orEmpty().mapNotNull { it.toDomain() }
                if (items.isNotEmpty()) items else fallback
            } else {
                fallback
            }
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
        if (!SupabaseConfig.isConfigured) return@withContext fallback
        runCatching {
            val resp = api.getMilitaryRanks()
            if (resp.isSuccessful) {
                val items = resp.body().orEmpty().map { it.toDomain() }
                if (items.isNotEmpty()) items else fallback
            } else {
                fallback
            }
        }.getOrDefault(fallback)
    }

    suspend fun recoverPassword(email: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) {
            return@withContext AppResult.Error("Supabase ainda não configurado.")
        }
        safeApiCall {
            val resp = api.recoverPassword(RecoverPasswordRequest(email.trim().lowercase()))
            if (resp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "auth"))
        }
    }

    suspend fun changePassword(newPassword: String): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val cleanPassword = newPassword.trim()
        if (cleanPassword.length < 8) {
            return@withAuthorizedSession AppResult.Error("A nova senha deve conter pelo menos 8 caracteres.")
        }
        val resp = api.updateUserPassword(
            bearer = bearer,
            body = UpdatePasswordRequest(password = cleanPassword)
        )
        if (resp.isSuccessful) {
            AppResult.Success(Unit)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "auth"))
        }
    }

    suspend fun signOut(): Unit = withContext(Dispatchers.IO) {
        val current = sessionStore.readSession()
        if (current != null && isBackendConfigured()) {
            val bearer = "Bearer ${current.accessToken}"
            val meta = runCatching { deviceProvider.collectMetadata() }.getOrNull()
            if (meta != null) {
                val now = nowIsoUtc()
                // Limpa fcm_token em public.user_devices filtrando estritamente por (user_id, installation_uuid)
                runCatching {
                    api.patchDeviceByInstallation(
                        bearer = bearer,
                        userIdFilter = "eq.${current.userId}",
                        installationUuidFilter = "eq.${meta.installationUuid}",
                        patch = mapOf(
                            "fcm_token" to null,
                            "last_seen_at" to now
                        )
                    )
                }
                // Compatibilidade retroativa com public.device_tokens (se migration 010 aplicada)
                runCatching {
                    api.deactivateDeviceToken(
                        bearer = bearer,
                        userIdFilter = "eq.${current.userId}",
                        installationIdFilter = "eq.${meta.installationUuid}",
                        patch = mapOf("active" to false, "updated_at" to now)
                    )
                }
            }
            runCatching { api.signOut(bearer) }
        }
        sessionStore.clearSession()
    }

    suspend fun registerFcmDeviceToken(session: AuthSession, fcmToken: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = fcmToken.trim()
        if (cleanToken.isBlank() || !isBackendConfigured()) {
            return@withContext AppResult.Success(Unit)
        }
        safeApiCall {
            val meta = deviceProvider.collectMetadata()
            val now = nowIsoUtc()
            val bearer = "Bearer ${session.accessToken}"

            // 1. Garante registro do aparelho em public.user_devices (sem sobrescrever is_revoked)
            runCatching {
                api.upsertDevice(
                    bearer = bearer,
                    body = UserDeviceUpsertDto(
                        userId = session.userId,
                        installationUuid = meta.installationUuid,
                        manufacturer = meta.manufacturer,
                        model = meta.model,
                        androidVersion = meta.androidVersion,
                        apiLevel = meta.apiLevel,
                        appVersion = meta.appVersion,
                        lastSeenAt = now
                    )
                )
            }

            // 2. Atualiza fcm_token diretamente em public.user_devices filtrando por (user_id, installation_uuid)
            val devicePatchResp = api.patchDeviceByInstallation(
                bearer = bearer,
                userIdFilter = "eq.${session.userId}",
                installationUuidFilter = "eq.${meta.installationUuid}",
                patch = mapOf(
                    "fcm_token" to cleanToken,
                    "last_seen_at" to now
                )
            )

            // 3. Compatibilidade retroativa (best-effort) com public.device_tokens caso exista no banco
            runCatching {
                api.upsertDeviceToken(
                    bearer = bearer,
                    body = DeviceTokenUpsertDto(
                        userId = session.userId,
                        installationId = meta.installationUuid,
                        fcmToken = cleanToken,
                        deviceModel = meta.model,
                        manufacturer = meta.manufacturer,
                        androidVersion = meta.androidVersion,
                        appVersion = meta.appVersion,
                        active = true,
                        updatedAt = now,
                        lastSeenAt = now
                    )
                )
            }

            if (devicePatchResp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(devicePatchResp.code(), devicePatchResp.errorBody()?.string()))
        }
    }

    suspend fun fetchOwnProfile(session: AuthSession): AppResult<UserProfile> = withContext(Dispatchers.IO) {
        safeApiCall {
            val resp = api.getProfiles(bearer = "Bearer ${session.accessToken}", idFilter = "eq.${session.userId}")
            if (resp.code() == 401) {
                return@safeApiCall AppResult.Error("Sessão expirada.", isSessionExpired = true)
            }
            if (!resp.isSuccessful) {
                return@safeApiCall AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/profiles"))
            }
            val dto = resp.body()?.firstOrNull()
                ?: return@safeApiCall AppResult.Error("Perfil não encontrado no banco. Verifique a migration do trigger de perfis.")
            AppResult.Success(dto.toDomain())
        }
    }

    suspend fun registerCurrentDevice(session: AuthSession): AppResult<Unit> = withContext(Dispatchers.IO) {
        safeApiCall {
            val meta = deviceProvider.collectMetadata()
            val resp = api.upsertDevice(
                bearer = "Bearer ${session.accessToken}",
                body = UserDeviceUpsertDto(
                    userId = session.userId,
                    installationUuid = meta.installationUuid,
                    manufacturer = meta.manufacturer,
                    model = meta.model,
                    androidVersion = meta.androidVersion,
                    apiLevel = meta.apiLevel,
                    appVersion = meta.appVersion,
                    lastSeenAt = nowIsoUtc()
                )
            )
            if (resp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }
    }

    suspend fun fetchDevices(userIdFilter: String? = null): AppResult<List<UserDevice>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getDevices(bearer = bearer, userIdFilter = userIdFilter?.let { "eq.$it" })
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun revokeOwnDevice(deviceId: String): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val resp = api.patchDevice(
            bearer = bearer,
            idFilter = "eq.$deviceId",
            patch = mapOf("is_revoked" to true, "fcm_token" to null)
        )
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun markNotificationOpened(notificationId: String): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val cleanId = notificationId.trim()
        if (cleanId.isBlank()) return@withAuthorizedSession AppResult.Success(Unit)
        runCatching { api.markNotificationRead(bearer = bearer, idFilter = "eq.$cleanId") }
        runCatching {
            api.invokeMarkNotificationOpenedRpc(
                bearer = bearer,
                body = MarkNotificationOpenedRpcRequest(notificationId = cleanId)
            )
        }
        AppResult.Success(Unit)
    }

    // --- TICKETS ---
    suspend fun fetchTickets(): AppResult<List<Ticket>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getTickets(bearer = bearer)
        if (resp.isSuccessful) {
            val sorted = TicketQueueSorter.sortByHierarchyAndPriority(
                resp.body().orEmpty().map { it.toDomain() }
            )
            AppResult.Success(sorted)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }
    }

    suspend fun fetchTicketById(ticketId: String): AppResult<Ticket?> = withAuthorizedSession { bearer, _ ->
        val cleanId = ticketId.trim()
        if (cleanId.isBlank()) return@withAuthorizedSession AppResult.Success(null)
        val resp = api.getTicketById(bearer = bearer, idFilter = "eq.$cleanId")
        if (resp.isSuccessful) {
            AppResult.Success(resp.body()?.firstOrNull()?.toDomain())
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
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
    ): AppResult<Ticket> = withAuthorizedSession { bearer, _ ->
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        val cleanSector = sector.trim()
        val cleanLocation = location.trim()
        if (cleanTitle.length < 4) {
            return@withAuthorizedSession AppResult.Error("Informe um título objetivo com pelo menos 4 caracteres.")
        }
        if (cleanDesc.length < 8) {
            return@withAuthorizedSession AppResult.Error("Descreva o problema com pelo menos 8 caracteres.")
        }
        if (cleanSector.isBlank()) {
            return@withAuthorizedSession AppResult.Error("Selecione o setor solicitante.")
        }
        if (cleanLocation.isBlank()) {
            return@withAuthorizedSession AppResult.Error("Informe a localização do atendimento antes de enviar.")
        }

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

        val resp = api.createTicket(
            bearer = bearer,
            body = CreateTicketDto(
                protocol = protocol,
                requesterId = profile.id,
                requesterName = profile.displayName,
                requesterRankCode = profile.rank.code,
                requesterRankLevel = profile.rank.level,
                sector = cleanSector,
                location = cleanLocation,
                title = cleanTitle,
                description = cleanDesc,
                category = category.apiValue,
                priority = effectivePriority.apiValue,
                assetId = asset?.id,
                assetLabel = asset?.let { "${it.patrimonyCode} — ${it.identification}" }
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) {
            runCatching {
                api.addTicketHistory(
                    bearer = bearer,
                    body = CreateTicketHistoryDto(
                        ticketId = created.id,
                        actorId = profile.id,
                        actorName = profile.displayName,
                        action = "Chamado aberto",
                        newValue = created.status.label
                    )
                )
            }
            AppResult.Success(created)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }
    }

    suspend fun updateTicketStatus(
        profile: UserProfile,
        ticket: Ticket,
        newStatus: TicketStatus,
        solutionApplied: String? = null
    ): AppResult<Ticket> = withAuthorizedSession { bearer, _ ->
        val patch = mutableMapOf<String, Any?>(
            "status" to newStatus.apiValue,
            "updated_at" to nowIsoUtc()
        )
        if (!solutionApplied.isNullOrBlank()) {
            patch["solution_applied"] = solutionApplied.trim()
        }
        if (newStatus == TicketStatus.RESOLVIDO || newStatus == TicketStatus.ENCERRADO) {
            patch["closed_at"] = nowIsoUtc()
        }
        val resp = api.updateTicket(bearer = bearer, idFilter = "eq.${ticket.id}", patch = patch)
        val updated = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && updated != null) {
            runCatching {
                api.addTicketHistory(
                    bearer = bearer,
                    body = CreateTicketHistoryDto(
                        ticketId = ticket.id,
                        actorId = profile.id,
                        actorName = profile.displayName,
                        action = "Status atualizado",
                        previousValue = ticket.status.label,
                        newValue = newStatus.label
                    )
                )
            }
            AppResult.Success(updated)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }
    }

    suspend fun assignTechnician(
        actor: UserProfile,
        ticket: Ticket,
        technicianId: String,
        technicianName: String
    ): AppResult<Ticket> = withAuthorizedSession { bearer, _ ->
        val nextStatus = if (ticket.status == TicketStatus.ABERTO || ticket.status == TicketStatus.AGUARDANDO_ATENDIMENTO) {
            TicketStatus.EM_ANDAMENTO
        } else {
            ticket.status
        }
        val patch = mapOf<String, Any?>(
            "assigned_technician_auth_id" to technicianId,
            "assigned_technician_name" to technicianName,
            "status" to nextStatus.apiValue,
            "updated_at" to nowIsoUtc()
        )
        val resp = api.updateTicket(bearer = bearer, idFilter = "eq.${ticket.id}", patch = patch)
        val updated = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && updated != null) {
            runCatching {
                api.addTicketHistory(
                    bearer = bearer,
                    body = CreateTicketHistoryDto(
                        ticketId = ticket.id,
                        actorId = actor.id,
                        actorName = actor.displayName,
                        action = "Técnico atribuído",
                        previousValue = ticket.assignedTechnicianName ?: "Não atribuído",
                        newValue = technicianName
                    )
                )
            }
            AppResult.Success(updated)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }
    }

    suspend fun deleteTicket(ticketId: String): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val resp = api.deleteTicket(bearer = bearer, idFilter = "eq.$ticketId")
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun fetchTicketComments(ticketId: String): AppResult<List<TicketComment>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getTicketComments(bearer = bearer, ticketIdFilter = "eq.$ticketId")
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun addTicketComment(
        profile: UserProfile,
        ticketId: String,
        content: String,
        isInternal: Boolean
    ): AppResult<TicketComment> = withAuthorizedSession { bearer, _ ->
        val resp = api.addTicketComment(
            bearer = bearer,
            body = CreateTicketCommentDto(
                ticketId = ticketId,
                authorId = profile.id,
                authorName = profile.displayName,
                authorRole = profile.role.apiValue,
                content = content.trim(),
                isInternal = isInternal
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun fetchTicketHistory(ticketId: String): AppResult<List<TicketHistoryEntry>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getTicketHistory(bearer = bearer, ticketIdFilter = "eq.$ticketId")
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun fetchTicketAttachments(ticketId: String): AppResult<List<TicketAttachment>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getTicketAttachments(bearer = bearer, ticketIdFilter = "eq.$ticketId")
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun uploadTicketAttachment(
        profile: UserProfile,
        ticketId: String,
        originalFileName: String,
        mimeType: String,
        bytes: ByteArray
    ): AppResult<TicketAttachment> = withAuthorizedSession { bearer, _ ->
        if (mimeType !in allowedMimeTypes) {
            return@withAuthorizedSession AppResult.Error("Tipo de arquivo não permitido. Use JPG, PNG, WEBP ou PDF.")
        }
        if (bytes.isEmpty() || bytes.size > maxAttachmentBytes) {
            return@withAuthorizedSession AppResult.Error("Arquivo excede o limite de 10 MB.")
        }
        val ext = when (mimeType) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "application/pdf" -> "pdf"
            else -> "jpg"
        }
        val randomizedPath = "$ticketId/${UUID.randomUUID()}.$ext"
        val uploadResp = api.uploadAttachmentBinary(
            bearer = bearer,
            objectPath = randomizedPath,
            body = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        )
        if (!uploadResp.isSuccessful) {
            return@withAuthorizedSession AppResult.Error(parseErrorMessage(uploadResp.code(), uploadResp.errorBody()?.string()))
        }
        val metaResp = api.registerTicketAttachment(
            bearer = bearer,
            body = CreateTicketAttachmentDto(
                ticketId = ticketId,
                uploadedBy = profile.id,
                fileName = originalFileName.take(120),
                storagePath = randomizedPath,
                mimeType = mimeType,
                sizeBytes = bytes.size.toLong()
            )
        )
        val created = metaResp.body()?.firstOrNull()?.toDomain()
        if (metaResp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(metaResp.code(), metaResp.errorBody()?.string()))
    }

    // --- ASSETS & MAINTENANCE ---
    suspend fun fetchAssets(): AppResult<List<Asset>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getAssets(bearer = bearer)
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun createAsset(
        patrimonyCode: String,
        identification: String,
        type: AssetType,
        manufacturer: String,
        model: String,
        serialNumber: String?,
        location: String,
        responsibleName: String,
        condition: AssetCondition,
        status: AssetStatus,
        warrantyUntil: String?,
        notes: String
    ): AppResult<Asset> = withAuthorizedSession { bearer, _ ->
        val resp = api.createAsset(
            bearer = bearer,
            body = CreateAssetDto(
                patrimonyCode = patrimonyCode.trim(),
                identification = identification.trim(),
                assetType = type.apiValue,
                manufacturer = manufacturer.trim(),
                model = model.trim(),
                serialNumber = serialNumber?.trim()?.ifBlank { null },
                location = location.trim(),
                responsibleName = responsibleName.trim(),
                conditionState = condition.apiValue,
                status = status.apiValue,
                warrantyUntil = warrantyUntil?.trim()?.ifBlank { null },
                notes = notes.trim()
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun updateAssetStatus(assetId: String, status: AssetStatus, condition: AssetCondition): AppResult<Asset> =
        withAuthorizedSession { bearer, _ ->
            val resp = api.updateAsset(
                bearer = bearer,
                idFilter = "eq.$assetId",
                patch = mapOf(
                    "status" to status.apiValue,
                    "condition_state" to condition.apiValue,
                    "updated_at" to nowIsoUtc()
                )
            )
            val updated = resp.body()?.firstOrNull()?.toDomain()
            if (resp.isSuccessful && updated != null) AppResult.Success(updated)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
        }

    suspend fun fetchMaintenanceRecords(assetId: String? = null): AppResult<List<MaintenanceRecord>> =
        withAuthorizedSession { bearer, _ ->
            val resp = api.getMaintenanceRecords(bearer = bearer, assetIdFilter = assetId?.let { "eq.$it" })
            if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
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
    ): AppResult<MaintenanceRecord> = withAuthorizedSession { bearer, _ ->
        val resp = api.createMaintenanceRecord(
            bearer = bearer,
            body = CreateMaintenanceDto(
                assetId = asset.id,
                assetPatrimony = asset.patrimonyCode,
                maintenanceType = type.apiValue,
                description = description.trim(),
                technicianId = technician.id,
                technicianName = technician.fullName,
                status = status.apiValue,
                partsUsed = partsUsed.trim(),
                observations = observations.trim(),
                result = result.trim()
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    // --- NOTIFICATIONS ---
    suspend fun fetchNotifications(): AppResult<List<AppNotification>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getNotifications(bearer = bearer)
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun markNotificationRead(id: String): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val resp = api.markNotificationRead(bearer = bearer, idFilter = "eq.$id")
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun markAllNotificationsRead(): AppResult<Unit> = withAuthorizedSession { bearer, session ->
        val resp = api.markAllNotificationsRead(bearer = bearer, userIdFilter = "eq.${session.userId}")
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string()))
    }

    suspend fun clearReadNotifications(): AppResult<Unit> = withAuthorizedSession { bearer, session ->
        val resp = api.deleteReadNotifications(bearer = bearer, userIdFilter = "eq.${session.userId}")
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/notifications"))
    }

    suspend fun sendAdminNotification(
        title: String,
        message: String,
        targetScope: String,
        targetUserId: String? = null
    ): AppResult<Int> = withAuthorizedSession { bearer, _ ->
        val resp = api.invokeSendAdminNotificationRpc(
            bearer = bearer,
            body = SendAdminNotificationRpcRequest(
                title = title.trim(),
                message = message.trim(),
                targetScope = targetScope.trim().uppercase(),
                targetUserId = targetUserId
            )
        )
        if (resp.isSuccessful) {
            AppResult.Success(resp.body()?.sentCount ?: 0)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rpc/send_admin_notification"))
        }
    }

    // --- ADMIN & AUDIT ---
    suspend fun fetchAllProfiles(): AppResult<List<UserProfile>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getProfiles(bearer = bearer, order = "created_at.desc")
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/profiles"))
    }

    suspend fun fetchAuditLogs(): AppResult<List<AuditLog>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getAuditLogs(bearer = bearer)
        if (resp.isSuccessful) AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/audit_logs"))
    }

    suspend fun executeAdminAction(
        action: String,
        targetUserId: String,
        newRole: UserRole? = null,
        deviceId: String? = null,
        reason: String? = null
    ): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val rpcResp = api.invokeAdminManageUserRpc(
            bearer = bearer,
            body = AdminManageUserRpcRequest(
                action = action,
                targetUserId = targetUserId,
                newRole = newRole?.apiValue,
                deviceId = deviceId,
                reason = reason
            )
        )
        if (rpcResp.isSuccessful) return@withAuthorizedSession AppResult.Success(Unit)

        // Se a RPC ainda não existir (404), tenta a Edge Function caso tenha sido publicada
        if (rpcResp.code() == 404) {
            val fnResp = api.invokeAdminManageUser(
                bearer = bearer,
                body = AdminUserActionRequest(
                    action = action,
                    targetUserId = targetUserId,
                    newRole = newRole?.apiValue,
                    deviceId = deviceId,
                    reason = reason
                )
            )
            return@withAuthorizedSession if (fnResp.isSuccessful) {
                AppResult.Success(Unit)
            } else {
                AppResult.Error(parseErrorMessage(fnResp.code(), fnResp.errorBody()?.string(), "functions/admin-manage-user"))
            }
        }
        AppResult.Error(parseErrorMessage(rpcResp.code(), rpcResp.errorBody()?.string(), "rpc/admin_manage_user"))
    }

    suspend fun updateUserRank(targetUserId: String, newRank: MilitaryRank): AppResult<Unit> =
        withAuthorizedSession { bearer, _ ->
            val resp = api.invokeAdminUpdateUserRankRpc(
                bearer = bearer,
                body = AdminUpdateUserRankRpcRequest(
                    targetUserId = targetUserId,
                    newRankCode = newRank.code
                )
            )
            if (resp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rpc/admin_update_user_rank"))
        }

    suspend fun manageSector(action: String, name: String? = null, sectorId: String? = null): AppResult<Unit> =
        withAuthorizedSession { bearer, _ ->
            val resp = api.invokeAdminManageSectorRpc(
                bearer = bearer,
                body = AdminManageSectorRpcRequest(action = action, name = name, sectorId = sectorId)
            )
            if (resp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rpc/admin_manage_sector"))
        }

    suspend fun toggleRankActive(rankCode: String, isActive: Boolean): AppResult<Unit> =
        withAuthorizedSession { bearer, _ ->
            val resp = api.invokeAdminToggleRankRpc(
                bearer = bearer,
                body = AdminToggleRankRpcRequest(rankCode = rankCode, isActive = isActive)
            )
            if (resp.isSuccessful) AppResult.Success(Unit)
            else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rpc/admin_toggle_rank"))
        }

    // --- APP UPDATES ---
    suspend fun fetchLatestAppRelease(): AppResult<AppRelease?> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext AppResult.Success(null)
        safeApiCall {
            val resp = api.getLatestAppReleases()
            if (resp.isSuccessful) {
                AppResult.Success(resp.body()?.firstOrNull()?.toDomain())
            } else if (resp.code() == 404) {
                AppResult.Success(null)
            } else {
                AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/app_releases"))
            }
        }
    }

    suspend fun uploadAppReleaseApk(
        profile: UserProfile,
        originalFileName: String,
        bytes: ByteArray
    ): AppResult<String> = withAuthorizedSession { bearer, _ ->
        if (profile.role != UserRole.ADMINISTRADOR && profile.role != UserRole.SUPERADMIN) {
            return@withAuthorizedSession AppResult.Error("Acesso negado: requer perfil Administrador ou Superadmin.")
        }
        if (bytes.isEmpty() || bytes.size > 104857600L) {
            return@withAuthorizedSession AppResult.Error("O arquivo APK excede o limite de 100 MB.")
        }
        val cleanName = originalFileName.ifBlank { "helpdesk_update.apk" }.replace(" ", "_")
        val objectPath = "v_${System.currentTimeMillis()}_$cleanName"
        val uploadResp = api.uploadAppReleaseBinary(
            bearer = bearer,
            upsert = "true",
            objectPath = objectPath,
            body = bytes.toRequestBody("application/vnd.android.package-archive".toMediaTypeOrNull())
        )
        if (!uploadResp.isSuccessful) {
            return@withAuthorizedSession AppResult.Error(parseErrorMessage(uploadResp.code(), uploadResp.errorBody()?.string(), "storage/app-releases"))
        }
        val supabaseUrl = SupabaseConfig.baseUrl.trimEnd('/')
        val publicUrl = "$supabaseUrl/storage/v1/object/public/app-releases/$objectPath"
        AppResult.Success(publicUrl)
    }

    suspend fun publishAppRelease(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean
    ): AppResult<Unit> = withAuthorizedSession { bearer, _ ->
        val resp = api.invokeAdminPublishAppReleaseRpc(
            bearer = bearer,
            body = AdminPublishAppReleaseRpcRequest(
                versionCode = versionCode,
                versionName = versionName.trim(),
                downloadUrl = downloadUrl.trim(),
                releaseNotes = releaseNotes.trim(),
                isMandatory = isMandatory
            )
        )
        if (resp.isSuccessful) AppResult.Success(Unit)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rpc/admin_publish_app_release"))
    }

    suspend fun updateOwnProfile(
        fullName: String,
        warName: String,
        sector: String
    ): AppResult<UserProfile> = withAuthorizedSession { bearer, session ->
        val cleanName = fullName.trim()
        val cleanWar = warName.trim()
        val cleanSector = sector.trim()

        val rpcResp = api.invokeUpdateOwnProfileRpc(
            bearer = bearer,
            body = UpdateOwnProfileRpcRequest(
                fullName = cleanName,
                warName = cleanWar,
                sector = cleanSector
            )
        )
        if (rpcResp.isSuccessful) {
            return@withAuthorizedSession fetchOwnProfile(session)
        }
        // Fallback seguro via PATCH caso a migration 007 ainda não tenha sido aplicada
        if (rpcResp.code() == 404) {
            val patchResp = api.patchOwnProfile(
                bearer = bearer,
                idFilter = "eq.${session.userId}",
                patch = mapOf(
                    "full_name" to cleanName,
                    "war_name" to cleanWar,
                    "sector" to cleanSector,
                    "updated_at" to nowIsoUtc()
                )
            )
            if (patchResp.isSuccessful) {
                val updated = patchResp.body()?.firstOrNull()?.toDomain()
                if (updated != null) return@withAuthorizedSession AppResult.Success(updated)
                return@withAuthorizedSession fetchOwnProfile(session)
            }
            return@withAuthorizedSession AppResult.Error(
                parseErrorMessage(patchResp.code(), patchResp.errorBody()?.string(), "rest/profiles")
            )
        }
        AppResult.Error(parseErrorMessage(rpcResp.code(), rpcResp.errorBody()?.string(), "rpc/update_own_profile"))
    }

    // --- UNIFIED REALTIME CHAT OPERATIONS ---

    suspend fun fetchChatRooms(): AppResult<List<ChatRoom>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getChatRooms(bearer = bearer)
        if (resp.isSuccessful) {
            AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        } else if (resp.code() == 404) {
            AppResult.Success(emptyList())
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_rooms"))
        }
    }

    suspend fun fetchChatRoomById(roomId: String): AppResult<ChatRoom?> = withAuthorizedSession { bearer, _ ->
        val resp = api.getChatRooms(bearer = bearer, idFilter = "eq.$roomId")
        if (resp.isSuccessful) {
            AppResult.Success(resp.body()?.firstOrNull()?.toDomain())
        } else if (resp.code() == 404) {
            AppResult.Success(null)
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_rooms"))
        }
    }

    suspend fun ensureDefaultStiTeamRoom(profile: UserProfile): AppResult<ChatRoom> =
        withAuthorizedSession { bearer, _ ->
            if (profile.role !in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)) {
                return@withAuthorizedSession AppResult.Error("Acesso restrito à equipe técnica e administrativa.")
            }
            val listResp = api.getChatRooms(bearer = bearer)
            if (listResp.isSuccessful) {
                val existing = listResp.body().orEmpty()
                    .map { it.toDomain() }
                    .firstOrNull { it.channelType == ChatChannelType.STI_TEAM }
                if (existing != null) {
                    return@withAuthorizedSession AppResult.Success(existing)
                }
            }
            runCatching { api.invokeEnsureDefaultStiTeamRoomRpc(bearer = bearer) }
            val afterRpcResp = api.getChatRooms(bearer = bearer)
            if (afterRpcResp.isSuccessful) {
                val existingAfterRpc = afterRpcResp.body().orEmpty()
                    .map { it.toDomain() }
                    .firstOrNull { it.channelType == ChatChannelType.STI_TEAM }
                if (existingAfterRpc != null) {
                    return@withAuthorizedSession AppResult.Success(existingAfterRpc)
                }
            }
            val fallbackResp = api.createChatRoom(
                bearer = bearer,
                body = CreateChatRoomDto(
                    channelType = ChatChannelType.STI_TEAM.apiValue,
                    title = "Plantão Geral — Equipe STI",
                    subtitle = "Canal interno para coordenação de atendimentos e passagem de serviço",
                    sector = "STI — Tecnologia da Informação",
                    createdBy = profile.id,
                    createdByName = profile.displayName,
                    status = ChatRoomStatus.OPEN.apiValue
                )
            )
            val created = fallbackResp.body()?.firstOrNull()?.toDomain()
            if (fallbackResp.isSuccessful && created != null) {
                AppResult.Success(created)
            } else {
                AppResult.Error(parseErrorMessage(fallbackResp.code(), fallbackResp.errorBody()?.string(), "rest/chat_rooms"))
            }
        }

    suspend fun createChatRoom(
        profile: UserProfile,
        channelType: ChatChannelType,
        title: String,
        subtitle: String
    ): AppResult<ChatRoom> = withAuthorizedSession { bearer, _ ->
        val cleanTitle = title.trim()
        if (cleanTitle.length < 3) {
            return@withAuthorizedSession AppResult.Error("Informe um assunto com pelo menos 3 caracteres.")
        }
        val resp = api.createChatRoom(
            bearer = bearer,
            body = CreateChatRoomDto(
                channelType = channelType.apiValue,
                title = cleanTitle.take(100),
                subtitle = subtitle.trim().take(180),
                sector = profile.sector,
                createdBy = profile.id,
                createdByName = profile.displayName,
                status = ChatRoomStatus.OPEN.apiValue
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_rooms"))
    }

    suspend fun updateChatRoomStatus(
        roomId: String,
        status: ChatRoomStatus
    ): AppResult<ChatRoom> = withAuthorizedSession { bearer, _ ->
        val patch = mapOf<String, Any?>(
            "status" to status.apiValue,
            "updated_at" to nowIsoUtc()
        )
        val resp = api.updateChatRoom(bearer = bearer, idFilter = "eq.$roomId", patch = patch)
        val updated = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && updated != null) AppResult.Success(updated)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_rooms"))
    }

    suspend fun assignChatRoomStaff(
        roomId: String,
        staff: UserProfile
    ): AppResult<ChatRoom> = withAuthorizedSession { bearer, _ ->
        val patch = mapOf<String, Any?>(
            "assigned_staff_id" to staff.id,
            "assigned_staff_name" to staff.displayName,
            "updated_at" to nowIsoUtc()
        )
        val resp = api.updateChatRoom(bearer = bearer, idFilter = "eq.$roomId", patch = patch)
        val updated = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && updated != null) AppResult.Success(updated)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_rooms"))
    }

    suspend fun fetchChatMessages(roomId: String): AppResult<List<ChatMessage>> = withAuthorizedSession { bearer, _ ->
        val resp = api.getChatMessages(bearer = bearer, roomIdFilter = "eq.$roomId")
        if (resp.isSuccessful) {
            AppResult.Success(resp.body().orEmpty().map { it.toDomain() })
        } else {
            AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_messages"))
        }
    }

    suspend fun sendChatMessage(
        profile: UserProfile,
        roomId: String,
        content: String,
        isInternal: Boolean = false
    ): AppResult<ChatMessage> = withAuthorizedSession { bearer, _ ->
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) {
            return@withAuthorizedSession AppResult.Error("Digite uma mensagem para enviar.")
        }
        val resp = api.sendChatMessage(
            bearer = bearer,
            body = CreateChatMessageDto(
                roomId = roomId,
                senderId = profile.id,
                senderName = profile.displayName,
                senderRole = profile.role.apiValue,
                content = cleanContent.take(1500),
                isInternal = isInternal
            )
        )
        val created = resp.body()?.firstOrNull()?.toDomain()
        if (resp.isSuccessful && created != null) AppResult.Success(created)
        else AppResult.Error(parseErrorMessage(resp.code(), resp.errorBody()?.string(), "rest/chat_messages"))
    }

    fun computeDashboardMetrics(
        tickets: List<Ticket>,
        assets: List<Asset>,
        profiles: List<UserProfile>
    ): DashboardMetrics {
        val nowIso = nowIsoUtc()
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
            activeUsers = profiles.count { it.status.apiValue == "APROVADO" },
            availableTechnicians = profiles.count {
                it.status.apiValue == "APROVADO" && it.role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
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

    private sealed interface SessionRefreshOutcome {
        data class Valid(val session: AuthSession) : SessionRefreshOutcome
        data class TransientFailure(val message: String) : SessionRefreshOutcome
        data class InvalidSession(val message: String) : SessionRefreshOutcome
    }

    private suspend fun <T> withAuthorizedSession(
        block: suspend (bearer: String, session: AuthSession) -> AppResult<T>
    ): AppResult<T> = withContext(Dispatchers.IO) {
        if (!isBackendConfigured()) {
            return@withContext AppResult.Error("Supabase ainda não configurado.")
        }
        val saved = sessionStore.readSession()
            ?: return@withContext AppResult.Error("Sessão expirada. Faça login novamente.", isSessionExpired = true)

        val valid = when (val outcome = ensureValidSession(saved)) {
            is SessionRefreshOutcome.Valid -> outcome.session
            is SessionRefreshOutcome.TransientFailure -> {
                return@withContext AppResult.Error(outcome.message, isSessionExpired = false)
            }
            is SessionRefreshOutcome.InvalidSession -> {
                sessionStore.clearSession()
                return@withContext AppResult.Error(outcome.message, isSessionExpired = true)
            }
        }

        val firstAttempt = safeApiCall { block("Bearer ${valid.accessToken}", valid) }
        if (firstAttempt is AppResult.Error && firstAttempt.isSessionExpired) {
            return@withContext when (val retryOutcome = ensureValidSession(valid, forceRefresh = true)) {
                is SessionRefreshOutcome.Valid -> {
                    safeApiCall { block("Bearer ${retryOutcome.session.accessToken}", retryOutcome.session) }
                }
                is SessionRefreshOutcome.TransientFailure -> {
                    AppResult.Error(retryOutcome.message, isSessionExpired = false)
                }
                is SessionRefreshOutcome.InvalidSession -> {
                    sessionStore.clearSession()
                    AppResult.Error(retryOutcome.message, isSessionExpired = true)
                }
            }
        }
        firstAttempt
    }

    private suspend fun ensureValidSession(
        session: AuthSession,
        forceRefresh: Boolean = false
    ): SessionRefreshOutcome {
        val nowSec = System.currentTimeMillis() / 1000L
        if (!forceRefresh && session.expiresAtEpochSec > nowSec + PROACTIVE_REFRESH_MARGIN_SEC) {
            return SessionRefreshOutcome.Valid(session)
        }

        return sessionRefreshMutex.withLock {
            val latest = sessionStore.readSession() ?: session
            val currentSec = System.currentTimeMillis() / 1000L
            val alreadyRotated = latest.accessToken != session.accessToken &&
                latest.expiresAtEpochSec > currentSec + 60L
            if (alreadyRotated || (!forceRefresh && latest.expiresAtEpochSec > currentSec + PROACTIVE_REFRESH_MARGIN_SEC)) {
                return@withLock SessionRefreshOutcome.Valid(latest)
            }

            try {
                val resp = api.refreshToken(RefreshTokenRequest(latest.refreshToken))
                if (resp.isSuccessful) {
                    val body = resp.body()
                    val access = body?.accessToken
                    if (access.isNullOrBlank()) {
                        return@withLock SessionRefreshOutcome.TransientFailure(
                            "Resposta de renovação incompleta do servidor. Tentaremos novamente."
                        )
                    }
                    val refresh = body.refreshToken?.takeIf { it.isNotBlank() } ?: latest.refreshToken
                    val expiresAt = body.expiresAt ?: (currentSec + (body.expiresIn ?: 3600L))
                    val renewed = latest.copy(
                        accessToken = access,
                        refreshToken = refresh,
                        expiresAtEpochSec = expiresAt
                    )
                    sessionStore.saveSession(renewed)
                    SessionRefreshOutcome.Valid(renewed)
                } else if (resp.code() in setOf(400, 401, 403)) {
                    SessionRefreshOutcome.InvalidSession("Sessão expirada ou revogada. Faça login novamente.")
                } else {
                    SessionRefreshOutcome.TransientFailure(
                        "Servidor temporariamente indisponível ao renovar sessão (HTTP ${resp.code()})."
                    )
                }
            } catch (_: SocketTimeoutException) {
                SessionRefreshOutcome.TransientFailure("Tempo limite ao renovar sessão. Mantendo conta conectada.")
            } catch (_: UnknownHostException) {
                SessionRefreshOutcome.TransientFailure("Sem conexão com o servidor para renovar sessão.")
            } catch (_: IOException) {
                SessionRefreshOutcome.TransientFailure("Falha momentânea de rede ao renovar sessão.")
            } catch (e: Exception) {
                SessionRefreshOutcome.TransientFailure(
                    "Erro momentâneo ao renovar sessão: ${e.localizedMessage ?: "tente novamente."}"
                )
            }
        }
    }

    private suspend fun <T> safeApiCall(block: suspend () -> AppResult<T>): AppResult<T> {
        return try {
            block()
        } catch (_: SocketTimeoutException) {
            AppResult.Error("Tempo limite excedido ao comunicar com o Supabase. Verifique a rede e tente novamente.")
        } catch (_: UnknownHostException) {
            AppResult.Error("Não foi possível alcançar o servidor Supabase. Verifique sua conexão ou política de rede.")
        } catch (_: IOException) {
            AppResult.Error("Falha de comunicação de rede. Nenhuma alteração foi confirmada.")
        } catch (e: Exception) {
            AppResult.Error("Erro inesperado: ${e.localizedMessage ?: "tente novamente."}")
        }
    }

    private fun parseErrorMessage(code: Int, rawBody: String?, endpoint: String? = null): String =
        SupabaseErrorParser.parse(code, rawBody, endpoint)

    private fun nowIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    companion object {
        private const val PROACTIVE_REFRESH_MARGIN_SEC = 300L
        private val sessionRefreshMutex = Mutex()
    }
}
