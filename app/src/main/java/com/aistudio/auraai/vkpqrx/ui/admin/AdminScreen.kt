package Shabaz.aura.ai.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.HarnessApp
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import kotlinx.coroutines.launch

@Composable
fun AdminScreen(
    initialTabName: String = "",
    initialSupportConversationId: String? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as HarnessApp
    val auth = app.container.auth
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val firebaseUid = auth.firebaseAuth.currentUser?.uid
    var ownerCheckComplete by remember(firebaseUid) { mutableStateOf(false) }
    var isOwner by remember(firebaseUid) { mutableStateOf(false) }
    var ownerCheckError by remember(firebaseUid) { mutableStateOf<String?>(null) }

    LaunchedEffect(firebaseUid) {
        val firebaseUser = auth.firebaseAuth.currentUser
        isOwner = firebaseUser?.email.equals(ADMIN_EMAIL, ignoreCase = true) &&
            firebaseUser?.isEmailVerified == true
        ownerCheckError = when {
            firebaseUser == null -> "Sign in with the verified Head Owner account."
            !firebaseUser.isEmailVerified -> "Verify the Head Owner email address before opening this dashboard."
            else -> "This dashboard is available only to the verified Head Owner account."
        }
        ownerCheckComplete = true
    }

    if (!ownerCheckComplete) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    androidx.compose.material3.CircularProgressIndicator()
                    Text(
                        "Checking the verified owner account",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    if (!isOwner) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AdminPalette.Crimson.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = AdminPalette.Crimson,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Text(
                        text = "Access denied",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = ownerCheckError
                            ?: "This dashboard is available only to the permanently bound Head Owner account.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onBack, shape = RoundedCornerShape(12.dp)) {
                        Text("Back")
                    }
                }
            }
        }
        return
    }

    val cloud = remember { AuraCloudRepository() }
    val diagnosticRepo = remember { Shabaz.aura.ai.data.diagnostics.AuraDiagnosticRepository() }
    val isLive by remember { AuraRealtimeDatabase.observeConnected() }
        .collectAsStateWithLifecycle(initialValue = false)

    val adminUnreadSupport by remember(app) { app.container.support.observeTotalUnreadCountForAdmin() }
        .collectAsStateWithLifecycle(initialValue = 0)

    var selectedTab by remember {
        mutableStateOf(
            when {
                initialTabName.equals("themes", ignoreCase = true) -> 13
                initialTabName.equals("chats", ignoreCase = true) || !initialSupportConversationId.isNullOrBlank() -> 11
                else -> 0
            },
        )
    }
    LaunchedEffect(initialTabName, initialSupportConversationId) {
        when {
            initialTabName.equals("themes", ignoreCase = true) -> selectedTab = 13
            initialTabName.equals("chats", ignoreCase = true) || !initialSupportConversationId.isNullOrBlank() -> selectedTab = 11
        }
    }

    var showBroadcastComposer by remember { mutableStateOf(false) }
    var managedUser by remember { mutableStateOf<AuraCloudRepository.UserProfile?>(null) }
    var selectedReport by remember { mutableStateOf<Shabaz.aura.ai.data.diagnostics.DiagnosticReport?>(null) }

    managedUser?.let { target ->
        AuraManageUserScreen(
            initialUser = target,
            cloud = cloud,
            onBack = { managedUser = null },
        )
        return
    }

    selectedReport?.let { report ->
        DiagnosticDetailScreen(
            initialReport = report,
            diagnosticRepo = diagnosticRepo,
            cloud = cloud,
            onOpenUserManagement = { user ->
                selectedReport = null
                managedUser = user
            },
            onBack = { selectedReport = null },
        )
        return
    }

    val tabs = remember(adminUnreadSupport) {
        val chatsLabel = if (adminUnreadSupport > 0) "Chats ($adminUnreadSupport)" else "Chats"
        listOf(
            AdminTabItem("Overview", Icons.Rounded.Dashboard, "admin_tab_overview"),
            AdminTabItem("Live Control", Icons.Rounded.Bolt, "admin_tab_live_control"),
            AdminTabItem("Users", Icons.Rounded.Group, "admin_tab_users"),
            AdminTabItem("Analytics", Icons.Rounded.Analytics, "admin_tab_analytics"),
            AdminTabItem("Broadcasts", Icons.Rounded.Campaign, "admin_tab_broadcasts"),
            AdminTabItem("Routing", Icons.Rounded.Hub, "admin_tab_routing"),
            AdminTabItem("Settings", Icons.Rounded.Settings, "admin_tab_settings"),
            AdminTabItem("Audit", Icons.Rounded.History, "admin_tab_audit"),
            AdminTabItem("Locks", Icons.Rounded.Lock, "admin_tab_locks"),
            AdminTabItem("Appeals", Icons.Rounded.Gavel, "admin_tab_appeals"),
            AdminTabItem("Bugs & Errors", Icons.Rounded.BugReport, "admin_tab_bugs"),
            AdminTabItem(chatsLabel, Icons.Rounded.SupportAgent, "admin_tab_chats"),
            AdminTabItem("App Updates", Icons.Rounded.SystemUpdate, "admin_tab_updates"),
            AdminTabItem("Themes", Icons.Rounded.Palette, "admin_tab_themes"),
            AdminTabItem("Admin Access", Icons.Rounded.Shield, "admin_tab_access"),
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { Shabaz.aura.ai.ui.common.SwipeDismissibleSnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                AdminHeaderBar(
                    adminEmail = ADMIN_EMAIL,
                    isLive = isLive,
                    onBack = onBack,
                    onOpenBroadcast = { showBroadcastComposer = true },
                )
                AdminTabStrip(
                    tabs = tabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (selectedTab) {
                0 -> OverviewTab(
                    cloud = cloud,
                    scope = scope,
                    isLive = isLive,
                    onNavigateTab = { selectedTab = it },
                    onOpenBroadcast = { showBroadcastComposer = true },
                )
                1 -> LiveControlTab(
                    cloud = cloud,
                    scope = scope,
                    isLive = isLive,
                    onOpenBroadcast = { showBroadcastComposer = true },
                    onNavigateLocks = { selectedTab = 8 },
                )
                2 -> UsersTab(cloud = cloud, scope = scope, onOpenManageUser = { managedUser = it })
                3 -> AnalyticsTab(cloud = cloud, scope = scope)
                4 -> AnnouncementsTab(
                    cloud = cloud,
                    scope = scope,
                    onOpenComposer = { showBroadcastComposer = true },
                )
                5 -> RoutingTab(cloud = cloud, scope = scope)
                6 -> SettingsTab(cloud = cloud, scope = scope)
                7 -> AuditTab(cloud = cloud, scope = scope)
                8 -> FeaturesLockedTab(cloud = cloud, scope = scope)
                9 -> AdminAppealsTab(
                    scope = scope,
                    onFeedback = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                )
                10 -> AdminBugsTab(
                    diagnosticRepo = diagnosticRepo,
                    onOpenReport = { report -> selectedReport = report },
                )
                11 -> AdminSupportTab(
                    scope = scope,
                    initialConversationId = initialSupportConversationId,
                    onFeedback = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                )
                12 -> AdminAppUpdatesTab(
                    scope = scope,
                    onFeedback = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                )
                13 -> Shabaz.aura.ai.ui.admin.theme.AdminThemesTab(
                    scope = scope,
                    onFeedback = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                )
                14 -> Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Delegated admin roles and invitations require Firebase Cloud Functions. " +
                            "They are unavailable on the Spark plan; the verified owner account still has " +
                            "access to the rest of this dashboard.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (showBroadcastComposer) {
        BroadcastPopupComposerDialog(
            cloud = cloud,
            scope = scope,
            onDismiss = { showBroadcastComposer = false },
            onSent = { message ->
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }
}
