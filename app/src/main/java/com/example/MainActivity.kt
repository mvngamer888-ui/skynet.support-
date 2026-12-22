package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.UiState
import com.example.data.repository.SkynetRepository
import com.example.ui.SkynetViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.BillingCustomersScreen
import com.example.ui.screens.PackagesScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SupportTicketsScreen
import com.example.ui.screens.TeamAndLinksScreen
import com.example.ui.theme.SkynetBroadbandTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        val firebaseReady = com.google.firebase.FirebaseApp.getApps(this).isNotEmpty()
        setContent {
            SkynetBroadbandTheme {
                if (firebaseReady) {
                    SkynetAppRoot()
                } else {
                    androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Firebase সেটআপ বাকি আছে",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "এই APK-তে Firebase configuration নেই। google-services.json ফাইলটি app/ ফোল্ডারে যোগ করে আবার build করুন।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private data class NavDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val destinations = listOf(
    NavDestination(R.string.nav_tickets, Icons.Filled.SupportAgent, Icons.Outlined.SupportAgent, "tab_tickets"),
    NavDestination(R.string.nav_packages, Icons.Filled.Speed, Icons.Outlined.Speed, "tab_packages"),
    NavDestination(R.string.nav_billing, Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong, "tab_billing"),
    NavDestination(R.string.nav_links, Icons.Filled.Groups, Icons.Outlined.Groups, "tab_team_links"),
    NavDestination(R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person, "tab_profile")
)

@Composable
fun SkynetAppRoot(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            SkynetMainShell(
                currentUserId = user.uid,
                currentUserEmail = user.email?.trim()?.lowercase().orEmpty(),
                currentUserDisplayName = user.displayName
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkynetMainShell(
    currentUserId: String,
    currentUserEmail: String,
    currentUserDisplayName: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SkynetViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val appContext = context.applicationContext
                val dbId = appContext.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                SkynetViewModel(
                    appContext = appContext,
                    repository = SkynetRepository(db),
                    currentUserId = currentUserId,
                    currentUserEmail = currentUserEmail,
                    currentUserDisplayName = currentUserDisplayName
                )
            }
        }
    )

    val workspaceState by viewModel.workspaceState.collectAsStateWithLifecycle()
    val teamMembersState by viewModel.teamMembersState.collectAsStateWithLifecycle()
    val packagesState by viewModel.packagesState.collectAsStateWithLifecycle()
    val ticketsState by viewModel.ticketsState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val currentWorkspace = (workspaceState as? UiState.Success)?.data
    val currentMember = (teamMembersState as? UiState.Success)?.data
        ?.firstOrNull { member ->
            member.email.equals(currentUserEmail, ignoreCase = true) ||
                member.loginEmail.equals(currentUserEmail, ignoreCase = true)
        }
    // কর্মচারীরা সাপোর্ট, বিলিং ও প্রোফাইল ট্যাব দেখতে পারবেন।
    val restrictedEmployeeTabs = currentWorkspace != null && !viewModel.isAdmin(currentWorkspace)
    val visibleDestinations = destinations.withIndex().filter {
        !restrictedEmployeeTabs || it.index == 0 || it.index == 2 || it.index == 4
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(id = R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val ws = (workspaceState as? UiState.Success)?.data
                            if (ws != null) {
                                Text(
                                    text = if (viewModel.isAdmin(ws)) "Admin • ${ws.memberEmails.size} জন টিম" else "কর্মচারী • সাপোর্ট টিকেট",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    actions = {
                        Text(
                            text = "by Riyan",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail && visibleDestinations.size > 1) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        visibleDestinations.forEach { (index, dest) ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == index) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(id = dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(id = dest.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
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
                if (useRail && visibleDestinations.size > 1) {
                    NavigationRail {
                        Spacer(modifier = Modifier.size(12.dp))
                        visibleDestinations.forEach { (index, dest) ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == index) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(id = dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(id = dest.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (val wsState = workspaceState) {
                        is UiState.Loading -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Skynet সাপোর্ট সিস্টেম লোড হচ্ছে...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        is UiState.Error -> {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .widthIn(max = 420.dp)
                                    .padding(24.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = wsState.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(onClick = { viewModel.bootstrapWorkspace() }) {
                                        Text("আবার চেষ্টা করুন")
                                    }
                                }
                            }
                        }

                        is UiState.Success -> {
                            val workspace = wsState.data
                            val isAdmin = viewModel.isAdmin(workspace)
                            val teamMembers = (teamMembersState as? UiState.Success)?.data ?: emptyList()
                            val packages = (packagesState as? UiState.Success)?.data ?: emptyList()
                            val tickets = (ticketsState as? UiState.Success)?.data ?: emptyList()
                            val customers = (customersState as? UiState.Success)?.data ?: emptyList()

                            when (selectedTab) {
                                0 -> SupportTicketsScreen(
                                    tickets = tickets,
                                    teamMembers = teamMembers,
                                    isAdmin = isAdmin,
                                    currentMemberId = currentMember?.id.orEmpty(),
                                    currentUserEmail = currentUserEmail,
                                    onCreateTicket = viewModel::createTicket,
                                    onAssignTicket = viewModel::assignTicket,
                                    onShareTicket = viewModel::shareTicketWithMember,
                                    onUpdateStatus = viewModel::updateTicketStatus,
                                    onDeleteTicket = viewModel::deleteTicket,
                                    onOpenTeamTab = { selectedTab = 3 }
                                )

                                1 -> PackagesScreen(
                                    workspace = workspace,
                                    packages = packages,
                                    isAdmin = isAdmin,
                                    onSavePackage = viewModel::savePackage,
                                    onDeletePackage = viewModel::deletePackage,
                                    onUpdateInstallationFee = { newFee ->
                                        viewModel.updateWorkspaceSettings(
                                            businessName = workspace.businessName,
                                            whatsappNumber = workspace.whatsappNumber,
                                            paymentNumber = workspace.paymentNumber,
                                            facebookPageUrl = workspace.facebookPageUrl,
                                            installationFee = newFee
                                        )
                                    }
                                )

                                2 -> BillingCustomersScreen(
                                    workspace = workspace,
                                    customers = customers,
                                    packages = packages,
                                    isAdmin = isAdmin,
                                    onSaveCustomer = viewModel::saveCustomer,
                                    onToggleBillStatus = viewModel::toggleCustomerBillStatus,
                                    onRecordReminderSent = viewModel::recordBillReminderSent,
                                    onDeleteCustomer = viewModel::deleteCustomer
                                )

                                3 -> TeamAndLinksScreen(
                                    workspace = workspace,
                                    teamMembers = teamMembers,
                                    tickets = tickets,
                                    packages = packages,
                                    isAdmin = isAdmin,
                                    currentUserEmail = currentUserEmail,
                                    onSaveLinks = { bName, waNum, payNum, fbUrl ->
                                        viewModel.updateWorkspaceSettings(
                                            businessName = bName,
                                            whatsappNumber = waNum,
                                            paymentNumber = payNum,
                                            facebookPageUrl = fbUrl,
                                            installationFee = workspace.installationFee
                                        )
                                    },
                                    onSaveTeamMember = viewModel::saveTeamMember,
                                    onDeleteTeamMember = viewModel::deleteTeamMember,
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    onSignOutClick = {
                                        signOut(credentialManager, scope)
                                    }
                                )

                                4 -> ProfileScreen(
                                    member = teamMembers.firstOrNull { member ->
                                        member.email.equals(currentUserEmail, ignoreCase = true) ||
                                            member.loginEmail.equals(currentUserEmail, ignoreCase = true)
                                    },
                                    currentUserEmail = currentUserEmail,
                                    onSaveProfile = viewModel::updateTeamMemberProfile
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
