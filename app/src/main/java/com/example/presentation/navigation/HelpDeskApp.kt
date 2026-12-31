package com.example.presentation.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.BrassGold
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.TechnicalCyan
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.designsystem.EmptyStatePanel
import com.example.core.notifications.NotificationDestination
import com.example.core.notifications.PendingDeepLinkHolder
import com.example.domain.policy.RbacPolicy
import com.example.presentation.AuthGateState
import com.example.presentation.HelpDeskViewModel
import com.example.presentation.admin.AdminScreen
import com.example.presentation.auth.AccountStatusGateScreen
import com.example.presentation.auth.LoginScreen
import com.example.presentation.auth.RegistrationScreen
import com.example.presentation.chat.ChatHubScreen
import com.example.presentation.chat.ChatRoomScreen
import com.example.presentation.chat.CommunicationHubScreen
import com.example.presentation.chat.CommunicationSegment
import com.example.presentation.dashboard.DashboardScreen
import com.example.presentation.dashboard.UserDashboardScreen
import com.example.presentation.equipment.MyEquipmentScreen
import com.example.presentation.inventory.InventoryScreen
import com.example.presentation.inventory.MaintenanceListScreen
import com.example.presentation.inventory.QrCenterScreen
import com.example.presentation.notifications.NotificationsScreen
import com.example.presentation.profile.ProfileScreen
import com.example.presentation.reports.ReportsScreen
import com.example.presentation.tickets.CreateTicketWizardScreen
import com.example.presentation.tickets.TicketDetailScreen
import com.example.presentation.tickets.TicketFilterBucket
import com.example.presentation.tickets.TicketsListScreen
import com.example.presentation.update.UpdateModeScreen
import com.example.ui.theme.HelpDeskTheme

object Routes {
    const val HOME = "home"
    const val TICKETS = "tickets"
    const val CHATS = "chats"
    const val COMMUNICATION = "communication"
    const val CHAT_ROOM = "chat_room/{roomId}"
    const val INVENTORY = "inventory"
    const val MY_EQUIPMENT = "my_equipment"
    const val CREATE_TICKET = "create_ticket"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "profile"
    const val TICKET_DETAIL = "ticket_detail/{ticketId}"
    const val ADMIN = "admin"
    const val REPORTS = "reports"
    const val MAINTENANCE = "maintenance"
    const val QR_CENTER = "qr_center"

