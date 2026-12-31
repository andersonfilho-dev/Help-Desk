package com.example.presentation

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.core.export.ReportExporter
import com.example.core.firebase.FirebaseCredentialAuthHelper
import com.example.core.firebase.GoogleSignInOutcome
import com.example.core.network.NetworkMonitor
import com.example.core.network.RealtimeStatus
import com.example.core.notifications.ActiveScreenTracker
import com.example.core.notifications.FcmTokenManager
import com.example.core.notifications.HelpDeskSyncWorker
import com.example.core.notifications.LocalNotificationManager
import com.example.core.notifications.PushRefreshBus
import com.example.core.security.DeviceIdentifierProvider
import com.example.core.security.SecureSessionStore
import com.example.core.update.AppUpdateManager
import com.example.core.update.UpdateDownloadState
import com.example.data.remote.FirestoreTime
import com.example.data.repository.AppResult
import com.example.data.repository.HelpDeskRepository
import com.example.data.repository.ResolvedGoogleAccount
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
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

sealed interface AuthGateState {
    data object Bootstrapping : AuthGateState
    data object Unauthenticated : AuthGateState
    data class NeedsOnboarding(
        val uid: String,
        val email: String,
        val suggestedName: String
    ) : AuthGateState
    data class RestrictedAccount(val profile: UserProfile) : AuthGateState
    data class Authenticated(val profile: UserProfile) : AuthGateState
}

sealed interface AdminApkVerifyState {
    data object Idle : AdminApkVerifyState
    data object Checking : AdminApkVerifyState
    data class Verified(val sizeBytes: Long, val sha256Hex: String) : AdminApkVerifyState
    data class Error(val message: String) : AdminApkVerifyState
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
    val lastSyncedAt: String? = null,
    val notificationsEnabled: Boolean = true,
    val notificationChannelBlocked: Boolean = false,
    val darkTheme: Boolean = true,
    val rememberUser: Boolean = true,
    val rememberedEmail: String = "",
    val tickets: List<Ticket> = emptyList(),
    val selectedTicket: Ticket? = null,
    val isLoadingTicketDetail: Boolean = false,
    val selectedTicketComments: List<TicketComment> = emptyList(),
    val selectedTicketHistory: List<TicketHistoryEntry> = emptyList(),
    val selectedTicketAttachments: List<TicketAttachment> = emptyList(),
    val pendingTicketAsset: Asset? = null,
    val pendingTicketSearchQuery: String? = null,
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
    val pendingDraftRelease: AppRelease? = null,
    val dismissedOptionalUpdateVersion: Int? = null,
    val dismissedAdminCandidateVersion: Int? = null,
    val isUpdateModeActive: Boolean = false,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val adminApkVerifyState: AdminApkVerifyState = AdminApkVerifyState.Idle,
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

    val showOptionalUpdateBanner: Boolean
        get() = hasAvailableUpdate &&
            latestRelease?.isMandatory == false &&
            dismissedOptionalUpdateVersion != latestRelease.versionCode

    val adminCandidateVersionCode: Int?
        get() {
            val publishedCode = latestRelease?.versionCode ?: 0
            val draft = pendingDraftRelease
            if (draft != null && !draft.isPublished && draft.versionCode > publishedCode) {
                return draft.versionCode
            }
            if (latestRelease != null && BuildConfig.VERSION_CODE > publishedCode) {
                return BuildConfig.VERSION_CODE
            }
            return null
        }

    val showAdminCandidateBanner: Boolean
        get() {
            val profile = currentProfile ?: return false
            val candidateCode = adminCandidateVersionCode ?: return false
            return RbacPolicy.canAccessAdminPanel(profile) &&
                dismissedAdminCandidateVersion != candidateCode
        }
}

class HelpDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val sessionStore = SecureSessionStore(application)
    private val deviceProvider = DeviceIdentifierProvider(sessionStore)
    private val downloadOkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val repository = HelpDeskRepository(application, sessionStore, deviceProvider)
    private val networkMonitor = NetworkMonitor(application)
    private val localNotificationManager = LocalNotificationManager(application)
    private val fcmTokenManager = FcmTokenManager(application, sessionStore)
    private val appUpdateManager = AppUpdateManager(application, downloadOkHttpClient)
    private val reportExporter = ReportExporter(application)

    private val observerJobs = mutableListOf<Job>()
    private var ticketDetailListenerJob: Job? = null
    private var chatRoomListenerJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var isSubmittingTicket: Boolean = false
    private var silentBootstrapAttempted: Boolean = false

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
            combine(networkMonitor.isOnline, repository.realtimeSyncHealth) { online, health ->
                online to health
            }.collect { (online, health) ->
                _uiState.update { state ->
                    val status = when {
                        !online -> RealtimeStatus.DISCONNECTED
                        state.authState !is AuthGateState.Authenticated -> RealtimeStatus.DISCONNECTED
                        else -> health
                    }
                    state.copy(
                        isOnline = online,
                        realtimeStatus = status
                    )
                }
                if (online && wasOffline && _uiState.value.authState is AuthGateState.Authenticated) {
                    val profile = _uiState.value.currentProfile
                    if (profile != null) {
                        startRealtimeObservers(profile)
                        syncFcmTokenForUser(profile.id, profile.role)
                    }
                    refreshOperationalData(silent = true)
                }
                wasOffline = !online
            }
        }
        viewModelScope.launch {
            PushRefreshBus.events.collect {
                when (_uiState.value.authState) {
                    is AuthGateState.Authenticated -> refreshOperationalData(silent = true)
                    is AuthGateState.RestrictedAccount -> refreshAccountStatus()
                    else -> Unit
                }
            }
        }
        refreshNotificationStatus()
        bootstrapSession()
    }

    private fun <T> Flow<T>.withRealtimeRetry(): Flow<T> = retryWhen { cause, attempt ->
        if (cause is CancellationException) return@retryWhen false
        val delayMs = when (attempt.coerceAtMost(4L).toInt()) {
            0 -> 1_000L
            1 -> 2_000L
            2 -> 5_000L
            3 -> 10_000L
            else -> 25_000L
        }
        delay(delayMs)
        true
    }

    fun refreshNotificationStatus() {
        val enabled = runCatching { localNotificationManager.areNotificationsEnabled() }.getOrDefault(true)
        val blocked = runCatching { localNotificationManager.hasAnyBlockedChannel() }.getOrDefault(false)
        _uiState.update {
            it.copy(
                notificationsEnabled = enabled,
                notificationChannelBlocked = blocked
            )
        }
    }

    fun sendTestNotification() {
        refreshNotificationStatus()
        val sent = runCatching { localNotificationManager.sendTestNotification() }.getOrDefault(false)
        _uiState.update {
            if (sent) {
                it.copy(infoMessage = "Alerta de teste enviado. Verifique a barra de notificações do aparelho.")
            } else {
                it.copy(errorMessage = "Notificações desativadas no Android. Ative a permissão e verifique os canais.")
            }
        }
    }

    fun onAppForegrounded() {
        ActiveScreenTracker.isAppInForeground = true
        refreshNotificationStatus()
        val onlineNow = networkMonitor.checkCurrentConnectivity()
        val profile = _uiState.value.currentProfile
        if (_uiState.value.authState is AuthGateState.Authenticated && profile != null) {
            if (onlineNow) {
                refreshOperationalData(silent = true)
                syncFcmTokenForUser(profile.id, profile.role)
                if (observerJobs.isEmpty()) {
                    startRealtimeObservers(profile)
                }
            }
        } else if (_uiState.value.authState is AuthGateState.RestrictedAccount && onlineNow) {
            refreshAccountStatus()
        }
    }

    fun onAppBackgrounded() {
        ActiveScreenTracker.isAppInForeground = false
        if (_uiState.value.authState is AuthGateState.Authenticated && _uiState.value.rememberUser) {
            runCatching { HelpDeskSyncWorker.scheduleImmediateCheck(getApplication()) }
        }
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
            val rememberEnabled = sessionStore.isRememberUserEnabled()
            val hasStoredSession = sessionStore.readSession() != null
            val currentUser = repository.currentFirebaseUser()

            if (!rememberEnabled && !hasStoredSession) {
                if (currentUser != null) {
                    FirebaseCredentialAuthHelper.clearCredentialStateAndSignOut(getApplication(), Firebase.auth)
                }
                _uiState.update { it.copy(authState = AuthGateState.Unauthenticated) }
                return@launch
            }

            if (currentUser != null) {
                handleResolvedFirebaseUser(currentUser)
            } else {
                _uiState.update { it.copy(authState = AuthGateState.Unauthenticated) }
            }
        }
    }

    fun attemptSilentGoogleBootstrap(activityContext: Context) {
        if (silentBootstrapAttempted) return
        silentBootstrapAttempted = true
        viewModelScope.launch {
            if (_uiState.value.authState != AuthGateState.Unauthenticated) return@launch
            if (!sessionStore.isRememberUserEnabled()) return@launch
            val user = FirebaseCredentialAuthHelper.attemptAutoSignIn(activityContext, Firebase.auth)
            if (user != null) {
                handleResolvedFirebaseUser(user, rememberUser = true)
            }
        }
    }

    fun signInWithGoogle(activityContext: Context, rememberUser: Boolean = _uiState.value.rememberUser) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, rememberUser = rememberUser, errorMessage = null, infoMessage = null) }
            when (val outcome = FirebaseCredentialAuthHelper.signInWithGoogle(activityContext, Firebase.auth)) {
                is GoogleSignInOutcome.Success -> {
                    handleResolvedFirebaseUser(outcome.user, rememberUser = rememberUser)
                }
                GoogleSignInOutcome.Cancelled -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
                GoogleSignInOutcome.NoCredentialAvailable -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Nenhuma conta Google encontrada neste aparelho. Adicione uma conta nas configurações do Android."
                        )
                    }
                }
                is GoogleSignInOutcome.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = outcome.message) }
                }
            }
        }
    }

    private suspend fun handleResolvedFirebaseUser(
        firebaseUser: FirebaseUser,
        rememberUser: Boolean? = null
    ) {
        when (val res = repository.resolveOrClaimSignedInUser(firebaseUser, rememberUser)) {
            is AppResult.Success -> {
                when (val resolved = res.data) {
                    is ResolvedGoogleAccount.ProfileReady -> {
                        _uiState.update { it.copy(isLoading = false) }
                        refreshCatalogs()
                        checkForAppUpdate(userInitiated = false)
                        onSessionAuthenticated(resolved.session, resolved.profile)
                    }
                    is ResolvedGoogleAccount.NeedsOnboarding -> {
                        refreshCatalogs()
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                authState = AuthGateState.NeedsOnboarding(
                                    uid = resolved.uid,
                                    email = resolved.email,
                                    suggestedName = resolved.suggestedName
                                )
                            )
                        }
                    }
                }
            }
            is AppResult.Error -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        authState = AuthGateState.Unauthenticated,
                        errorMessage = res.message
                    )
                }
            }
        }
    }

    fun completeOnboarding(
        bond: EmploymentBond,
        rank: MilitaryRank,
        warName: String,
        fullName: String,
        sector: String,
        onSubmittedPending: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = repository.completeGoogleOnboarding(
                bond = bond,
                rank = rank,
                warName = warName,
                fullName = fullName,
                sector = sector,
                rememberUser = _uiState.value.rememberUser
            )) {
                is AppResult.Success -> {
                    val (session, profile) = res.data
                    _uiState.update { it.copy(isLoading = false) }
                    refreshCatalogs()
                    checkForAppUpdate(userInitiated = false)
                    onSessionAuthenticated(session, profile)
                    if (profile.status != AccountStatus.APROVADO) {
                        onSubmittedPending()
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun refreshAccountStatus() {
        val currentUser = repository.currentFirebaseUser() ?: run {
            _uiState.update { it.copy(authState = AuthGateState.Unauthenticated) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = repository.fetchOwnProfile(currentUser.uid)) {
                is AppResult.Success -> {
                    val profile = result.data
                    val session = repository.buildAuthSession(currentUser)
                    sessionStore.saveCachedProfile(profile)
                    _uiState.update { it.copy(isLoading = false) }
                    onSessionAuthenticated(session, profile)
                    if (profile.status != AccountStatus.APROVADO) {
                        _uiState.update {
                            it.copy(
                                infoMessage = "Status verificado no Firestore para ${profile.email}: ${profile.status.label}."
                            )
                        }
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            stopRealtimeObservers()
            ActiveScreenTracker.activeChatRoomId = null
            ActiveScreenTracker.activeTicketId = null
            localNotificationManager.resetSession()
            fcmTokenManager.syncTopics(isAuthenticated = false, isStaff = false)
            runCatching { HelpDeskSyncWorker.cancel(getApplication()) }
            repository.clearDevicePushOnSignOut()
            FirebaseCredentialAuthHelper.clearCredentialStateAndSignOut(getApplication(), Firebase.auth)
            _uiState.update {
                HelpDeskUiState(
                    authState = AuthGateState.Unauthenticated,
                    deviceMetadata = it.deviceMetadata,
                    isOnline = it.isOnline,
                    realtimeStatus = RealtimeStatus.DISCONNECTED,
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
        syncFcmTokenForUser(session.userId, profile.role)
        stopRealtimeObservers()

        if (profile.status == AccountStatus.APROVADO) {
            _uiState.update {
                it.copy(
                    authState = AuthGateState.Authenticated(profile),
                    realtimeStatus = if (it.isOnline) RealtimeStatus.CONNECTING else RealtimeStatus.DISCONNECTED,
                    errorMessage = null
                )
            }
            startRealtimeObservers(profile)
            refreshOperationalData(silent = true)
            if (_uiState.value.rememberUser) {
                runCatching { HelpDeskSyncWorker.schedule(getApplication()) }
            }
        } else {
            _uiState.update {
                it.copy(
                    authState = AuthGateState.RestrictedAccount(profile),
                    realtimeStatus = RealtimeStatus.DISCONNECTED,
                    errorMessage = null
                )
            }
            // Observa próprio perfil para liberar acesso automaticamente ao ser aprovado
            observerJobs += viewModelScope.launch {
                repository.observeOwnProfile(profile.id).withRealtimeRetry().collect { updated ->
                    if (updated != null && updated.status == AccountStatus.APROVADO) {
                        sessionStore.saveCachedProfile(updated)
                        onSessionAuthenticated(session, updated)
                    } else if (updated != null) {
                        _uiState.update { it.copy(authState = AuthGateState.RestrictedAccount(updated)) }
                    }
                }
            }
        }
    }

    private fun startRealtimeObservers(initialProfile: UserProfile) {
        stopRealtimeObservers()
        val isStaff = RbacPolicy.canAttendTickets(initialProfile)

        observerJobs += viewModelScope.launch {
            repository.observeOwnProfile(initialProfile.id).withRealtimeRetry().collect { updated ->
                if (updated != null) {
                    sessionStore.saveCachedProfile(updated)
                    if (updated.status != AccountStatus.APROVADO) {
                        stopRealtimeObservers()
                        fcmTokenManager.syncTopics(isAuthenticated = false, isStaff = false)
                        _uiState.update { it.copy(authState = AuthGateState.RestrictedAccount(updated)) }
                    } else if (updated.role != initialProfile.role) {
                        _uiState.update { it.copy(authState = AuthGateState.Authenticated(updated)) }
                        syncFcmTokenForUser(updated.id, updated.role)
                        startRealtimeObservers(updated)
                    } else {
                        _uiState.update { it.copy(authState = AuthGateState.Authenticated(updated)) }
                    }
                }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeTickets(initialProfile).withRealtimeRetry().collect { tickets ->
                localNotificationManager.syncTicketsAndNotify(
                    userId = initialProfile.id,
                    isStaff = isStaff,
                    tickets = tickets
                )
                _uiState.update { state ->
                    val updatedSelected = state.selectedTicket?.let { sel ->
                        tickets.firstOrNull { it.id == sel.id } ?: sel
                    }
                    state.copy(
                        tickets = tickets,
                        selectedTicket = updatedSelected,
                        lastSyncedAt = FirestoreTime.nowIsoUtc(),
                        metrics = repository.computeDashboardMetrics(tickets, state.assets, state.allProfiles)
                    )
                }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeAssets().withRealtimeRetry().collect { assets ->
                _uiState.update { state ->
                    state.copy(
                        assets = assets,
                        lastSyncedAt = FirestoreTime.nowIsoUtc(),
                        metrics = repository.computeDashboardMetrics(state.tickets, assets, state.allProfiles)
                    )
                }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeMaintenanceRecords().withRealtimeRetry().collect { records ->
                _uiState.update { it.copy(maintenanceRecords = records, lastSyncedAt = FirestoreTime.nowIsoUtc()) }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeNotifications(initialProfile.id).withRealtimeRetry().collect { list ->
                localNotificationManager.syncAndNotify(initialProfile.id, list)
                _uiState.update { it.copy(notifications = list, lastSyncedAt = FirestoreTime.nowIsoUtc()) }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeChatRooms(initialProfile).withRealtimeRetry().collect { rooms ->
                localNotificationManager.syncChatRoomsAndNotify(
                    userId = initialProfile.id,
                    displayName = initialProfile.displayName,
                    rooms = rooms
                )
                _uiState.update { state ->
                    state.copy(
                        chatRooms = rooms,
                        lastSyncedAt = FirestoreTime.nowIsoUtc(),
                        selectedChatRoom = state.selectedChatRoom?.let { active ->
                            rooms.firstOrNull { it.id == active.id } ?: active
                        }
                    )
                }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeDevices(initialProfile).withRealtimeRetry().collect { devices ->
                _uiState.update { it.copy(userDevices = devices) }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeSectorsCatalog().withRealtimeRetry().collect { sectors ->
                _uiState.update { it.copy(sectors = sectors) }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeRanksCatalog().withRealtimeRetry().collect { ranks ->
                _uiState.update { it.copy(rankCatalog = ranks) }
            }
        }

        if (RbacPolicy.canAttendTickets(initialProfile) || RbacPolicy.canViewReports(initialProfile)) {
            observerJobs += viewModelScope.launch {
                repository.observeAllProfiles().withRealtimeRetry().collect { profiles ->
                    _uiState.update { state ->
                        state.copy(
                            allProfiles = profiles,
                            metrics = repository.computeDashboardMetrics(state.tickets, state.assets, profiles)
                        )
                    }
                }
            }
        }

        if (RbacPolicy.canAccessAdminPanel(initialProfile)) {
            observerJobs += viewModelScope.launch {
                repository.observeAuditLogs().withRealtimeRetry().collect { logs ->
                    _uiState.update { it.copy(auditLogs = logs) }
                }
            }
        }

        observerJobs += viewModelScope.launch {
            repository.observeAppReleases().withRealtimeRetry().collect { releases ->
                val latestPublished = releases.firstOrNull { it.isPublished }
                val publishedCode = latestPublished?.versionCode ?: 0
                val pendingDraft = releases.firstOrNull { !it.isPublished && it.versionCode > publishedCode }
                _uiState.update {
                    it.copy(
                        latestRelease = latestPublished,
                        pendingDraftRelease = pendingDraft
                    )
                }
            }
        }
    }

    private fun stopRealtimeObservers() {
        observerJobs.forEach { it.cancel() }
        observerJobs.clear()
        ticketDetailListenerJob?.cancel()
        ticketDetailListenerJob = null
        chatRoomListenerJob?.cancel()
        chatRoomListenerJob = null
    }

    private fun syncFcmTokenForUser(uid: String, role: UserRole? = _uiState.value.currentProfile?.role) {
        viewModelScope.launch {
            val isStaff = role in setOf(UserRole.TECNICO, UserRole.ADMINISTRADOR, UserRole.SUPERADMIN)
            fcmTokenManager.syncTopics(isAuthenticated = true, isStaff = isStaff)
            val token = fcmTokenManager.fetchCurrentToken() ?: return@launch
            repository.registerFcmDeviceToken(uid, token)
        }
    }

    private fun syncFcmTokenForCurrentUser() {
        val profile = _uiState.value.currentProfile
        val uid = repository.currentFirebaseUser()?.uid ?: return
        syncFcmTokenForUser(uid, profile?.role)
    }

    fun refreshOperationalData(silent: Boolean = false) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }

            val ticketsRes = repository.fetchTickets(profile)
            val assetsRes = repository.fetchAssets()
            val maintenanceRes = repository.fetchMaintenanceRecords()
            val notifRes = repository.fetchNotifications(profile.id)
            val chatRoomsRes = repository.fetchChatRooms(profile)
            val devicesRes = repository.fetchDevices(profile)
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
            if (ticketsRes is AppResult.Success) {
                localNotificationManager.syncTicketsAndNotify(
                    userId = profile.id,
                    isStaff = RbacPolicy.canAttendTickets(profile),
                    tickets = tickets
                )
            }
            if (chatRoomsRes is AppResult.Success) {
                localNotificationManager.syncChatRoomsAndNotify(
                    userId = profile.id,
                    displayName = profile.displayName,
                    rooms = chatRooms
                )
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
                    lastSyncedAt = if (firstError == null) FirestoreTime.nowIsoUtc() else it.lastSyncedAt,
                    metrics = metrics
                )
            }
        }
    }

    fun clearSelectedTicket() {
        ticketDetailListenerJob?.cancel()
        ticketDetailListenerJob = null
        ActiveScreenTracker.activeTicketId = null
    }

    fun loadTicketDetails(ticketId: String) {
        val profile = _uiState.value.currentProfile ?: return
        ActiveScreenTracker.activeTicketId = ticketId
        ticketDetailListenerJob?.cancel()
        ticketDetailListenerJob = viewModelScope.launch {
            repository.observeTicketComments(ticketId, profile).withRealtimeRetry().collect { comments ->
                _uiState.update { state ->
                    if (state.selectedTicket?.id == ticketId) {
                        state.copy(selectedTicketComments = comments)
                    } else state
                }
            }
        }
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
            val comments = (repository.fetchTicketComments(ticketId, profile) as? AppResult.Success)?.data.orEmpty()
            val history = (repository.fetchTicketHistory(ticketId, profile) as? AppResult.Success)?.data.orEmpty()
            val attachments = (repository.fetchTicketAttachments(ticketId, profile) as? AppResult.Success)?.data.orEmpty()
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
                                            ticketRequesterId = created.requesterId,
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
                            "Chamado ${created.protocol} aberto, mas $failedUploads anexo(s) não pôde(ram) ser salvo(s) (limite 550 KB)."
                        }
                        _uiState.update { it.copy(isLoading = false, infoMessage = infoMsg) }
                        onSuccess(created)
                    }
                    is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            } finally {
                isSubmittingTicket = false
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
                    loadTicketDetails(ticket.id)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun prepareTicketForAsset(asset: Asset) {
        _uiState.update { it.copy(pendingTicketAsset = asset, pendingTicketSearchQuery = null) }
    }

    fun prepareTicketWithCodeQuery(code: String) {
        _uiState.update { it.copy(pendingTicketAsset = null, pendingTicketSearchQuery = code.trim().takeIf { c -> c.isNotBlank() }) }
    }

    fun clearPendingTicketPrefill() {
        _uiState.update { it.copy(pendingTicketAsset = null, pendingTicketSearchQuery = null) }
    }

    fun attachAssetToTicket(ticket: Ticket, asset: Asset) {
        val profile = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.attachAssetToTicket(profile, ticket, asset)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Máquina ${asset.identification} vinculada ao chamado."
                        )
                    }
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
                    onDeleted()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun addTicketComment(ticketId: String, content: String, isInternal: Boolean) {
        val profile = _uiState.value.currentProfile ?: return
        val ticketRequesterId = _uiState.value.selectedTicket?.requesterId
            ?: _uiState.value.tickets.firstOrNull { it.id == ticketId }?.requesterId
            ?: profile.id
        if (content.isBlank()) return
        viewModelScope.launch {
            when (val res = repository.addTicketComment(profile, ticketId, ticketRequesterId, content, isInternal)) {
                is AppResult.Success -> Unit
                is AppResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun uploadAttachmentFromUri(ticketId: String, uri: Uri) {
        val profile = _uiState.value.currentProfile ?: return
        val ticketRequesterId = _uiState.value.selectedTicket?.requesterId
            ?: _uiState.value.tickets.firstOrNull { it.id == ticketId }?.requesterId
            ?: profile.id
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val context = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                val payload = readUriPayload(context, uri)
                    ?: return@withContext AppResult.Error("Não foi possível ler o arquivo selecionado.")
                repository.uploadTicketAttachment(
                    profile = profile,
                    ticketId = ticketId,
                    ticketRequesterId = ticketRequesterId,
                    originalFileName = payload.fileName,
                    mimeType = payload.mimeType,
                    bytes = payload.bytes
                )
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
        sector: String,
        location: String,
        ipAddress: String,
        responsibleName: String,
        specsSummary: String,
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
                sector, location, ipAddress, responsibleName, specsSummary,
                condition, status, warrantyUntil, notes
            )) {
                is AppResult.Success -> {
                    val label = res.data.patrimonyCode.ifBlank { res.data.identification }
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Equipamento $label cadastrado.") }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun updateAsset(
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
        notes: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.updateAsset(
                assetId, patrimonyCode, identification, type, manufacturer, model, serialNumber,
                sector, location, ipAddress, responsibleName, specsSummary,
                condition, status, warrantyUntil, notes
            )) {
                is AppResult.Success -> {
                    val label = res.data.patrimonyCode.ifBlank { res.data.identification }
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Equipamento $label atualizado.") }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun updateAssetStatus(assetId: String, status: AssetStatus, condition: AssetCondition) {
        viewModelScope.launch {
            when (val res = repository.updateAssetStatus(assetId, status, condition)) {
                is AppResult.Success -> _uiState.update { it.copy(infoMessage = "Situação do equipamento atualizada.") }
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
        }
    }

    fun markAllNotificationsRead() {
        val uid = _uiState.value.currentProfile?.id ?: return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(notifications = state.notifications.map { it.copy(isRead = true) })
            }
            repository.markAllNotificationsRead(uid)
        }
    }

    fun clearReadNotifications() {
        val uid = _uiState.value.currentProfile?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.clearReadNotifications(uid)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Notificações lidas removidas.",
                            notifications = it.notifications.filterNot { n -> n.isRead }
                        )
                    }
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
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.sendAdminNotification(actor, title, message, targetScope, targetUserId)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "Aviso enviado para ${res.data} destinatário(s)."
                        )
                    }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun revokeOwnDevice(deviceId: String) {
        viewModelScope.launch {
            when (val res = repository.revokeOwnDevice(deviceId)) {
                is AppResult.Success -> _uiState.update { it.copy(infoMessage = "Dispositivo revogado.") }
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
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.executeAdminAction(actor, action, targetUserId, newRole, deviceId, reason)) {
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
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun updateUserRank(targetUserId: String, newRank: MilitaryRank) {
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.updateUserRank(actor, targetUserId, newRank)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, infoMessage = "Identificação atualizada para ${newRank.code} e auditada.")
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun addSector(name: String) {
        val actor = _uiState.value.currentProfile ?: return
        val clean = name.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(actor, action = "ADD", name = clean)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"$clean\" adicionado ao catálogo.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun toggleSector(sector: SectorOption) {
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(actor, action = "TOGGLE", name = sector.name, sectorId = sector.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"${sector.name}\" atualizado.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteSector(sector: SectorOption) {
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.manageSector(actor, action = "DELETE", name = sector.name, sectorId = sector.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Setor \"${sector.name}\" removido.") }
                    refreshCatalogs()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun toggleRankActive(rank: RankCatalogItem) {
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val next = !rank.isActive
            when (val res = repository.toggleRankActive(actor, rank, next)) {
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

    fun dismissOptionalUpdateBanner() {
        val versionCode = _uiState.value.latestRelease?.versionCode ?: return
        _uiState.update { it.copy(dismissedOptionalUpdateVersion = versionCode) }
    }

    fun dismissAdminCandidateBanner() {
        val candidateCode = _uiState.value.adminCandidateVersionCode ?: return
        _uiState.update { it.copy(dismissedAdminCandidateVersion = candidateCode) }
    }

    fun publishAppRelease(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        releaseNotes: String,
        isMandatory: Boolean,
        sha256Checksum: String? = null,
        publishImmediately: Boolean = true,
        onSuccess: () -> Unit = {}
    ) {
        val actor = _uiState.value.currentProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = repository.publishAppRelease(
                actor = actor,
                versionCode = versionCode,
                versionName = versionName,
                downloadUrl = downloadUrl,
                releaseNotes = releaseNotes,
                isMandatory = isMandatory,
                sha256Checksum = sha256Checksum,
                publishImmediately = publishImmediately
            )) {
                is AppResult.Success -> {
                    val notifiedCount = res.data
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            dismissedAdminCandidateVersion = versionCode,
                            adminApkVerifyState = AdminApkVerifyState.Idle,
                            infoMessage = if (publishImmediately) {
                                "Atualização v$versionName (build $versionCode) publicada e notificada para $notifiedCount usuário(s)!"
                            } else {
                                "Rascunho v$versionName (build $versionCode) salvo aguardando publicação."
                            }
                        )
                    }
                    checkForAppUpdate(userInitiated = false)
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun verifyAdminApkUrl(downloadUrl: String, onVerified: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(adminApkVerifyState = AdminApkVerifyState.Checking) }
            appUpdateManager.verifyRemoteApk(downloadUrl)
                .onSuccess { check ->
                    _uiState.update {
                        it.copy(
                            adminApkVerifyState = AdminApkVerifyState.Verified(
                                sizeBytes = check.sizeBytes,
                                sha256Hex = check.sha256Hex
                            )
                        )
                    }
                    onVerified(check.sha256Hex)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            adminApkVerifyState = AdminApkVerifyState.Error(
                                err.message ?: "Não foi possível validar o link do APK."
                            )
                        )
                    }
                }
        }
    }

    fun clearAdminApkVerifyState() {
        _uiState.update { it.copy(adminApkVerifyState = AdminApkVerifyState.Idle) }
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

    fun loadChatRoom(roomId: String, silent: Boolean = false) {
        val profile = _uiState.value.currentProfile ?: return
        ActiveScreenTracker.activeChatRoomId = roomId
        chatRoomListenerJob?.cancel()
        chatRoomListenerJob = viewModelScope.launch {
            repository.observeChatMessages(roomId, profile).withRealtimeRetry().collect { messages ->
                _uiState.update { state ->
                    if (state.selectedChatRoom?.id == roomId) {
                        state.copy(selectedChatMessages = messages, isLoadingChatMessages = false)
                    } else state
                }
            }
        }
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
            val msgRes = repository.fetchChatMessages(roomId, profile)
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
        ActiveScreenTracker.activeChatRoomId = null
        chatRoomListenerJob?.cancel()
        chatRoomListenerJob = null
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
        stopRealtimeObservers()
        super.onCleared()
    }
}
