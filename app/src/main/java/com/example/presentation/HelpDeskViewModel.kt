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
import com.example.core.notifications.HelpDeskSyncWorker
import com.example.core.notifications.LocalNotificationManager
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
import com.google.firebase.messaging.FirebaseMessaging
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
    val tickets: List<Ticket> = emptyList(),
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
    private val appUpdateManager = AppUpdateManager(application, downloadOkHttpClient)
    private val reportExporter = ReportExporter(application)
    private var notificationPollingJob: Job? = null
    private var updateDownloadJob: Job? = null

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
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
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

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = repository.signIn(email, password)) {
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
            repository.signOut()
            _uiState.update {
                HelpDeskUiState(
                    authState = AuthGateState.Unauthenticated,
                    deviceMetadata = it.deviceMetadata,
                    isOnline = it.isOnline,
                    darkTheme = it.darkTheme,
                    sectors = it.sectors,
                    rankCatalog = it.rankCatalog
                )
            }
        }
    }

    private fun onSessionAuthenticated(session: AuthSession, profile: UserProfile) {
        if (profile.status == AccountStatus.APROVADO) {
            _uiState.update { it.copy(authState = AuthGateState.Authenticated(profile), errorMessage = null) }
            realtimeClient.connect(session.accessToken)
            refreshOperationalData(silent = false)
            startNotificationPolling()
            runCatching { HelpDeskSyncWorker.schedule(getApplication()) }
            // Register FCM token for push notifications
            registerFcmToken(session)
        } else {
            notificationPollingJob?.cancel()
            notificationPollingJob = null
            realtimeClient.disconnect()
            _uiState.update { it.copy(authState = AuthGateState.RestrictedAccount(profile), errorMessage = null) }
        }
    }

    private fun registerFcmToken(session: AuthSession) {
        viewModelScope.launch {
            try {
                val token = FirebaseMessaging.getInstance().token.await()
                repository.registerFcmToken(session, token)
            } catch (e: Exception) {
                // Silently ignore FCM token registration failures
            }
        }
    }

    private fun startNotificationPolling() {
        notificationPollingJob?.cancel()
        notificationPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                val auth = _uiState.value.authState
                if (auth !is AuthGateState.Authenticated || !_uiState.value.isOnline) continue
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

            val firstError = listOf(ticketsRes, assetsRes, maintenanceRes, notifRes, devicesRes, profilesRes, auditRes)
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
            _uiState.update {
                it.copy(
                    selectedTicketComments = emptyList(),
                    selectedTicketHistory = emptyList(),
                    selectedTicketAttachments = emptyList()
                )
            }
            val comments = (repository.fetchTicketComments(ticketId) as? AppResult.Success)?.data.orEmpty()
            val history = (repository.fetchTicketHistory(ticketId) as? AppResult.Success)?.data.orEmpty()
            val attachments = (repository.fetchTicketAttachments(ticketId) as? AppResult.Success)?.data.orEmpty()
            _uiState.update {
                it.copy(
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
        location: String,
        asset: Asset?,
        attachments: List<TicketAttachment>,
        onSuccess: () -> Unit
    ) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.createTicket(profile, title, description, category, priority, location, asset, attachments)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Chamado ${res.data.protocol} aberto com sucesso.") }
                    refreshOperationalData(silent = true)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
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
                val resolver = context.contentResolver
                val mime = resolver.getType(uri) ?: "image/jpeg"
                var fileName = "anexo_${System.currentTimeMillis()}"
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && nameIdx >= 0) {
                        fileName = cursor.getString(nameIdx) ?: fileName
                    }
                }
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext AppResult.Error("Não foi possível ler o arquivo selecionado.")
                repository.uploadTicketAttachment(profile, ticketId, fileName, mime, bytes)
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
            repository.markNotificationRead(id)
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

    override fun onCleared() {
        updateDownloadJob?.cancel()
        notificationPollingJob?.cancel()
        realtimeClient.disconnect()
        super.onCleared()
    }
}
