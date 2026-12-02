package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleAuthHelper
import com.example.data.drive.DriveAuthOutcome
import com.example.data.drive.GoogleDriveService
import com.example.data.firestore.SprintDockRepository
import com.example.data.model.SyncMetadata
import com.example.data.notifications.SprintNotificationManager
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.TaskDetailScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.SprintDockTheme
import com.example.viewmodel.SprintDockViewModel
import com.example.viewmodel.UiState
import com.google.android.gms.auth.api.identity.Identity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("Sprints", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    TASKS("Tasks", Icons.Rounded.Checklist, Icons.Outlined.Checklist),
    MESSAGES("Chat", Icons.Rounded.Forum, Icons.Outlined.Forum),
    CALENDAR("Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    PROFILE("Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching { SprintNotificationManager.ensureChannels(this) }
        setContent {
            SprintDockTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val firebaseReady = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
    }

    if (!firebaseReady) {
        FirebaseConfigMissingScreen()
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedSprintDockApp(currentUserId = user.uid)
        }
    }
}

@Composable
private fun FirebaseConfigMissingScreen() {
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = "Firebase configuration missing",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "Firebase Config Missing in APK",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "This APK was built without app/google-services.json, so Firebase Auth and Firestore could not start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Fix: Copy app/google-services.json from AI Studio into your GitHub repository secret named GOOGLE_SERVICES_JSON, re-run the Build SprintDock Android APK workflow, and reinstall the new APK.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedSprintDockApp(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val driveService = remember { GoogleDriveService() }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: SprintDockViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = SprintDockRepository.createConfiguredFirestore(databaseId)
                SprintDockViewModel(
                    repository = SprintDockRepository(db),
                    driveService = driveService,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val teamsState by viewModel.teams.collectAsStateWithLifecycle()
    val membersState by viewModel.teamMembers.collectAsStateWithLifecycle()
    val taskListsState by viewModel.taskLists.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasks.collectAsStateWithLifecycle()
    val threadsState by viewModel.directThreads.collectAsStateWithLifecycle()
    val calendarState by viewModel.calendarEvents.collectAsStateWithLifecycle()
    val attachmentsState by viewModel.selectedTaskAttachments.collectAsStateWithLifecycle()
    val bugReportsState by viewModel.selectedTaskBugReports.collectAsStateWithLifecycle()
    val messagesState by viewModel.selectedThreadMessages.collectAsStateWithLifecycle()

    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val currentCategory by viewModel.currentMemberCategory.collectAsStateWithLifecycle()
    val offlineMode by viewModel.offlineModeEnabled.collectAsStateWithLifecycle()
    val driveAccessToken by viewModel.driveAccessToken.collectAsStateWithLifecycle()
    val uploadingMedia by viewModel.uploadingMedia.collectAsStateWithLifecycle()
    val syncingDriveMedia by viewModel.syncingDriveMedia.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploads.collectAsStateWithLifecycle()
    val selectedTaskId by viewModel.selectedTaskId.collectAsStateWithLifecycle()
    val selectedThreadId by viewModel.selectedThreadId.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var focusedListId by remember { mutableStateOf<String?>(null) }
    var showAdminDashboard by remember { mutableStateOf(false) }

    LaunchedEffect(isAdmin) {
        if (!isAdmin && showAdminDashboard) {
            showAdminDashboard = false
        }
    }

    // Google Play Services AuthorizationClient consent resolution launcher for Google Drive API
    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            runCatching {
                val authResult = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(activityResult.data)
                viewModel.setDriveAccessToken(authResult.accessToken, context)
            }.onFailure { err ->
                viewModel.postBanner(err.localizedMessage ?: "Google Drive consent incomplete")
            }
        } else {
            viewModel.postBanner("Google Drive authorization cancelled.")
        }
    }

    val connectGoogleDrive: () -> Unit = {
        val activity = context as? Activity
        if (activity == null) {
            viewModel.postBanner("Activity required to authorize Google Drive.")
        } else {
            scope.launch {
                when (val outcome = driveService.requestDriveAuthorization(activity)) {
                    is DriveAuthOutcome.Authorized -> {
                        viewModel.setDriveAccessToken(outcome.accessToken, context)
                    }
                    is DriveAuthOutcome.NeedsConsent -> {
                        val pendingIntent = outcome.result.pendingIntent
                        if (pendingIntent != null) {
                            driveConsentLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } else {
                            viewModel.postBanner("Drive consent prompt unavailable on this device.")
                        }
                    }
                    is DriveAuthOutcome.Error -> {
                        viewModel.postBanner(outcome.message)
                    }
                }
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val profile = (profileState as? UiState.Success)?.data
    val teams = (teamsState as? UiState.Success)?.data.orEmpty()
    val activeTeam = teams.firstOrNull { it.id == profile?.activeTeamId } ?: teams.firstOrNull()
    val teamMembers = (membersState as? UiState.Success)?.data.orEmpty()
    val taskLists = (taskListsState as? UiState.Success)?.data?.items.orEmpty()
    val tasks = (tasksState as? UiState.Success)?.data?.items.orEmpty()
    val threads = (threadsState as? UiState.Success)?.data.orEmpty()
    val events = (calendarState as? UiState.Success)?.data.orEmpty()
    val attachments = (attachmentsState as? UiState.Success)?.data.orEmpty()
    val bugReports = (bugReportsState as? UiState.Success)?.data.orEmpty()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val syncMeta = (tasksState as? UiState.Success)?.data?.syncMetadata ?: SyncMetadata()
    val driveConnected = !driveAccessToken.isNullOrBlank()

    val selectedTask = tasks.firstOrNull { it.id == selectedTaskId }
    val selectedThread = threads.firstOrNull { it.id == selectedThreadId }

    // Fire a targeted push notification when another teammate mentions the current user in chat
    val seenMentionIds = remember(currentUserId) { mutableSetOf<String>() }
    LaunchedEffect(messages, profile?.deviceNotificationsEnabled, profile?.notifyOnDirectMessages) {
        if (messages.isEmpty()) return@LaunchedEffect
        val notifyEnabled = profile?.deviceNotificationsEnabled == true && profile.notifyOnDirectMessages
        val latestIncomingMention = messages.lastOrNull { msg ->
            msg.id.isNotBlank() &&
                msg.senderId != currentUserId &&
                currentUserId in msg.mentionedUids &&
                msg.id !in seenMentionIds
        }
        messages.forEach { if (it.id.isNotBlank()) seenMentionIds.add(it.id) }
        if (latestIncomingMention != null && notifyEnabled) {
            SprintNotificationManager.postMessageNotification(
                context = context,
                sender = "${latestIncomingMention.senderName} mentioned you",
                body = latestIncomingMention.text.take(180)
            )
        }
    }

    // Full-screen Task Detail overlay with BackHandler
    if (selectedTask != null) {
        TaskDetailScreen(
            currentUserId = currentUserId,
            isAdmin = isAdmin,
            currentCategory = currentCategory,
            task = selectedTask,
            attachments = attachments,
            bugReports = bugReports,
            driveConnected = driveConnected,
            driveAccessToken = driveAccessToken,
            uploadingMedia = uploadingMedia,
            syncingDriveMedia = syncingDriveMedia,
            snackbarHostState = snackbarHostState,
            onBack = { viewModel.selectTask(null) },
            onConnectDrive = connectGoogleDrive,
            onRefreshFromDrive = { viewModel.syncTaskMediaFromDrive(selectedTask) },
            onStatusChange = { newStatus -> viewModel.updateTaskStatus(context, selectedTask, newStatus) },
            onUpdateDescription = { desc -> viewModel.updateTaskDescription(selectedTask.id, desc) },
            onAttachMedia = { uri, type -> viewModel.attachMediaToTask(context, selectedTask, uri, type) },
            onSubmitQaBugReport = { severity, summary, repro, reqChanges, uri, mediaType, sendEmail ->
                viewModel.submitQaBugReport(
                    context = context,
                    task = selectedTask,
                    severity = severity,
                    summary = summary,
                    reproSteps = repro,
                    requestChanges = reqChanges,
                    attachedMediaUri = uri,
                    attachedMediaType = mediaType,
                    sendEmailNotice = sendEmail
                )
            },
            onToggleBugResolved = { report -> viewModel.toggleBugReportResolved(selectedTask, report) },
            onDeleteTask = { viewModel.deleteTask(selectedTask.id) { viewModel.selectTask(null) } }
        )
        return
    }

    // Full-screen Admin Dashboard overlay (Default & Promoted Admins only) with BackHandler
    if (showAdminDashboard && isAdmin) {
        AdminDashboardScreen(
            currentUserId = currentUserId,
            profile = profile,
            activeTeam = activeTeam,
            teamMembers = teamMembers,
            taskLists = taskLists,
            tasks = tasks,
            snackbarHostState = snackbarHostState,
            onBack = { showAdminDashboard = false },
            onSetMemberAdmin = { member, makeAdmin ->
                viewModel.toggleMemberAdmin(member, makeAdmin)
            },
            onUpdateMemberCategory = { member, category ->
                viewModel.updateMemberCategoryByAdmin(member, category)
            },
            onOpenTaskList = { listId ->
                focusedListId = listId
                showAdminDashboard = false
                currentTab = MainTab.TASKS
            },
            onCopyTeamCodeFeedback = { msg -> viewModel.postBanner(msg) }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail && selectedThread == null) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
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
                if (useNavigationRail && selectedThread == null) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                        if (isAdmin) {
                            NavigationRailItem(
                                selected = showAdminDashboard,
                                onClick = { showAdminDashboard = true },
                                icon = {
                                    Icon(
                                        imageVector = if (showAdminDashboard) {
                                            Icons.Rounded.AdminPanelSettings
                                        } else {
                                            Icons.Outlined.AdminPanelSettings
                                        },
                                        contentDescription = "Admin Dashboard"
                                    )
                                },
                                label = { Text("Admin") },
                                modifier = Modifier.testTag("rail_tab_admin")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 860.dp)
                    ) {
                        when (currentTab) {
                            MainTab.DASHBOARD -> DashboardScreen(
                                currentUserId = currentUserId,
                                isAdmin = isAdmin,
                                currentCategory = currentCategory,
                                profile = profile,
                                activeTeam = activeTeam,
                                teamMembers = teamMembers,
                                taskLists = taskLists,
                                tasks = tasks,
                                upcomingEvents = events.filter { it.startTimeMillis >= System.currentTimeMillis() },
                                offlineMode = offlineMode,
                                syncMetadata = syncMeta,
                                driveConnected = driveConnected,
                                onToggleOfflineMode = { viewModel.toggleOfflineMode(!offlineMode, context) },
                                onOpenTasksTab = { listId ->
                                    focusedListId = listId
                                    currentTab = MainTab.TASKS
                                },
                                onOpenTaskDetail = { task -> viewModel.selectTask(task.id) },
                                onOpenCalendarTab = { currentTab = MainTab.CALENDAR },
                                onOpenAdminDashboard = { showAdminDashboard = true },
                                onConnectDrive = connectGoogleDrive
                            )

                            MainTab.TASKS -> TasksScreen(
                                currentUserId = currentUserId,
                                isAdmin = isAdmin,
                                currentCategory = currentCategory,
                                initialSelectedListId = focusedListId,
                                taskLists = taskLists,
                                tasks = tasks,
                                teamMembers = teamMembers,
                                onCreateList = { title, project, sprint, goal, auth, shared, due ->
                                    viewModel.createTaskList(title, project, sprint, goal, auth, shared, due)
                                },
                                onUpdateListSharing = { list, auth, shared ->
                                    viewModel.updateTaskListSharing(list, auth, shared)
                                },
                                onCreateTask = { list, title, desc, prio, pts, assignee, due ->
                                    viewModel.createTask(context, list, title, desc, prio, pts, assignee, due)
                                },
                                onQuickStatusAdvance = { task, next ->
                                    viewModel.updateTaskStatus(context, task, next)
                                },
                                onOpenTaskDetail = { task -> viewModel.selectTask(task.id) }
                            )

                            MainTab.MESSAGES -> MessagesScreen(
                                currentUserId = currentUserId,
                                threads = threads,
                                selectedThread = selectedThread,
                                messages = messages,
                                teamMembers = teamMembers,
                                tasks = tasks,
                                onSelectThread = { id -> viewModel.selectThread(id) },
                                onCreateThread = { title, type, members ->
                                    viewModel.createThread(title, type, members)
                                },
                                onSendMessage = { thread, text, code ->
                                    viewModel.sendMessage(context, thread, text, code)
                                },
                                onOpenTaskByCode = { code -> viewModel.openTaskByCode(code) },
                                onSendMentionEmail = { thread, msg ->
                                    viewModel.sendMentionEmailAlert(context, thread, msg)
                                }
                            )

                            MainTab.CALENDAR -> CalendarScreen(
                                currentUserId = currentUserId,
                                events = events,
                                tasks = tasks,
                                taskLists = taskLists,
                                onCreateEvent = { title, desc, project, type, start, end, code ->
                                    viewModel.createCalendarEvent(title, desc, project, type, start, end, code)
                                },
                                onDeleteEvent = { id -> viewModel.deleteCalendarEvent(id) },
                                onOpenTaskDetail = { task -> viewModel.selectTask(task.id) }
                            )

                            MainTab.PROFILE -> ProfileScreen(
                                currentUserId = currentUserId,
                                isAdmin = isAdmin,
                                currentCategory = currentCategory,
                                profile = profile,
                                activeTeam = activeTeam,
                                teamMembers = teamMembers,
                                taskLists = taskLists,
                                tasks = tasks,
                                offlineMode = offlineMode,
                                syncMetadata = syncMeta,
                                driveConnected = driveConnected,
                                pendingDriveUploadsCount = pendingUploads.size,
                                onToggleOfflineMode = { offline -> viewModel.toggleOfflineMode(offline, context) },
                                onConnectDrive = connectGoogleDrive,
                                onSaveProfileAndNotifications = { role, name, emailN, devN, hrs, updN, dmN ->
                                    viewModel.updateProfileAndNotifications(role, name, emailN, devN, hrs, updN, dmN)
                                },
                                onSetMemberAdmin = { member, makeAdmin ->
                                    viewModel.toggleMemberAdmin(member, makeAdmin)
                                },
                                onUpdateMemberCategory = { member, category ->
                                    viewModel.updateMemberCategoryByAdmin(member, category)
                                },
                                onOpenAdminDashboard = { showAdminDashboard = true },
                                onJoinTeam = { code -> viewModel.joinTeamByCode(code) },
                                onTestDeadlineAlert = { viewModel.triggerDeadlineCheckAndNotify(context) },
                                onSendEmailDigest = { viewModel.sendDeadlineEmailDigest(context) },
                                onCopyTeamCodeFeedback = { msg -> viewModel.postBanner(msg) },
                                onSignOut = {
                                    GoogleAuthHelper.signOut(credentialManager, scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
