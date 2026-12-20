package com.example.presentation

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.core.export.ReportExporter
import com.example.core.network.NetworkMonitor
import com.example.core.network.RealtimeStatus
import com.example.core.network.SupabaseConfig
import com.example.core.network.SupabaseRealtimeClient
import com.example.core.notifications.FcmTokenManager
import com.example.core.notifications.HelpDeskSyncWorker
import com.example.core.notifications.LocalNotificationManager
import com.example.core.notifications.PushRefreshBus
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.core.update.AppUpdateManager
import com.example.core.update.UpdateDownloadState
import com.example.data.remote.SupabaseClientFactory
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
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
import com.example.domain.model.TicketStatus
import com.example.domain.model.UserDevice
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.policy.RbacPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AuthGateState {
    data object Bootstrapping : AuthGateState
    data object Unauthenticated : AuthGateState
    data class RestrictedAccount(val profile: UserProfile) : AuthGateState
    data class Authenticated(val profile: UserProfile) : AuthGateState
}

data class HelpDeskUiState(
    val authState: AuthGateState = AuthGateState.Bootstrapping,
    val deviceMetadata: DeviceMetadata? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isOnline: Boolean = true,
    val realtimeStatus: RealtimeStatus = RealtimeStatus.DISCONNECTED,
    val darkTheme: Boolean = true,
    val rememberUser: Boolean = true,
    val rememberedEmail: String = "",
    val tickets: List<Ticket> = emptyList(),
    val selectedTicket: Ticket? = null,
    val isLoadingTicketDetail: Boolean = false,
    val selectedTicketComments: List<TicketComment> = emptyList(),
    val selectedTicketHistory: List<TicketHistoryEntry> = emptyList(),
    val selectedTicketAttachments: List<TicketAttachment> = emptyList(),
    val assets: List<Asset> = emptyList(),
    val maintenanceRecords: List<MaintenanceRecord> = emptyList(),
    val notifications: List<AppNotification> = emptyList(),
    val userDevices: List<UserDevice> = emptyList(),
    val allProfiles: List<UserProfile> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val sectors: List<SectorOption> = InstitutionalSector.entries.map { SectorOption(it.name, it.label, true) },
    val rankCatalog: List<RankCatalogItem> = MilitaryRank.entries.map {
        RankCatalogItem(it.code, it.fullName, it.shortTitle, it.group, it.level, it.isCommandPriority, true)
    },
    val latestRelease: AppRelease? = null,
    val isUpdateModeActive: Boolean = false,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val chatRooms: List<ChatRoom> = emptyList(),
    val selectedChatRoom: ChatRoom? = null,
    val selectedChatMessages: List<ChatMessage> = emptyList(),
    val isLoadingChatMessages: Boolean = false,
    val isSendingChatMessage: Boolean = false,
    val metrics: DashboardMetrics = DashboardMetrics()
) {
    val currentProfile: UserProfile?
        get() = when (authState) {
            is AuthGateState.Authenticated -> authState.profile
            is AuthGateState.RestrictedAccount -> authState.profile
            else -> null
        }

    val unreadNotificationsCount: Int
        get() = notifications.count { !it.isRead }

    val unreadChatNotificationsCount: Int
        get() = notifications.count {
            !it.isRead && it.eventType.trim().uppercase() in setOf(
                "CHAT_MESSAGE",
                "TICKET_COMMENT",
                "TICKET_USER_REPLY",
                "TICKET_INTERNAL_NOTE"
            )
        }

    val openSupportDeskChatsCount: Int
        get() = chatRooms.count { it.channelType == ChatChannelType.SUPPORT_DESK && it.status == ChatRoomStatus.OPEN }

    val hasAvailableUpdate: Boolean
        get() = AppUpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, latestRelease)
}

class HelpDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val sessionStore = SecureSessionStore(application)
    private val deviceProvider = DeviceIdentifierProvider(sessionStore)
    private val okHttpClient = SupabaseClientFactory.createOkHttpClient()
    private val downloadOkHttpClient = SupabaseClientFactory.createDownloadOkHttpClient()
    private val apiService = SupabaseClientFactory.createApiService(okHttpClient)
    private val repository = HelpDeskRepository(apiService, sessionStore, deviceProvider)
    private val networkMonitor = NetworkMonitor(application)
    private val realtimeClient = SupabaseRealtimeClient(okHttpClient, viewModelScope)
    private val localNotificationManager = LocalNotificationManager(application)
    private val fcmTokenManager = FcmTokenManager(application, sessionStore)
    private val appUpdateManager = AppUpdateManager(application, downloadOkHttpClient)
    private val reportExporter = ReportExporter(application)
    private var notificationPollingJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var isSubmittingTicket: Boolean = false

    private val _uiState = MutableStateFlow(HelpDeskUiState())
    val uiState: StateFlow<HelpDeskUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val meta = repository.getDeviceMetadata()
            _uiState.update { it.copy(deviceMetadata = meta) }
        }
        viewModelScope.launch {
            sessionStore.darkThemeFlow.collect { dark ->
                _uiState.update { it.copy(darkTheme = dark) }
            }
        }
        viewModelScope.launch {
            sessionStore.rememberUserFlow.collect { remember ->
                _uiState.update { it.copy(rememberUser = remember) }
            }
        }
        viewModelScope.launch {
            sessionStore.rememberedEmailFlow.collect { email ->
                _uiState.update { it.copy(rememberedEmail = email) }
            }
        }
        viewModelScope.launch {
            var wasOffline = false
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (online && wasOffline && _uiState.value.authState is AuthGateState.Authenticated) {
                    keepSessionAliveAndSyncRealtime()
                    refreshOperationalData(silent = true)
                    syncFcmTokenForCurrentSession()
                }
                wasOffline = !online
            }
        }
        viewModelScope.launch {
            realtimeClient.status.collect { status ->
                _uiState.update { it.copy(realtimeStatus = status) }
            }
        }
        viewModelScope.launch {
            realtimeClient.changeEvents.collect { payload ->
                if (payload.contains("app_releases", ignoreCase = true) ||
                    payload.contains("APP_UPDATE", ignoreCase = true)
                ) {
                    checkForAppUpdate(userInitiated = false)
                }
                if (_uiState.value.authState is AuthGateState.Authenticated) {
                    refreshOperationalData(silent = true)
                    refreshActiveConversationSilently()
                }
            }
        }
        viewModelScope.launch {
            PushRefreshBus.events.collect {
                when (_uiState.value.authState) {
                    is AuthGateState.Authenticated -> {
                        refreshOperationalData(silent = true)
                        refreshActiveConversationSilently()
                    }
                    is AuthGateState.RestrictedAccount -> refreshAccountStatus()
                    else -> Unit
                }
            }
        }
        refreshCatalogs()
        checkForAppUpdate(userInitiated = false)
        bootstrapSession()
    }

    fun refreshCatalogs() {
        viewModelScope.launch {
            val loadedSectors = repository.fetchSectorsCatalog()
            val loadedRanks = repository.fetchRanksCatalog()
            _uiState.update { it.copy(sectors = loadedSectors, rankCatalog = loadedRanks) }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun toggleDarkTheme(enabled: Boolean) {
        viewModelScope.launch { sessionStore.setDarkTheme(enabled) }
    }

    fun setRememberUser(enabled: Boolean, showFeedback: Boolean = false) {
        _uiState.update { it.copy(rememberUser = enabled) }
        viewModelScope.launch {
            repository.setRememberUser(enabled)
            if (enabled && _uiState.value.authState is AuthGateState.Authenticated) {
                runCatching { HelpDeskSyncWorker.schedule(getApplication()) }
            } else if (!enabled) {
                runCatching { HelpDeskSyncWorker.cancel(getApplication()) }
            }
            if (showFeedback) {
                _uiState.update {
                    it.copy(
                        infoMessage = if (enabled) {
                            "Lembrar usuário ativado. Sua conta permanecerá conectada automaticamente neste aparelho."
                        } else {
                            "Lembrar usuário desativado. Ao fechar o aplicativo, será necessário entrar novamente."
                        }
                    )
                }
            }
        }
    }

    fun bootstrapSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(authState = AuthGateState.Bootstrapping, errorMessage = null) }
            when (val result = repository.restoreSessionAndProfile()) {
                is AppResult.Success -> {
                    val data = result.data
                    if (data == null) {
                        _uiState.update { it.copy(authState = AuthGateState.Unauthenticated) }
                    } else {
                        onSessionAuthenticated(data.first, data.second)
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            authState = AuthGateState.Unauthenticated,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun refreshAccountStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = repository.restoreSessionAndProfile()) {
                is AppResult.Success -> {
                    val data = result.data
                    _uiState.update { it.copy(isLoading = false) }
                    if (data == null) {
                        _uiState.update { it.copy(authState = AuthGateState.Unauthenticated) }
                    } else {
                        onSessionAuthenticated(data.first, data.second)
                        if (data.second.status != AccountStatus.APROVADO) {
                            _uiState.update {
                                it.copy(
                                    infoMessage = "Consultado agora: em public.profiles o status de ${data.second.email} ainda é ${data.second.status.apiValue}."
                                )
                            }
                        }
                    }
                }
                is AppResult.Error -> {
                    if (result.isSessionExpired) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                authState = AuthGateState.Unauthenticated,
                                errorMessage = result.message
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                    }
                }
            }
        }
    }

    fun signIn(email: String, password: String, rememberUser: Boolean = _uiState.value.rememberUser) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, rememberUser = rememberUser, errorMessage = null, infoMessage = null) }
            when (val result = repository.signIn(email, password, rememberUser)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    onSessionAuthenticated(result.data.first, result.data.second)
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                }
            }
        }
    }

    fun signUp(
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String,
        email: String,
        password: String,
        sector: String,
        termsAccepted: Boolean,
        onCompletedWithoutSession: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = repository.signUp(bond, rank, warName, fullName, email, password, sector, termsAccepted)) {
                is AppResult.Success -> {
                    val (session, profile) = result.data
                    if (session != null && profile != null) {
                        _uiState.update { it.copy(isLoading = false) }
                        onSessionAuthenticated(session, profile)
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                infoMessage = null
                            )
                        }
                        onCompletedWithoutSession()
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                }
            }
        }
    }

    fun recoverPassword(email: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = repository.recoverPassword(email)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, infoMessage = "Se o e-mail existir, enviamos instruções de recuperação.")
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = result.message)
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            notificationPollingJob?.cancel()
            notificationPollingJob = null
            realtimeClient.disconnect()
            localNotificationManager.resetSession()
            runCatching { HelpDeskSyncWorker.cancel(getApplication()) }
            repository.signOut()
            _uiState.update {
                HelpDeskUiState(
                    authState = AuthGateState.Unauthenticated,
                    deviceMetadata = it.deviceMetadata,
                    isOnline = it.isOnline,
                    darkTheme = it.darkTheme,
                    rememberUser = it.rememberUser,
                    rememberedEmail = if (it.rememberUser) it.rememberedEmail else "",
                    sectors = it.sectors,
                    rankCatalog = it.rankCatalog
                )
            }
        }
    }

    private fun onSessionAuthenticated(session: AuthSession, profile: UserProfile) {
        // Registra token FCM tanto para usuários aprovados quanto pendentes (ex.: aviso de aprovação de cadastro)
        syncFcmTokenForSession(session)

        if (profile.status == AccountStatus.APROVADO) {
            _uiState.update { it.copy(authState = AuthGateState.Authenticated(profile), errorMessage = null) }
            realtimeClient.connect(session.accessToken)
            refreshOperationalData(silent = false)
            startNotificationPolling()
            if (_uiState.value.rememberUser) {
                runCatching { HelpDeskSyncWorker.schedule(getApplication()) }
            }
        } else {
            notificationPollingJob?.cancel()
            notificationPollingJob = null
            realtimeClient.disconnect()
            _uiState.update { it.copy(authState = AuthGateState.RestrictedAccount(profile), errorMessage = null) }
        }
    }

    private fun keepSessionAliveAndSyncRealtime() {
        viewModelScope.launch {
            when (val res = repository.keepSessionAlive()) {
                is AppResult.Success -> {
                    val fresh = res.data ?: return@launch
                    if (_uiState.value.authState is AuthGateState.Authenticated) {
                        realtimeClient.updateAccessToken(fresh.accessToken)
                    }
                }
                is AppResult.Error -> {
                    if (res.isSessionExpired) {
                        signOut()
                        _uiState.update { it.copy(errorMessage = res.message) }
                    }
                }
            }
        }
    }

    private fun syncFcmTokenForSession(session: AuthSession) {
        viewModelScope.launch {
            val token = fcmTokenManager.fetchCurrentToken() ?: return@launch
            repository.registerFcmDeviceToken(session, token)
        }
    }

    private fun syncFcmTokenForCurrentSession() {
        viewModelScope.launch {
            val session = sessionStore.readSession() ?: return@launch
            val token = fcmTokenManager.fetchCurrentToken() ?: return@launch
            repository.registerFcmDeviceToken(session, token)
        }
    }

    private fun startNotificationPolling() {
        notificationPollingJob?.cancel()
        notificationPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                val auth = _uiState.value.authState
                if (auth !is AuthGateState.Authenticated || !_uiState.value.isOnline) continue
                // Mantém o token JWT e o canal Realtime sempre renovados antes da expiração
                when (val alive = repository.keepSessionAlive()) {
                    is AppResult.Success -> {
                        alive.data?.let { realtimeClient.updateAccessToken(it.accessToken) }
                    }
                    is AppResult.Error -> {
                        if (alive.isSessionExpired) {
                            signOut()
                            _uiState.update { it.copy(errorMessage = alive.message) }
                            break
                        }
                    }
                }
                val res = repository.fetchNotifications()
                if (res is AppResult.Success) {
                    val previousUnread = _uiState.value.notifications.map { it.id to it.isRead }
                    val updatedList = res.data
                    localNotificationManager.syncAndNotify(auth.profile.id, updatedList)
                    _uiState.update { it.copy(notifications = updatedList) }
                    if (updatedList.map { it.id to it.isRead } != previousUnread && updatedList.any { !it.isRead }) {
                        refreshOperationalData(silent = true)
                    }
                }
            }
        }
    }

    fun refreshOperationalData(silent: Boolean = false) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }

            val ticketsRes = repository.fetchTickets()
            val assetsRes = repository.fetchAssets()
            val maintenanceRes = repository.fetchMaintenanceRecords()
            val notifRes = repository.fetchNotifications()
            val chatRoomsRes = repository.fetchChatRooms()
            val devicesRes = repository.fetchDevices(
                userIdFilter = if (RbacPolicy.canAccessAdminPanel(profile)) null else profile.id
            )
            val profilesRes = if (RbacPolicy.canAttendTickets(profile) || RbacPolicy.canViewReports(profile)) {
                repository.fetchAllProfiles()
            } else {
                AppResult.Success(listOf(profile))
            }
            val auditRes = if (RbacPolicy.canAccessAdminPanel(profile)) {
                repository.fetchAuditLogs()
            } else {
                AppResult.Success(emptyList())
            }

            val firstError = listOf(ticketsRes, assetsRes, maintenanceRes, notifRes, chatRoomsRes, devicesRes, profilesRes, auditRes)
                .filterIsInstance<AppResult.Error>()
                .firstOrNull()

            if (firstError?.isSessionExpired == true) {
                signOut()
                _uiState.update { it.copy(errorMessage = firstError.message) }
                return@launch
            }

            val tickets = (ticketsRes as? AppResult.Success)?.data ?: _uiState.value.tickets
            val assets = (assetsRes as? AppResult.Success)?.data ?: _uiState.value.assets
            val maintenance = (maintenanceRes as? AppResult.Success)?.data ?: _uiState.value.maintenanceRecords
            val notifications = (notifRes as? AppResult.Success)?.data ?: _uiState.value.notifications
            val chatRooms = (chatRoomsRes as? AppResult.Success)?.data ?: _uiState.value.chatRooms
            val devices = (devicesRes as? AppResult.Success)?.data ?: _uiState.value.userDevices
            val profiles = (profilesRes as? AppResult.Success)?.data ?: _uiState.value.allProfiles
            val audits = (auditRes as? AppResult.Success)?.data ?: _uiState.value.auditLogs
            val metrics = repository.computeDashboardMetrics(tickets, assets, profiles)

            if (notifRes is AppResult.Success) {
                localNotificationManager.syncAndNotify(profile.id, notifications)
            }
            val latestRel = (repository.fetchLatestAppRelease() as? AppResult.Success)?.data

            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    errorMessage = if (silent) it.errorMessage else firstError?.message,
                    tickets = tickets,
                    assets = assets,
                    maintenanceRecords = maintenance,
                    notifications = notifications,
                    chatRooms = chatRooms,
                    selectedChatRoom = it.selectedChatRoom?.let { active ->
                        chatRooms.firstOrNull { room -> room.id == active.id } ?: active
                    },
                    userDevices = devices,
                    allProfiles = profiles,
                    auditLogs = audits,
                    latestRelease = latestRel ?: it.latestRelease,
                    metrics = metrics
                )
            }
        }
    }

    fun loadTicketDetails(ticketId: String) {
        viewModelScope.launch {
            val cached = _uiState.value.tickets.firstOrNull { it.id == ticketId }
            _uiState.update {
                it.copy(
                    selectedTicket = cached,
                    isLoadingTicketDetail = cached == null,
                    selectedTicketComments = emptyList(),
                    selectedTicketHistory = emptyList(),
                    selectedTicketAttachments = emptyList()
                )
            }
            val remoteTicket = (repository.fetchTicketById(ticketId) as? AppResult.Success)?.data
            val comments = (repository.fetchTicketComments(ticketId) as? AppResult.Success)?.data.orEmpty()
            val history = (repository.fetchTicketHistory(ticketId) as? AppResult.Success)?.data.orEmpty()
            val attachments = (repository.fetchTicketAttachments(ticketId) as? AppResult.Success)?.data.orEmpty()
            _uiState.update { state ->
                val resolved = remoteTicket ?: state.tickets.firstOrNull { it.id == ticketId }
                val updatedTickets = if (remoteTicket != null && state.tickets.none { it.id == remoteTicket.id }) {
                    listOf(remoteTicket) + state.tickets
                } else {
                    state.tickets
                }
                state.copy(
                    tickets = updatedTickets,
                    selectedTicket = resolved,
                    isLoadingTicketDetail = false,
                    selectedTicketComments = comments,
                    selectedTicketHistory = history,
                    selectedTicketAttachments = attachments
                )
            }
        }
    }

    fun createTicket(
        title: String,
        description: String,
        category: TicketCategory,
        priority: TicketPriority,
        sector: String,
        location: String,
        asset: Asset?,
        attachmentUris: List<Uri> = emptyList(),
        clientProtocol: String? = null,
        onSuccess: (Ticket) -> Unit
    ) {
        val profile = _uiState.value.currentProfile ?: return
        if (isSubmittingTicket) return
        isSubmittingTicket = true
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                when (val res = repository.createTicket(
                    profile = profile,
                    title = title,
                    description = description,
                    category = category,
                    priority = priority,
                    sector = sector,
                    location = location,
                    asset = asset,
                    clientProtocol = clientProtocol
                )) {
                    is AppResult.Success -> {
                        val created = res.data
                        var failedUploads = 0
                        if (attachmentUris.isNotEmpty()) {
                            val context = getApplication<Application>()
                            withContext(Dispatchers.IO) {
                                attachmentUris.forEach { uri ->
                                    val payload = readUriPayload(context, uri)
                                    if (payload == null) {
                                        failedUploads++
                                    } else {
                                        val uploadRes = repository.uploadTicketAttachment(
                                            profile = profile,
                                            ticketId = created.id,
                                            originalFileName = payload.fileName,
                                            mimeType = payload.mimeType,
                                            bytes = payload.bytes
                                        )
                                        if (uploadRes is AppResult.Error) {
                                            failedUploads++
                                        }
                                    }
                                }
                            }
                        }
                        val infoMsg = if (failedUploads == 0) {
                            "Chamado ${created.protocol} aberto com sucesso."
                        } else {
                            "Chamado ${created.protocol} aberto, mas $failedUploads anexo(s) não pôde(ram) ser enviado(s)."
                        }
                        _uiState.update { it.copy(isLoading = false, infoMessage = infoMsg) }
                        refreshOperationalData(silent = true)
                        onSuccess(created)
                    }
                    is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            } finally {
                isSubmittingTicket = false
            }
        }
    }

    fun changePassword(newPassword: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.changePassword(newPassword)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Senha atualizada com sucesso."
                        )
                    }
                    onSuccess()
                }
                is AppResult.Error -> {
                    if (res.isSessionExpired) {
                        signOut()
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun updateTicketStatus(ticket: Ticket, newStatus: TicketStatus, solution: String?) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.updateTicketStatus(profile, ticket, newStatus, solution)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Status alterado para ${newStatus.label}.") }
                    refreshOperationalData(silent = true)
                    loadTicketDetails(ticket.id)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun assignTicket(ticket: Ticket, techId: String, techName: String) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.assignTechnician(profile, ticket, techId, techName)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Chamado atribuído a $techName.") }
                    refreshOperationalData(silent = true)
                    loadTicketDetails(ticket.id)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteTicket(ticketId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.deleteTicket(ticketId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Chamado excluído.") }
                    refreshOperationalData(silent = true)
                    onDeleted()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun addTicketComment(ticketId: String, content: String, isInternal: Boolean) {
        val profile = _uiState.value.currentProfile ?: return
        if (content.isBlank()) return
        viewModelScope.launch {
            when (val res = repository.addTicketComment(profile, ticketId, content, isInternal)) {
                is AppResult.Success -> loadTicketDetails(ticketId)
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun uploadAttachmentFromUri(ticketId: String, uri: Uri) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val context = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                val payload = readUriPayload(context, uri)
                    ?: return@withContext AppResult.Error("Não foi possível ler o arquivo selecionado.")
                repository.uploadTicketAttachment(profile, ticketId, payload.fileName, payload.mimeType, payload.bytes)
            }
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Anexo enviado com segurança.") }
                    loadTicketDetails(ticketId)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
            }
        }
    }

    private data class UriAttachmentPayload(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray
    )

    private fun readUriPayload(context: Application, uri: Uri): UriAttachmentPayload? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"
        var fileName = "anexo_${System.currentTimeMillis()}"
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIdx >= 0) {
                fileName = cursor.getString(nameIdx) ?: fileName
            }
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return UriAttachmentPayload(fileName = fileName, mimeType = mime, bytes = bytes)
    }

    fun createAsset(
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
        notes: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.createAsset(
                patrimonyCode, identification, type, manufacturer, model, serialNumber,
                location, responsibleName, condition, status, warrantyUntil, notes
            )) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Equipamento ${res.data.patrimonyCode} cadastrado.") }
                    refreshOperationalData(silent = true)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun updateAssetStatus(assetId: String, status: AssetStatus, condition: AssetCondition) {
        viewModelScope.launch {
            when (val res = repository.updateAssetStatus(assetId, status, condition)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(infoMessage = "Situação do equipamento atualizada.") }
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun createMaintenanceRecord(
        asset: Asset,
        type: MaintenanceType,
        description: String,
        status: MaintenanceStatus,
        partsUsed: String,
        observations: String,
        resultText: String,
        onSuccess: () -> Unit
    ) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.createMaintenanceRecord(
                profile, asset, type, description, status, partsUsed, observations, resultText
            )) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Registro de manutenção salvo.") }
                    refreshOperationalData(silent = true)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(notifications = state.notifications.map { if (it.id == id) it.copy(isRead = true) else it })
            }
            repository.markNotificationOpened(id)
            refreshOperationalData(silent = true)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(notifications = state.notifications.map { it.copy(isRead = true) })
            }
            repository.markAllNotificationsRead()
            refreshOperationalData(silent = true)
        }
    }

    fun clearReadNotifications() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.clearReadNotifications()) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Notificações lidas removidas.",
                            notifications = it.notifications.filterNot { n -> n.isRead }
                        )
                    }
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun sendAdminNotification(
        title: String,
        message: String,
        targetScope: String,
        targetUserId: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.sendAdminNotification(title, message, targetScope, targetUserId)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Aviso enviado para ${res.data} destinatário(s)."
                        )
                    }
                    refreshOperationalData(silent = true)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun revokeOwnDevice(deviceId: String) {
        viewModelScope.launch {
            when (val res = repository.revokeOwnDevice(deviceId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(infoMessage = "Dispositivo revogado.") }
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun executeAdminAction(
        action: String,
        targetUserId: String,
        newRole: UserRole? = null,
        deviceId: String? = null,
        reason: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.executeAdminAction(action, targetUserId, newRole, deviceId, reason)) {
                is AppResult.Success -> {
                    val feedback = when (action) {
                        "DELETE_USER" -> "Usuário excluído permanentemente e auditado."
                        "APPROVE" -> "Usuário aprovado e notificado."
                        "REJECT" -> "Cadastro rejeitado e usuário notificado."
                        "SUSPEND" -> "Conta suspensa e auditada."
                        "REACTIVATE" -> "Conta reativada e usuário notificado."
                        "CHANGE_ROLE" -> "Perfil alterado e usuário notificado."
                        else -> "Ação administrativa executada e auditada."
                    }
                    _uiState.update { it.copy(isLoading = false, infoMessage = feedback) }
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun updateUserRank(targetUserId: String, newRank: MilitaryRank) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.updateUserRank(targetUserId, newRank)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Identificação atualizada para ${newRank.code} e auditada.") }
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun addSector(name: String) {
        val clean = name.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(action = "CREATE", name = clean)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"$clean\" adicionado ao catálogo.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun toggleSector(sector: SectorOption) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(action = "TOGGLE", name = sector.name, sectorId = sector.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"${sector.name}\" atualizado.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteSector(sector: SectorOption) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(action = "DELETE", name = sector.name, sectorId = sector.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"${sector.name}\" removido.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun toggleRankActive(rank: RankCatalogItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val next = !rank.isActive
            when (val res = repository.toggleRankActive(rank.code, next)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "${rank.label} ${if (next) "ativado" else "ocultado"} no formulário de cadastro."
                        )
                    }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun checkForAppUpdate(userInitiated: Boolean = false) {
        viewModelScope.launch {
            if (userInitiated) {
                _uiState.update { it.copy(updateDownloadState = UpdateDownloadState.Checking, errorMessage = null) }
            }
            when (val res = repository.fetchLatestAppRelease()) {
                is AppResult.Success -> {
                    val release = res.data
                    _uiState.update {
                        it.copy(
                            latestRelease = release,
                            updateDownloadState = if (it.updateDownloadState is UpdateDownloadState.Checking) {
                                UpdateDownloadState.Idle
                            } else {
                                it.updateDownloadState
                            },
                            infoMessage = if (userInitiated && !AppUpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, release)) {
                                "Você já está na versão mais recente (v${BuildConfig.VERSION_NAME} • build ${BuildConfig.VERSION_CODE})."
                            } else {
                                it.infoMessage
                            }
                        )
                    }
                }
                is AppResult.Error -> {
                    if (userInitiated) {
                        _uiState.update {
                            it.copy(
                                updateDownloadState = UpdateDownloadState.Error(res.message),
                                errorMessage = res.message
                            )
                        }
                    }
                }
            }
        }
    }

    fun enterUpdateMode() {
        _uiState.update {
            it.copy(
                isUpdateModeActive = true,
                updateDownloadState = UpdateDownloadState.Idle
            )
        }
        checkForAppUpdate(userInitiated = false)
    }

    fun exitUpdateMode() {
        val mandatory = _uiState.value.latestRelease?.isMandatory == true && _uiState.value.hasAvailableUpdate
        if (mandatory) return
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update {
            it.copy(
                isUpdateModeActive = false,
                updateDownloadState = UpdateDownloadState.Idle
            )
        }
    }

    fun startUpdateDownload() {
        val release = _uiState.value.latestRelease ?: return
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateDownloadState = UpdateDownloadState.Downloading(0f, 0L, -1L),
                    errorMessage = null
                )
            }
            val result = appUpdateManager.downloadAndVerifyRelease(release) { progressState ->
                _uiState.update { it.copy(updateDownloadState = progressState) }
            }
            result.onSuccess { readyState ->
                _uiState.update { it.copy(updateDownloadState = readyState) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateDownloadState = UpdateDownloadState.Error(
                            err.message ?: "Não foi possível baixar a atualização."
                        )
                    )
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val release = _uiState.value.latestRelease ?: return
        val opened = appUpdateManager.openExternalReleaseDownload(release.downloadUrl)
        if (opened) {
            _uiState.update {
                it.copy(updateDownloadState = UpdateDownloadState.HandedOffToSystem(release.downloadUrl))
            }
        } else {
            _uiState.update {
                it.copy(
                    updateDownloadState = UpdateDownloadState.Error(
                        "Não foi possível abrir o link de instalação no navegador do aparelho."
                    )
                )
            }
        }
    }

    fun restartAppAfterUpdate() {
        appUpdateManager.restartApplication()
    }

    fun publishAppRelease(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.publishAppRelease(versionCode, versionName, downloadUrl, releaseNotes, isMandatory)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Atualização v$versionName (build $versionCode) publicada! Todos os celulares foram notificados."
                        )
                    }
                    checkForAppUpdate(userInitiated = false)
                    refreshOperationalData(silent = true)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun uploadAndPublishAppRelease(
        fileName: String,
        bytes: ByteArray,
        versionCode: Int,
        versionName: String,
        releaseNotes: String,
        isMandatory: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val profile = _uiState.value.currentProfile ?: run {
            _uiState.update { it.copy(errorMessage = "Perfil não carregado.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = "Enviando APK para o Supabase Storage...") }
            when (val uploadRes = repository.uploadAppReleaseApk(profile, fileName, bytes)) {
                is AppResult.Success -> {
                    val publicUrl = uploadRes.data
                    when (val pubRes = repository.publishAppRelease(versionCode, versionName, publicUrl, releaseNotes, isMandatory)) {
                        is AppResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    infoMessage = "APK enviado e versão v$versionName publicada! Notificações enviadas a todos os usuários."
                                )
                            }
                            checkForAppUpdate(userInitiated = false)
                            refreshOperationalData(silent = true)
                            onSuccess()
                        }
                        is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = pubRes.message) }
                    }
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = uploadRes.message) }
            }
        }
    }

    fun updateOwnProfile(
        fullName: String,
        warName: String,
        sector: String,
        onSuccess: () -> Unit = {}
    ) {
        val current = _uiState.value.currentProfile ?: return
        val cleanName = fullName.trim()
        val cleanWar = warName.trim()
        val cleanSector = sector.trim()

        if (cleanName.length < 3) {
            _uiState.update { it.copy(errorMessage = "Informe seu nome completo (mínimo 3 caracteres).") }
            return
        }
        if (current.bond.requiresMilitaryRank && cleanWar.length < 2) {
            _uiState.update { it.copy(errorMessage = "Informe seu nome de guerra (mínimo 2 caracteres).") }
            return
        }
        if (cleanSector.length < 2) {
            _uiState.update { it.copy(errorMessage = "Selecione um setor válido.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.updateOwnProfile(cleanName, cleanWar, cleanSector)) {
                is AppResult.Success -> {
                    val updatedProfile = res.data
                    _uiState.update { state ->
                        val updatedGate = when (val gate = state.authState) {
                            is AuthGateState.Authenticated -> gate.copy(profile = updatedProfile)
                            is AuthGateState.RestrictedAccount -> gate.copy(profile = updatedProfile)
                            else -> gate
                        }
                        state.copy(
                            isLoading = false,
                            authState = updatedGate,
                            allProfiles = state.allProfiles.map {
                                if (it.id == updatedProfile.id) updatedProfile else it
                            },
                            infoMessage = "Informações do perfil atualizadas com sucesso!"
                        )
                    }
                    onSuccess()
                    refreshOperationalData(silent = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun exportCsvReport(filteredTickets: List<Ticket>, onUriReady: (Uri) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) { reportExporter.exportTicketsCsv(filteredTickets) }
            onUriReady(uri)
        }
    }

    fun exportPdfReport(filteredTickets: List<Ticket>, onUriReady: (Uri) -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                reportExporter.exportSummaryPdf(state.metrics, filteredTickets, state.assets)
            }
            onUriReady(uri)
        }
    }

    private fun refreshActiveConversationSilently() {
        val activeTicketId = _uiState.value.selectedTicket?.id
        val activeRoomId = _uiState.value.selectedChatRoom?.id
        viewModelScope.launch {
            if (!activeTicketId.isNullOrBlank()) {
                val comments = (repository.fetchTicketComments(activeTicketId) as? AppResult.Success)?.data
                if (comments != null) {
                    _uiState.update { state ->
                        if (state.selectedTicket?.id == activeTicketId) {
                            state.copy(selectedTicketComments = comments)
                        } else {
                            state
                        }
                    }
                }
            }
            if (!activeRoomId.isNullOrBlank()) {
                val room = (repository.fetchChatRoomById(activeRoomId) as? AppResult.Success)?.data
                val messages = (repository.fetchChatMessages(activeRoomId) as? AppResult.Success)?.data
                _uiState.update { state ->
                    if (state.selectedChatRoom?.id == activeRoomId) {
                        state.copy(
                            selectedChatRoom = room ?: state.selectedChatRoom,
                            selectedChatMessages = messages ?: state.selectedChatMessages
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun loadChatRoom(roomId: String, silent: Boolean = false) {
        viewModelScope.launch {
            val cached = _uiState.value.chatRooms.firstOrNull { it.id == roomId }
            if (!silent) {
                _uiState.update {
                    it.copy(
                        selectedChatRoom = cached,
                        isLoadingChatMessages = true,
                        selectedChatMessages = if (it.selectedChatRoom?.id == roomId) it.selectedChatMessages else emptyList()
                    )
                }
            }
            val remoteRoom = (repository.fetchChatRoomById(roomId) as? AppResult.Success)?.data
            val msgRes = repository.fetchChatMessages(roomId)
            val messages = (msgRes as? AppResult.Success)?.data
            val errMsg = (msgRes as? AppResult.Error)?.message
            _uiState.update { state ->
                val resolved = remoteRoom ?: state.chatRooms.firstOrNull { it.id == roomId } ?: state.selectedChatRoom
                val updatedRooms = if (remoteRoom != null) {
                    if (state.chatRooms.any { it.id == remoteRoom.id }) {
                        state.chatRooms.map { if (it.id == remoteRoom.id) remoteRoom else it }
                    } else {
                        listOf(remoteRoom) + state.chatRooms
                    }
                } else {
                    state.chatRooms
                }
                state.copy(
                    chatRooms = updatedRooms,
                    selectedChatRoom = resolved,
                    selectedChatMessages = messages ?: state.selectedChatMessages,
                    isLoadingChatMessages = false,
                    errorMessage = if (!silent && errMsg != null) errMsg else state.errorMessage
                )
            }
        }
    }

    fun clearSelectedChatRoom() {
        _uiState.update { it.copy(selectedChatRoom = null, selectedChatMessages = emptyList()) }
    }

    fun openDefaultStiTeamRoom(onRoomReady: (ChatRoom) -> Unit) {
        val profile = _uiState.value.currentProfile ?: return
        if (!RbacPolicy.canAccessStiTeamChat(profile)) {
            _uiState.update { it.copy(errorMessage = "Canal restrito à equipe técnica e administrativa.") }
            return
        }
        val existing = _uiState.value.chatRooms.firstOrNull { it.channelType == ChatChannelType.STI_TEAM }
        if (existing != null) {
            onRoomReady(existing)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.ensureDefaultStiTeamRoom(profile)) {
                is AppResult.Success -> {
                    val room = res.data
                    _uiState.update { state ->
                        val updated = if (state.chatRooms.any { it.id == room.id }) {
                            state.chatRooms
                        } else {
                            listOf(room) + state.chatRooms
                        }
                        state.copy(isLoading = false, chatRooms = updated)
                    }
                    onRoomReady(room)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun createSupportDeskChat(
        subject: String,
        initialMessage: String,
        onRoomReady: (ChatRoom) -> Unit
    ) {
        val profile = _uiState.value.currentProfile ?: return
        if (!RbacPolicy.canCreateSupportDeskChat(profile)) return
        val cleanSubject = subject.trim().ifBlank { "Atendimento rápido — ${profile.sector}" }
        val cleanMsg = initialMessage.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.createChatRoom(
                profile = profile,
                channelType = ChatChannelType.SUPPORT_DESK,
                title = cleanSubject,
                subtitle = "${profile.displayName} · ${profile.sector}"
            )) {
                is AppResult.Success -> {
                    var room = res.data
                    if (cleanMsg.isNotBlank()) {
                        val msgRes = repository.sendChatMessage(profile, room.id, cleanMsg, isInternal = false)
                        if (msgRes is AppResult.Success) {
                            room = room.copy(
                                lastMessagePreview = cleanMsg.take(160),
                                lastMessageSender = profile.displayName,
                                messageCount = room.messageCount + 1
                            )
                        }
                    }
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            chatRooms = listOf(room) + state.chatRooms.filterNot { it.id == room.id }
                        )
                    }
                    onRoomReady(room)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun createStiTeamChat(
        title: String,
        subtitle: String,
        onRoomReady: (ChatRoom) -> Unit
    ) {
        val profile = _uiState.value.currentProfile ?: return
        if (!RbacPolicy.canAccessStiTeamChat(profile)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.createChatRoom(
                profile = profile,
                channelType = ChatChannelType.STI_TEAM,
                title = title,
                subtitle = subtitle.ifBlank { "Canal interno criado por ${profile.displayName}" }
            )) {
                is AppResult.Success -> {
                    val room = res.data
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            chatRooms = listOf(room) + state.chatRooms.filterNot { it.id == room.id }
                        )
                    }
                    onRoomReady(room)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun sendChatMessage(roomId: String, content: String, isInternal: Boolean = false) {
        val profile = _uiState.value.currentProfile ?: return
        if (!RbacPolicy.canSendChatMessage(profile)) return
        val allowInternal = isInternal && RbacPolicy.canAccessStiTeamChat(profile)
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingChatMessage = true, errorMessage = null) }
            when (val res = repository.sendChatMessage(profile, roomId, cleanContent, allowInternal)) {
                is AppResult.Success -> {
                    val msg = res.data
                    _uiState.update { state ->
                        val nextMessages = (state.selectedChatMessages + msg).distinctBy { it.id }
                        val preview = if (msg.isInternal) "[Interno STI] ${msg.content.take(150)}" else msg.content.take(160)
                        val updatedRooms = state.chatRooms.map { room ->
                            if (room.id == roomId) {
                                room.copy(
                                    lastMessagePreview = preview,
                                    lastMessageSender = msg.senderName,
                                    lastMessageAt = msg.createdAt.ifBlank { room.lastMessageAt },
                                    messageCount = room.messageCount + 1
                                )
                            } else room
                        }
                        state.copy(
                            isSendingChatMessage = false,
                            selectedChatMessages = nextMessages,
                            chatRooms = updatedRooms,
                            selectedChatRoom = state.selectedChatRoom?.let { active ->
                                if (active.id == roomId) {
                                    active.copy(
                                        lastMessagePreview = preview,
                                        lastMessageSender = msg.senderName,
                                        messageCount = active.messageCount + 1
                                    )
                                } else active
                            }
                        )
                    }
                }
                is AppResult.Error -> _uiState.update { it.copy(isSendingChatMessage = false, errorMessage = res.message) }
            }
        }
    }

    fun toggleChatRoomStatus(room: ChatRoom) {
        val nextStatus = if (room.status == ChatRoomStatus.OPEN) ChatRoomStatus.CLOSED else ChatRoomStatus.OPEN
        viewModelScope.launch {
            when (val res = repository.updateChatRoomStatus(room.id, nextStatus)) {
                is AppResult.Success -> {
                    val updated = res.data
                    _uiState.update { state ->
                        state.copy(
                            chatRooms = state.chatRooms.map { if (it.id == updated.id) updated else it },
                            selectedChatRoom = if (state.selectedChatRoom?.id == updated.id) updated else state.selectedChatRoom,
                            infoMessage = if (updated.status == ChatRoomStatus.CLOSED) "Conversa encerrada." else "Conversa reaberta."
                        )
                    }
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun assignChatRoomToMe(room: ChatRoom) {
        val profile = _uiState.value.currentProfile ?: return
        if (!RbacPolicy.canAccessStiTeamChat(profile)) return
        viewModelScope.launch {
            when (val res = repository.assignChatRoomStaff(room.id, profile)) {
                is AppResult.Success -> {
                    val updated = res.data
                    _uiState.update { state ->
                        state.copy(
                            chatRooms = state.chatRooms.map { if (it.id == updated.id) updated else it },
                            selectedChatRoom = if (state.selectedChatRoom?.id == updated.id) updated else state.selectedChatRoom,
                            infoMessage = "Você assumiu este atendimento no Plantão STI."
                        )
                    }
                }
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    override fun onCleared() {
        updateDownloadJob?.cancel()
        notificationPollingJob?.cancel()
        realtimeClient.disconnect()
        super.onCleared()
    }
}