    fun ticketDetail(id: String) = "ticket_detail/$id"
    fun chatRoom(id: String) = "chat_room/$id"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val standardUserDestinations = listOf(
    BottomDestination(Routes.HOME, "Início", Icons.Filled.Home, Icons.Outlined.Home),
    BottomDestination(Routes.TICKETS, "Chamados", Icons.Filled.ConfirmationNumber, Icons.Outlined.ConfirmationNumber),
    BottomDestination(Routes.CHATS, "Chats", Icons.Filled.Forum, Icons.Outlined.Forum),
    BottomDestination(Routes.NOTIFICATIONS, "Alertas", Icons.Filled.Notifications, Icons.Outlined.Notifications),
    BottomDestination(Routes.PROFILE, "Perfil", Icons.Filled.Person, Icons.Outlined.Person)
)

private val staffDestinations = listOf(
    BottomDestination(Routes.HOME, "Início", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    BottomDestination(Routes.TICKETS, "Chamados", Icons.Filled.ConfirmationNumber, Icons.Outlined.ConfirmationNumber),
    BottomDestination(Routes.INVENTORY, "Inventário", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
    BottomDestination(Routes.COMMUNICATION, "Central", Icons.Filled.Forum, Icons.Outlined.Forum),
    BottomDestination(Routes.PROFILE, "Perfil", Icons.Filled.Person, Icons.Outlined.Person)
)

@Composable
fun HelpDeskApp(viewModel: HelpDeskViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appContext = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppForegrounded()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.attemptSilentGoogleBootstrap(appContext)
    }

    val forceMandatoryUpdate = uiState.hasAvailableUpdate && uiState.latestRelease?.isMandatory == true

    HelpDeskTheme(darkTheme = uiState.darkTheme) {
        if (uiState.isUpdateModeActive || forceMandatoryUpdate) {
            UpdateModeScreen(
                latestRelease = uiState.latestRelease,
                downloadState = uiState.updateDownloadState,
                onCheckAgain = { viewModel.checkForAppUpdate(userInitiated = true) },
                onStartDownload = viewModel::startUpdateDownload,
                onInstallUpdate = viewModel::installDownloadedUpdate,
                onRestartApp = viewModel::restartAppAfterUpdate,
                onExit = viewModel::exitUpdateMode
            )
            return@HelpDeskTheme
        }

        when (val gate = uiState.authState) {
            AuthGateState.Bootstrapping -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(NavyHeroTop, NavyDeep, NavyHeroBottom)))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = NavyHeroTop,
                            border = BorderStroke(2.dp, BrassGold.copy(alpha = 0.7f)),
                            shadowElevation = 8.dp
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_launcher_emblem_1797359976982),
                                contentDescription = "Brasão HELP DESK 4º DSup",
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Text(
                            text = "HELP DESK — 4º DSup",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Iniciando ambiente seguro STI...",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechnicalCyan
                        )
                        Spacer(Modifier.height(4.dp))
                        CircularProgressIndicator(
                            color = TechnicalCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            AuthGateState.Unauthenticated -> {
                LoginScreen(
                    isLoading = uiState.isLoading,
                    isOnline = uiState.isOnline,
                    rememberUser = uiState.rememberUser,
                    errorMessage = uiState.errorMessage,
                    infoMessage = uiState.infoMessage,
                    onRememberUserChange = { enabled ->
                        viewModel.setRememberUser(enabled, showFeedback = false)
                    },
                    onGoogleSignIn = { remember ->
                        viewModel.signInWithGoogle(appContext, remember)
                    },
                    onClearMessages = viewModel::clearMessages
                )
            }

            is AuthGateState.NeedsOnboarding -> {
                RegistrationScreen(
                    verifiedEmail = gate.email,
                    suggestedName = gate.suggestedName,
                    deviceMetadata = uiState.deviceMetadata,
                    sectors = uiState.sectors,
                    rankCatalog = uiState.rankCatalog,
                    isLoading = uiState.isLoading,
                    errorMessage = uiState.errorMessage,
                    onSubmitOnboarding = viewModel::completeOnboarding,
                    onClearMessages = viewModel::clearMessages,
                    onBack = viewModel::signOut
                )
            }

            is AuthGateState.RestrictedAccount -> {
                AccountStatusGateScreen(
                    profile = gate.profile,
                    isLoading = uiState.isLoading,
                    errorMessage = uiState.errorMessage,
                    infoMessage = uiState.infoMessage,
                    onRefreshStatus = viewModel::refreshAccountStatus,
                    onLogout = viewModel::signOut
                )
            }

            is AuthGateState.Authenticated -> {
                key(gate.profile.id) {
                    AuthenticatedShell(viewModel = viewModel, uiState = uiState)
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedShell(
    viewModel: HelpDeskViewModel,
    uiState: com.example.presentation.HelpDeskUiState
) {
    val profile = uiState.currentProfile
    val isStandardUser = RbacPolicy.isStandardUser(profile)
    val destinations = remember(isStandardUser) {
        if (isStandardUser) standardUserDestinations else staffDestinations
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showMainChrome = currentRoute in destinations.map { it.route }
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingTicketFilter by remember { mutableStateOf<TicketFilterBucket?>(null) }
    var selectedCommunicationSegment by remember { mutableStateOf(CommunicationSegment.CHATS) }

    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshNotificationStatus()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.infoMessage) {
        val msg = uiState.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    LaunchedEffect(uiState.errorMessage) {
        val msg = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    val pendingDeepLink by PendingDeepLinkHolder.pending.collectAsStateWithLifecycle()

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingDeepLink, profile?.id, profile?.role) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        val currentProfile = profile ?: return@LaunchedEffect
        if (!RbacPolicy.isOperational(currentProfile)) return@LaunchedEffect

        PendingDeepLinkHolder.consume()
        link.notificationId?.let { notifId ->
            viewModel.markNotificationRead(notifId)
        }

        when (val dest = link.destination) {
            is NotificationDestination.TicketDetail -> {
                navController.navigate(Routes.ticketDetail(dest.ticketId)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.ChatRoom -> {
                navController.navigate(Routes.chatRoom(dest.roomId)) {
                    launchSingleTop = true
                }
            }
            NotificationDestination.AdminPanel -> {
                if (RbacPolicy.canAccessAdminPanel(currentProfile)) {
                    navController.navigate(Routes.ADMIN) { launchSingleTop = true }
                } else {
                    navigateTopLevel(Routes.NOTIFICATIONS)
                }
            }
            NotificationDestination.AppUpdate -> {
                viewModel.enterUpdateMode()
            }
            NotificationDestination.NotificationsCenter -> {
                if (isStandardUser) {
                    navigateTopLevel(Routes.NOTIFICATIONS)
                } else {
                    selectedCommunicationSegment = CommunicationSegment.ALERTS
                    navigateTopLevel(Routes.COMMUNICATION)
                }
            }
            NotificationDestination.None -> Unit
        }
    }

    fun badgeCountFor(route: String): Int = when (route) {
        Routes.NOTIFICATIONS -> uiState.unreadNotificationsCount
        Routes.CHATS -> uiState.unreadChatNotificationsCount + uiState.openSupportDeskChatsCount
        Routes.COMMUNICATION -> uiState.unreadNotificationsCount + uiState.openSupportDeskChatsCount
        else -> 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showMainChrome && !useRail) {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = {
                                        DestinationIcon(
                                            dest = dest,
                                            selected = selected,
                                            unreadCount = badgeCountFor(dest.route)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            maxLines = 1,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showMainChrome && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Surface(
                                shape = CircleShape,
                                color = NavyHeroTop,
                                border = BorderStroke(1.5.dp, BrassGold.copy(alpha = 0.7f)),
                                modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_launcher_emblem_1797359976982),
                                    contentDescription = "HELP DESK 4º DSup",
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = badgeCountFor(dest.route)
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    enterTransition = { fadeIn(animationSpec = tween(200)) },
                    exitTransition = { fadeOut(animationSpec = tween(160)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                    popExitTransition = { fadeOut(animationSpec = tween(160)) },
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.HOME) {
                        if (isStandardUser) {
                            UserDashboardScreen(
                                uiState = uiState,
                                onRefresh = { viewModel.refreshOperationalData(silent = false) },
                                onOpenNewTicket = {
                                    viewModel.clearPendingTicketPrefill()
                                    navController.navigate(Routes.CREATE_TICKET)
                                },
                                onOpenNewTicketWithAsset = { asset ->
                                    viewModel.prepareTicketForAsset(asset)
                                    navController.navigate(Routes.CREATE_TICKET)
                                },
                                onOpenNewTicketWithCode = { code ->
                                    viewModel.prepareTicketWithCodeQuery(code)
                                    navController.navigate(Routes.CREATE_TICKET)
                                },
                                onOpenTicketsWithFilter = { bucket ->
                                    pendingTicketFilter = bucket
                                    navigateTopLevel(Routes.TICKETS)
                                },
                                onOpenTicketDetail = { navController.navigate(Routes.ticketDetail(it)) },
                                onOpenMyEquipment = { navController.navigate(Routes.MY_EQUIPMENT) },
                                onOpenProfile = { navigateTopLevel(Routes.PROFILE) },
                                onOpenChats = { navigateTopLevel(Routes.CHATS) },
                                onEnterUpdateMode = viewModel::enterUpdateMode,
                                onDismissOptionalUpdate = viewModel::dismissOptionalUpdateBanner
                            )
                        } else {
                            DashboardScreen(
                                uiState = uiState,
                                onRefresh = { viewModel.refreshOperationalData(silent = false) },
                                onOpenTicket = { navController.navigate(Routes.ticketDetail(it)) },
                                onOpenAdmin = { navController.navigate(Routes.ADMIN) },
                                onOpenReports = { navController.navigate(Routes.REPORTS) },
                                onOpenMaintenance = { navController.navigate(Routes.MAINTENANCE) },
                                onOpenQrCenter = { navController.navigate(Routes.QR_CENTER) },
                                onOpenTicketWithAsset = { asset ->
                                    viewModel.prepareTicketForAsset(asset)
                                    navController.navigate(Routes.CREATE_TICKET)
                                },
                                onOpenTicketWithCode = { code ->
                                    viewModel.prepareTicketWithCodeQuery(code)
                                    navController.navigate(Routes.CREATE_TICKET)
                                },
                                onCreateMaintenance = viewModel::createMaintenanceRecord,
                                onOpenChats = {
                                    selectedCommunicationSegment = CommunicationSegment.CHATS
                                    navigateTopLevel(Routes.COMMUNICATION)
                                },
                                onOpenStiTeamChat = {
                                    viewModel.openDefaultStiTeamRoom { room ->
                                        navController.navigate(Routes.chatRoom(room.id))
                                    }
                                },
                                onEnterUpdateMode = viewModel::enterUpdateMode,
                                onDismissOptionalUpdate = viewModel::dismissOptionalUpdateBanner,
                                onDismissAdminCandidate = viewModel::dismissAdminCandidateBanner,
                                onPublishAppRelease = viewModel::publishAppRelease
                            )
                        }
                    }
                    composable(Routes.CHATS) {
                        ChatHubScreen(
                            uiState = uiState,
                            onRefresh = { viewModel.refreshOperationalData(silent = false) },
                            onOpenChatRoom = { roomId -> navController.navigate(Routes.chatRoom(roomId)) },
                            onOpenTicketChat = { ticketId -> navController.navigate(Routes.ticketDetail(ticketId)) },
                            onOpenDefaultStiTeamRoom = {
                                viewModel.openDefaultStiTeamRoom { room ->
                                    navController.navigate(Routes.chatRoom(room.id))
                                }
                            },
                            onCreateSupportDeskChat = viewModel::createSupportDeskChat,
                            onCreateStiTeamChat = viewModel::createStiTeamChat
                        )
                    }
                    composable(Routes.COMMUNICATION) {
                        CommunicationHubScreen(
                            uiState = uiState,
                            selectedSegment = selectedCommunicationSegment,
                            onSelectSegment = { selectedCommunicationSegment = it },
                            onRefresh = { viewModel.refreshOperationalData(silent = false) },
                            onOpenChatRoom = { roomId -> navController.navigate(Routes.chatRoom(roomId)) },
                            onOpenTicket = { ticketId -> navController.navigate(Routes.ticketDetail(ticketId)) },
                            onOpenDefaultStiTeamRoom = {
                                viewModel.openDefaultStiTeamRoom { room ->
                                    navController.navigate(Routes.chatRoom(room.id))
                                }
                            },
                            onCreateSupportDeskChat = viewModel::createSupportDeskChat,
                            onCreateStiTeamChat = viewModel::createStiTeamChat,
                            onMarkNotificationRead = viewModel::markNotificationRead,
                            onMarkAllNotificationsRead = viewModel::markAllNotificationsRead,
                            onClearReadNotifications = viewModel::clearReadNotifications,
                            onOpenAdmin = {
                                if (RbacPolicy.canAccessAdminPanel(profile)) {
                                    navController.navigate(Routes.ADMIN)
                                }
                            },
                            onOpenUpdateMode = viewModel::enterUpdateMode,
                            onSendAdminNotification = viewModel::sendAdminNotification,
                            onSendTestNotification = viewModel::sendTestNotification,
                            onNotificationPermissionChanged = viewModel::refreshNotificationStatus
                        )
                    }
                    composable(Routes.CHAT_ROOM) { entry ->
                        val roomId = entry.arguments?.getString("roomId").orEmpty()
                        ChatRoomScreen(
                            roomId = roomId,
                            uiState = uiState,
                            onLoadRoom = viewModel::loadChatRoom,
                            onClearRoom = viewModel::clearSelectedChatRoom,
                            onSendMessage = viewModel::sendChatMessage,
                            onToggleStatus = viewModel::toggleChatRoomStatus,
                            onAssignToMe = viewModel::assignChatRoomToMe,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.TICKETS) {
                        TicketsListScreen(
                            uiState = uiState,
                            initialFilterBucket = pendingTicketFilter,
                            onConsumeInitialFilter = { pendingTicketFilter = null },
                            onSelectTicket = { navController.navigate(Routes.ticketDetail(it)) },
                            onOpenCreateWizard = {
                                viewModel.clearPendingTicketPrefill()
                                navController.navigate(Routes.CREATE_TICKET)
                            },
                            onOpenCreateWizardWithAsset = { asset ->
                                viewModel.prepareTicketForAsset(asset)
                                navController.navigate(Routes.CREATE_TICKET)
                            },
                            onOpenCreateWizardWithCode = { code ->
                                viewModel.prepareTicketWithCodeQuery(code)
                                navController.navigate(Routes.CREATE_TICKET)
                            }
                        )
                    }
                    composable(Routes.CREATE_TICKET) {
                        CreateTicketWizardScreen(
                            uiState = uiState,
                            initialAsset = uiState.pendingTicketAsset,
                            initialSearchQuery = uiState.pendingTicketSearchQuery,
                            onClearPrefill = viewModel::clearPendingTicketPrefill,
                            onSubmitTicket = { title, desc, cat, prio, sec, loc, asset, uris, proto, onCreated ->
                                viewModel.createTicket(
                                    title = title,
                                    description = desc,
                                    category = cat,
                                    priority = prio,
                                    sector = sec,
                                    location = loc,
                                    asset = asset,
                                    attachmentUris = uris,
                                    clientProtocol = proto,
                                    onSuccess = onCreated
                                )
                            },
                            onOpenCreatedTicket = { ticketId ->
                                viewModel.clearPendingTicketPrefill()
                                navController.popBackStack()
                                navController.navigate(Routes.ticketDetail(ticketId))
                            },
                            onClose = {
                                viewModel.clearPendingTicketPrefill()
                                navController.popBackStack()
                            }
                        )
                    }
                    composable(Routes.MY_EQUIPMENT) {
                        MyEquipmentScreen(
                            uiState = uiState,
                            onOpenTicket = { navController.navigate(Routes.ticketDetail(it)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.INVENTORY) {
                        if (isStandardUser) {
                            MyEquipmentScreen(
                                uiState = uiState,
                                onOpenTicket = { navController.navigate(Routes.ticketDetail(it)) },
                                onBack = { navigateTopLevel(Routes.HOME) }
                            )
                        } else {
                            InventoryScreen(
                                uiState = uiState,
                                onCreateAsset = viewModel::createAsset,
                                onUpdateAsset = viewModel::updateAsset,
                                onUpdateAssetStatus = viewModel::updateAssetStatus,
                                onCreateMaintenance = viewModel::createMaintenanceRecord,
                                onOpenQrCenter = { navController.navigate(Routes.QR_CENTER) },
                                onOpenTicketForAsset = { asset ->
                                    viewModel.prepareTicketForAsset(asset)
                                    navController.navigate(Routes.CREATE_TICKET)
                                }
                            )
                        }
                    }
                    composable(Routes.QR_CENTER) {
                        QrCenterScreen(
                            uiState = uiState,
                            onOpenTicketWizardForAsset = { asset ->
                                viewModel.prepareTicketForAsset(asset)
                                navController.navigate(Routes.CREATE_TICKET)
                            },
                            onOpenTicketWizardManual = { code ->
                                viewModel.prepareTicketWithCodeQuery(code)
                                navController.navigate(Routes.CREATE_TICKET)
                            },
                            onCreateAsset = viewModel::createAsset,
                            onCreateMaintenance = viewModel::createMaintenanceRecord,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.NOTIFICATIONS) {
                        NotificationsScreen(
                            uiState = uiState,
                            onMarkRead = viewModel::markNotificationRead,
                            onMarkAllRead = viewModel::markAllNotificationsRead,
                            onClearRead = viewModel::clearReadNotifications,
                            onRefresh = { viewModel.refreshOperationalData(silent = false) },
                            onOpenTicket = { navController.navigate(Routes.ticketDetail(it)) },
                            onOpenChatRoom = { roomId -> navController.navigate(Routes.chatRoom(roomId)) },
                            onOpenAdmin = {
                                if (RbacPolicy.canAccessAdminPanel(profile)) {
                                    navController.navigate(Routes.ADMIN)
                                }
                            },
                            onOpenUpdateMode = viewModel::enterUpdateMode,
                            onSendAdminNotification = viewModel::sendAdminNotification,
                            onSendTestNotification = viewModel::sendTestNotification,
                            onNotificationPermissionChanged = viewModel::refreshNotificationStatus
                        )
                    }
                    composable(Routes.PROFILE) {
                        ProfileScreen(
                            uiState = uiState,
                            onToggleDarkTheme = viewModel::toggleDarkTheme,
                            onToggleRememberUser = { enabled ->
                                viewModel.setRememberUser(enabled, showFeedback = true)
                            },
                            onOpenMyEquipment = { navController.navigate(Routes.MY_EQUIPMENT) },
                            onOpenAdmin = { navController.navigate(Routes.ADMIN) },
                            onOpenReports = { navController.navigate(Routes.REPORTS) },
                            onEnterUpdateMode = viewModel::enterUpdateMode,
                            onCheckAppUpdate = { viewModel.checkForAppUpdate(userInitiated = true) },
                            onUpdateProfile = viewModel::updateOwnProfile,
                            onRevokeDevice = viewModel::revokeOwnDevice,
                            onLogout = viewModel::signOut
                        )
                    }
                    composable(Routes.TICKET_DETAIL) { entry ->
                        val ticketId = entry.arguments?.getString("ticketId").orEmpty()
                        TicketDetailScreen(
                            ticketId = ticketId,
                            uiState = uiState,
                            onLoadDetails = viewModel::loadTicketDetails,
                            onUpdateStatus = viewModel::updateTicketStatus,
                            onAssignTechnician = viewModel::assignTicket,
                            onAddComment = viewModel::addTicketComment,
                            onUploadAttachment = viewModel::uploadAttachmentFromUri,
                            onDeleteTicket = viewModel::deleteTicket,
                            onAttachAsset = viewModel::attachAssetToTicket,
                            onRegisterMaintenance = viewModel::createMaintenanceRecord,
                            onBack = {
                                viewModel.clearSelectedTicket()
                                navController.popBackStack()
                            }
                        )
                    }
                    composable(Routes.ADMIN) {
                        if (RbacPolicy.canAccessAdminPanel(profile)) {
                            AdminScreen(
                                uiState = uiState,
                                onAdminAction = viewModel::executeAdminAction,
                                onUpdateRank = viewModel::updateUserRank,
                                onAddSector = viewModel::addSector,
                                onToggleSector = viewModel::toggleSector,
                                onDeleteSector = viewModel::deleteSector,
                                onToggleRankActive = viewModel::toggleRankActive,
                                onPublishAppRelease = viewModel::publishAppRelease,
                                onVerifyApkUrl = viewModel::verifyAdminApkUrl,
                                onClearApkVerify = viewModel::clearAdminApkVerifyState,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            EmptyStatePanel(
                                title = "Acesso restrito",
                                subtitle = "Este módulo está disponível apenas para administradores autorizados.",
                                actionLabel = "Voltar",
                                onAction = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Routes.REPORTS) {
                        if (RbacPolicy.canViewReports(profile)) {
                            ReportsScreen(
                                uiState = uiState,
                                onExportCsv = viewModel::exportCsvReport,
                                onExportPdf = viewModel::exportPdfReport,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            EmptyStatePanel(
                                title = "Acesso restrito",
                                subtitle = "Relatórios gerenciais são exclusivos da equipe técnica e administrativa.",
                                actionLabel = "Voltar",
                                onAction = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Routes.MAINTENANCE) {
                        if (RbacPolicy.canRegisterMaintenance(profile)) {
                            MaintenanceListScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            EmptyStatePanel(
                                title = "Acesso restrito",
                                subtitle = "O controle de manutenções é exclusivo da equipe STI.",
                                actionLabel = "Voltar",
                                onAction = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(
    dest: BottomDestination,
    selected: Boolean,
    unreadCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (unreadCount > 0) {
        BadgedBox(badge = { Badge { Text(unreadCount.coerceAtMost(99).toString()) } }) {
            Icon(imageVector = icon, contentDescription = dest.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = dest.label)
    }
}
