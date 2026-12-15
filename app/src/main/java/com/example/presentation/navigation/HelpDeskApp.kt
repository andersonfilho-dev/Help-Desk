package com.example.presentation.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.presentation.AuthGateState
import com.example.presentation.HelpDeskViewModel
import com.example.presentation.admin.AdminScreen
import com.example.presentation.auth.AccountStatusGateScreen
import com.example.presentation.auth.LoginScreen
import com.example.presentation.auth.RegistrationScreen
import com.example.presentation.dashboard.DashboardScreen
import com.example.presentation.inventory.InventoryScreen
import com.example.presentation.inventory.MaintenanceListScreen
import com.example.presentation.notifications.NotificationsScreen
import com.example.presentation.profile.ProfileScreen
import com.example.presentation.reports.ReportsScreen
import com.example.presentation.tickets.TicketDetailScreen
import com.example.presentation.tickets.TicketsListScreen
import com.example.presentation.update.UpdateModeScreen
import com.example.ui.theme.HelpDeskTheme

object Routes {
    const val HOME = "home"
    const val TICKETS = "tickets"
    const val INVENTORY = "inventory"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "profile"
    const val TICKET_DETAIL = "ticket_detail/{ticketId}"
    const val ADMIN = "admin"
    const val REPORTS = "reports"
    const val MAINTENANCE = "maintenance"

    fun ticketDetail(id: String) = "ticket_detail/$id"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val mainDestinations = listOf(
    BottomDestination(Routes.HOME, "Início", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    BottomDestination(Routes.TICKETS, "Chamados", Icons.Filled.ConfirmationNumber, Icons.Outlined.ConfirmationNumber),
    BottomDestination(Routes.INVENTORY, "Inventário", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
    BottomDestination(Routes.NOTIFICATIONS, "Alertas", Icons.Filled.Notifications, Icons.Outlined.Notifications),
    BottomDestination(Routes.PROFILE, "Perfil", Icons.Filled.Person, Icons.Outlined.Person)
)

@Composable
fun HelpDeskApp(viewModel: HelpDeskViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showRegister by remember { mutableStateOf(false) }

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
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            AuthGateState.Unauthenticated -> {
                if (showRegister) {
                    RegistrationScreen(
                        deviceMetadata = uiState.deviceMetadata,
                        sectors = uiState.sectors,
                        rankCatalog = uiState.rankCatalog,
                        isLoading = uiState.isLoading,
                        errorMessage = uiState.errorMessage,
                        onSubmitRegistration = { bond, rank, warName, fullName, email, pass, sector, termsAccepted, onSubmittedWithoutSession ->
                            viewModel.signUp(
                                bond = bond,
                                rank = rank,
                                warName = warName,
                                fullName = fullName,
                                email = email,
                                password = pass,
                                sector = sector,
                                termsAccepted = termsAccepted,
                                onCompletedWithoutSession = onSubmittedWithoutSession
                            )
                        },
                        onClearMessages = viewModel::clearMessages,
                        onBack = {
                            viewModel.clearMessages()
                            showRegister = false
                        }
                    )
                } else {
                    LoginScreen(
                        isLoading = uiState.isLoading,
                        isOnline = uiState.isOnline,
                        errorMessage = uiState.errorMessage,
                        infoMessage = uiState.infoMessage,
                        onSignIn = viewModel::signIn,
                        onRecoverPassword = viewModel::recoverPassword,
                        onNavigateToRegister = {
                            viewModel.clearMessages()
                            showRegister = true
                        },
                        onClearMessages = viewModel::clearMessages
                    )
                }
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
                AuthenticatedShell(viewModel = viewModel, uiState = uiState)
            }
        }
    }
}

@Composable
private fun AuthenticatedShell(
    viewModel: HelpDeskViewModel,
    uiState: com.example.presentation.HelpDeskUiState
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showMainChrome = currentRoute in mainDestinations.map { it.route }
    val snackbarHostState = remember { SnackbarHostState() }

    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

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

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showMainChrome && !useRail) {
                    NavigationBar {
                        mainDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = if (dest.route == Routes.NOTIFICATIONS) uiState.unreadNotificationsCount else 0
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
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
                    NavigationRail {
                        mainDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = if (dest.route == Routes.NOTIFICATIONS) uiState.unreadNotificationsCount else 0
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.HOME) {
                        DashboardScreen(
                            uiState = uiState,
                            onRefresh = { viewModel.refreshOperationalData(silent = false) },
                            onOpenTicket = { navController.navigate(Routes.ticketDetail(it)) },
                            onOpenAdmin = { navController.navigate(Routes.ADMIN) },
                            onOpenReports = { navController.navigate(Routes.REPORTS) },
                            onOpenMaintenance = { navController.navigate(Routes.MAINTENANCE) },
                            onEnterUpdateMode = viewModel::enterUpdateMode
                        )
                    }
                    composable(Routes.TICKETS) {
                        TicketsListScreen(
                            uiState = uiState,
                            onSelectTicket = { navController.navigate(Routes.ticketDetail(it)) },
                            onCreateTicket = { title, desc, category, priority, location, asset, attachments, onSuccess ->
                                viewModel.createTicket(title, desc, category, priority, location, asset, attachments, onSuccess)
                            }
                        )
                    }
                    composable(Routes.INVENTORY) {
                        InventoryScreen(
                            uiState = uiState,
                            onCreateAsset = viewModel::createAsset,
                            onUpdateAssetStatus = viewModel::updateAssetStatus,
                            onCreateMaintenance = viewModel::createMaintenanceRecord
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
                            onOpenAdmin = { navController.navigate(Routes.ADMIN) },
                            onOpenUpdateMode = viewModel::enterUpdateMode,
                            onSendAdminNotification = viewModel::sendAdminNotification
                        )
                    }
                    composable(Routes.PROFILE) {
                        ProfileScreen(
                            uiState = uiState,
                            onToggleDarkTheme = viewModel::toggleDarkTheme,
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
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.ADMIN) {
                        AdminScreen(
                            uiState = uiState,
                            onAdminAction = viewModel::executeAdminAction,
                            onUpdateRank = viewModel::updateUserRank,
                            onAddSector = viewModel::addSector,
                            onToggleSector = viewModel::toggleSector,
                            onDeleteSector = viewModel::deleteSector,
                            onToggleRankActive = viewModel::toggleRankActive,
                            onPublishAppRelease = viewModel::publishAppRelease,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.REPORTS) {
                        ReportsScreen(
                            uiState = uiState,
                            onExportCsv = viewModel::exportCsvReport,
                            onExportPdf = viewModel::exportPdfReport,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.MAINTENANCE) {
                        MaintenanceListScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() }
                        )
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
