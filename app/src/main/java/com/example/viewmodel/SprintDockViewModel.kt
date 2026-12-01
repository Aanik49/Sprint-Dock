package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.drive.GoogleDriveService
import com.example.data.firestore.SprintDockRepository
import com.example.data.firestore.SyncedCollection
import com.example.data.model.AttachmentSyncStatus
import com.example.data.model.AuthorityType
import com.example.data.model.BugSeverity
import com.example.data.model.CalendarEvent
import com.example.data.model.CalendarEventType
import com.example.data.model.DirectMessage
import com.example.data.model.DirectThread
import com.example.data.model.MediaType
import com.example.data.model.MemberCategory
import com.example.data.model.QaBugReport
import com.example.data.model.SmartMentionParser
import com.example.data.model.SprintTask
import com.example.data.model.SyncMetadata
import com.example.data.model.TaskAttachment
import com.example.data.model.TaskList
import com.example.data.model.TaskPriority
import com.example.data.model.TaskStatus
import com.example.data.model.Team
import com.example.data.model.TeamMember
import com.example.data.model.ThreadType
import com.example.data.model.UserProfile
import com.example.data.model.isDefaultAdminEmail
import com.example.data.notifications.SprintNotificationManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class PendingMediaUpload(
    val taskId: String,
    val attachmentId: String,
    val taskFolderName: String,
    val existingTaskFolderId: String?,
    val uriString: String,
    val mimeType: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class SprintDockViewModel(
    private val repository: SprintDockRepository,
    private val driveService: GoogleDriveService,
    val currentUserId: String
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _offlineModeEnabled = MutableStateFlow(false)
    val offlineModeEnabled: StateFlow<Boolean> = _offlineModeEnabled.asStateFlow()

    private val _driveAccessToken = MutableStateFlow<String?>(null)
    val driveAccessToken: StateFlow<String?> = _driveAccessToken.asStateFlow()

    private val _uploadingMedia = MutableStateFlow(false)
    val uploadingMedia: StateFlow<Boolean> = _uploadingMedia.asStateFlow()

    private val _syncingDriveMedia = MutableStateFlow(false)
    val syncingDriveMedia: StateFlow<Boolean> = _syncingDriveMedia.asStateFlow()

    private val _liveDriveAttachments = MutableStateFlow<Map<String, List<TaskAttachment>>>(emptyMap())

    private val _selectedTaskId = MutableStateFlow<String?>(null)
    val selectedTaskId: StateFlow<String?> = _selectedTaskId.asStateFlow()

    private val _selectedThreadId = MutableStateFlow<String?>(null)
    val selectedThreadId: StateFlow<String?> = _selectedThreadId.asStateFlow()

    private val _pendingUploads = MutableStateFlow<List<PendingMediaUpload>>(emptyList())
    val pendingUploads: StateFlow<List<PendingMediaUpload>> = _pendingUploads.asStateFlow()

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .toUiStateFlow("Failed to observe profile")

    val isAdmin: StateFlow<Boolean> = userProfile
        .map { state ->
            val authEmail = Firebase.auth.currentUser?.email
            val profile = (state as? UiState.Success)?.data
            (profile?.hasAdminAuthority() == true) || isDefaultAdminEmail(authEmail)
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = isDefaultAdminEmail(Firebase.auth.currentUser?.email)
        )

    val currentMemberCategory: StateFlow<MemberCategory> = userProfile
        .map { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null) {
                profile.parsedCategory()
            } else if (isDefaultAdminEmail(Firebase.auth.currentUser?.email)) {
                MemberCategory.TEAM_LEAD
            } else {
                MemberCategory.ANDROID_DEV
            }
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = if (isDefaultAdminEmail(Firebase.auth.currentUser?.email)) {
                MemberCategory.TEAM_LEAD
            } else {
                MemberCategory.ANDROID_DEV
            }
        )

    val teams: StateFlow<UiState<List<Team>>> =
        repository.observeTeams(currentUserId)
            .toUiStateFlow("Failed to observe teams")

    val teamMembers: StateFlow<UiState<List<TeamMember>>> =
        isAdmin.flatMapLatest { admin ->
            repository.observeTeamMembers(currentUserId, admin)
        }.toUiStateFlow("Failed to observe team roster")

    val taskLists: StateFlow<UiState<SyncedCollection<TaskList>>> =
        isAdmin.flatMapLatest { admin ->
            repository.observeTaskLists(currentUserId, admin)
        }.toUiStateFlow("Failed to observe task lists")

    val tasks: StateFlow<UiState<SyncedCollection<SprintTask>>> =
        isAdmin.flatMapLatest { admin ->
            repository.observeTasks(currentUserId, admin)
        }.toUiStateFlow("Failed to observe sprint tasks")

    val directThreads: StateFlow<UiState<List<DirectThread>>> =
        repository.observeDirectThreads(currentUserId)
            .toUiStateFlow("Failed to observe messages")

    val calendarEvents: StateFlow<UiState<List<CalendarEvent>>> =
        repository.observeCalendarEvents(currentUserId)
            .toUiStateFlow("Failed to observe calendar")

    val selectedTaskAttachments: StateFlow<UiState<List<TaskAttachment>>> =
        combine(
            combine(_selectedTaskId, isAdmin) { taskId, admin -> taskId to admin }
                .flatMapLatest { (taskId, admin) ->
                    if (taskId.isNullOrBlank()) {
                        flowOf<UiState<List<TaskAttachment>>>(UiState.Success(emptyList()))
                    } else {
                        repository.observeTaskAttachments(taskId, currentUserId, admin)
                            .map<List<TaskAttachment>, UiState<List<TaskAttachment>>> { UiState.Success(it) }
                            .catch { error ->
                                val root = unwrapFirestoreOrThrowCancellation(error)
                                Log.w(TAG, "Error observing attachments", root)
                                emit(UiState.Error(root.message ?: "Failed to load Drive attachments"))
                            }
                    }
                },
            _selectedTaskId,
            _liveDriveAttachments
        ) { firestoreState, taskId, liveMap ->
            if (firestoreState is UiState.Success && !taskId.isNullOrBlank()) {
                val remoteOnly = liveMap[taskId].orEmpty()
                if (remoteOnly.isEmpty()) {
                    firestoreState
                } else {
                    val existingDriveIds = firestoreState.data
                        .mapNotNull { it.driveFileId.takeIf(String::isNotBlank) }
                        .toSet()
                    val merged = firestoreState.data + remoteOnly.filter { it.driveFileId !in existingDriveIds }
                    UiState.Success(merged)
                }
            } else {
                firestoreState
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Success(emptyList())
        )

    val selectedTaskBugReports: StateFlow<UiState<List<QaBugReport>>> =
        combine(_selectedTaskId, isAdmin) { taskId, admin -> taskId to admin }
            .flatMapLatest { (taskId, admin) ->
                if (taskId.isNullOrBlank()) {
                    flowOf<UiState<List<QaBugReport>>>(UiState.Success(emptyList()))
                } else {
                    repository.observeTaskBugReports(taskId, currentUserId, admin)
                        .map<List<QaBugReport>, UiState<List<QaBugReport>>> { UiState.Success(it) }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrowCancellation(error)
                            Log.w(TAG, "Error observing QA bug reports", root)
                            emit(UiState.Error(root.message ?: "Failed to load QA bug reports"))
                        }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Success(emptyList())
            )

    val selectedThreadMessages: StateFlow<UiState<List<DirectMessage>>> =
        _selectedThreadId.flatMapLatest { threadId ->
            if (threadId.isNullOrBlank()) {
                flowOf<UiState<List<DirectMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(threadId, currentUserId)
                    .map<List<DirectMessage>, UiState<List<DirectMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreOrThrowCancellation(error)
                        Log.w(TAG, "Error observing thread messages", root)
                        emit(UiState.Error(root.message ?: "Failed to load messages"))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Success(emptyList())
        )

    init {
        bootstrapWorkspace()
    }

    private fun bootstrapWorkspace() {
        viewModelScope.launch {
            val result = repository.ensureUserAndTeamWorkspace()
            result.onSuccess { profile ->
                if (profile.offlineModePreferred) {
                    _offlineModeEnabled.value = true
                    repository.setOfflineMode(true)
                }
            }.onFailure { error ->
                Log.w(TAG, "Workspace bootstrap note: ${error.message}")
            }
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun postBanner(message: String) {
        _statusBanner.value = message
    }

    fun selectTask(taskId: String?) {
        _selectedTaskId.value = taskId
        if (!taskId.isNullOrBlank() && !_driveAccessToken.value.isNullOrBlank() && !_offlineModeEnabled.value) {
            val task = (tasks.value as? UiState.Success)?.data?.items?.firstOrNull { it.id == taskId }
            if (task != null && !task.driveFolderId.isNullOrBlank()) {
                syncTaskMediaFromDrive(task, silentIfEmpty = true)
            }
        }
    }

    fun selectThread(threadId: String?) {
        _selectedThreadId.value = threadId
    }

    fun setDriveAccessToken(token: String?, context: Context? = null) {
        _driveAccessToken.value = token
        if (!token.isNullOrBlank()) {
            _statusBanner.value = "Google Drive connected to shared team folder."
            viewModelScope.launch {
                driveService.ensureRootFolder(token).onSuccess { folder ->
                    val current = (userProfile.value as? UiState.Success)?.data
                    if (current != null && current.driveRootFolderId != folder.folderId) {
                        repository.updateUserProfile(
                            role = current.role,
                            displayName = current.displayName,
                            emailNotificationsEnabled = current.emailNotificationsEnabled,
                            deviceNotificationsEnabled = current.deviceNotificationsEnabled,
                            deadlineReminderHours = current.deadlineReminderHours,
                            notifyOnTaskUpdates = current.notifyOnTaskUpdates,
                            notifyOnDirectMessages = current.notifyOnDirectMessages,
                            offlineModePreferred = current.offlineModePreferred,
                            activeTeamId = current.activeTeamId,
                            driveRootFolderId = folder.folderId
                        )
                    }
                }
                if (context != null) {
                    flushPendingDriveUploads(context)
                }
                val activeTaskId = _selectedTaskId.value
                val activeTask = (tasks.value as? UiState.Success)?.data?.items
                    ?.firstOrNull { it.id == activeTaskId }
                if (activeTask != null) {
                    syncTaskMediaFromDrive(activeTask, silentIfEmpty = true)
                }
            }
        }
    }

    fun toggleOfflineMode(offline: Boolean, context: Context) {
        viewModelScope.launch {
            _offlineModeEnabled.value = offline
            repository.setOfflineMode(offline)
            val profile = (userProfile.value as? UiState.Success)?.data
            if (profile != null) {
                repository.updateUserProfile(
                    role = profile.role,
                    displayName = profile.displayName,
                    emailNotificationsEnabled = profile.emailNotificationsEnabled,
                    deviceNotificationsEnabled = profile.deviceNotificationsEnabled,
                    deadlineReminderHours = profile.deadlineReminderHours,
                    notifyOnTaskUpdates = profile.notifyOnTaskUpdates,
                    notifyOnDirectMessages = profile.notifyOnDirectMessages,
                    offlineModePreferred = offline,
                    activeTeamId = profile.activeTeamId,
                    driveRootFolderId = profile.driveRootFolderId
                )
            }
            if (offline) {
                _statusBanner.value = "Offline mode active. Changes cache locally and sync on reconnect."
            } else {
                _statusBanner.value = "Back online. Syncing local edits & queued media..."
                flushPendingDriveUploads(context)
            }
        }
    }

    fun updateProfileAndNotifications(
        role: String,
        displayName: String,
        emailNotificationsEnabled: Boolean,
        deviceNotificationsEnabled: Boolean,
        deadlineReminderHours: Long,
        notifyOnTaskUpdates: Boolean,
        notifyOnDirectMessages: Boolean
    ) {
        val current = (userProfile.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.updateUserProfile(
                role = role,
                displayName = displayName,
                emailNotificationsEnabled = emailNotificationsEnabled,
                deviceNotificationsEnabled = deviceNotificationsEnabled,
                deadlineReminderHours = deadlineReminderHours,
                notifyOnTaskUpdates = notifyOnTaskUpdates,
                notifyOnDirectMessages = notifyOnDirectMessages,
                offlineModePreferred = _offlineModeEnabled.value,
                activeTeamId = current.activeTeamId,
                driveRootFolderId = current.driveRootFolderId
            ).onSuccess {
                _statusBanner.value = "Profile & notification preferences saved."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not save profile"
            }
        }
    }

    fun toggleMemberAdmin(member: TeamMember, makeAdmin: Boolean) {
        if (!isAdmin.value) {
            _statusBanner.value = "Only Admins can change member Admin authority."
            return
        }
        viewModelScope.launch {
            repository.setMemberAdminAuthority(member, makeAdmin)
                .onSuccess {
                    val action = if (makeAdmin) "promoted to Admin" else "set to Standard Member"
                    _statusBanner.value = "${member.displayName} $action."
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not update member authority"
                }
        }
    }

    fun updateMemberCategoryByAdmin(member: TeamMember, category: MemberCategory) {
        if (!isAdmin.value) {
            _statusBanner.value = "Only Admins can update another member's category."
            return
        }
        viewModelScope.launch {
            repository.updateMemberCategory(member, category)
                .onSuccess {
                    _statusBanner.value = "Updated ${member.displayName} to ${category.label}."
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not update member category"
                }
        }
    }

    fun joinTeamByCode(joinCode: String) {
        val profile = (userProfile.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.joinTeamByCode(joinCode, profile)
                .onSuccess { teamName ->
                    _statusBanner.value = "Joined $teamName!"
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Unable to join team"
                }
        }
    }

    fun createTaskList(
        title: String,
        projectName: String,
        sprintName: String,
        sprintGoal: String,
        authorityType: AuthorityType,
        selectedMembers: List<TeamMember>,
        dueDateMillis: Long
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val teamId = profile?.activeTeamId?.takeIf { it.isNotBlank() } ?: "team_${currentUserId.take(24)}"
        val ownerName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Team Lead"

        viewModelScope.launch {
            repository.createTaskList(
                teamId = teamId,
                title = title,
                projectName = projectName,
                sprintName = sprintName,
                sprintGoal = sprintGoal,
                ownerName = ownerName,
                authorityType = authorityType,
                selectedMembers = selectedMembers,
                dueDateMillis = dueDateMillis
            ).onSuccess { created ->
                _statusBanner.value = "Created list ${created.codeNumber} (${authorityType.label} authority)"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to create list"
            }
        }
    }

    fun updateTaskListSharing(
        list: TaskList,
        authorityType: AuthorityType,
        selectedMembers: List<TeamMember>
    ) {
        viewModelScope.launch {
            repository.updateTaskListSharing(list, authorityType, selectedMembers)
                .onSuccess {
                    _statusBanner.value = "Updated sharing & ${authorityType.label} authority for ${list.codeNumber}"
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not update list permissions"
                }
        }
    }

    fun createTask(
        context: Context,
        list: TaskList,
        title: String,
        description: String,
        priority: TaskPriority,
        storyPoints: Long,
        assignee: TeamMember?,
        dueDateMillis: Long
    ) {
        val existingTasks = (tasks.value as? UiState.Success)?.data?.items.orEmpty()
        val countInList = existingTasks.count { it.listId == list.id }

        viewModelScope.launch {
            var driveFolderId: String? = null
            var driveFolderUrl: String? = null

            // Automatically create a Google Drive subfolder inside the shared root folder when online & Drive authorized
            val token = _driveAccessToken.value
            if (!token.isNullOrBlank() && !_offlineModeEnabled.value) {
                val rootId = GoogleDriveService.SHARED_ROOT_FOLDER_ID
                val folderTitle = "${list.codeNumber}_${title.take(36)}"
                driveService.ensureTaskFolder(token, rootId, folderTitle).onSuccess { folder ->
                    driveFolderId = folder.folderId
                    driveFolderUrl = folder.webViewLink
                }
            }

            repository.createTask(
                list = list,
                existingTasksInList = countInList,
                title = title,
                description = description,
                priority = priority,
                storyPoints = storyPoints,
                assignee = assignee,
                dueDateMillis = dueDateMillis,
                driveFolderId = driveFolderId,
                driveFolderUrl = driveFolderUrl
            ).onSuccess { created ->
                val folderNote = if (driveFolderId != null) " + Drive folder created" else ""
                _statusBanner.value = "Added ${created.taskCode}$folderNote"
                val profile = (userProfile.value as? UiState.Success)?.data
                if (profile?.deviceNotificationsEnabled == true && profile.notifyOnTaskUpdates) {
                    SprintNotificationManager.postTaskUpdateNotification(
                        context = context,
                        title = "New Task ${created.taskCode}",
                        body = "${created.title} (${created.projectName})"
                    )
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to create task"
            }
        }
    }

    fun updateTaskStatus(context: Context, task: SprintTask, newStatus: TaskStatus) {
        val category = currentMemberCategory.value
        if (!category.canSelectStatus(newStatus)) {
            _statusBanner.value = "${category.label} cannot set '${newStatus.label}'. ${category.statusPermissionSummary()}"
            return
        }
        viewModelScope.launch {
            repository.updateTaskStatus(task.id, newStatus)
                .onSuccess {
                    val profile = (userProfile.value as? UiState.Success)?.data
                    if (profile?.deviceNotificationsEnabled == true && profile.notifyOnTaskUpdates) {
                        SprintNotificationManager.postTaskUpdateNotification(
                            context = context,
                            title = "${task.taskCode} -> ${newStatus.label}",
                            body = task.title
                        )
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Permission denied or update failed"
                }
        }
    }

    fun updateTaskDescription(taskId: String, newDescription: String) {
        viewModelScope.launch {
            repository.updateTaskDetails(taskId, newDescription)
                .onSuccess { _statusBanner.value = "Task notes updated." }
                .onFailure { err -> _statusBanner.value = err.localizedMessage ?: "Update failed" }
        }
    }

    fun deleteTask(taskId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
                .onSuccess {
                    _statusBanner.value = "Task removed."
                    onDeleted()
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Unable to delete task"
                }
        }
    }

    fun submitQaBugReport(
        context: Context,
        task: SprintTask,
        severity: BugSeverity,
        summary: String,
        reproSteps: String,
        requestChanges: Boolean,
        attachedMediaUri: Uri? = null,
        attachedMediaType: MediaType = MediaType.IMAGE,
        sendEmailNotice: Boolean = false
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val reporterName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "QA Reviewer"
        val reporterRole = currentMemberCategory.value.label
        val category = currentMemberCategory.value

        if (requestChanges && category == MemberCategory.QA && task.parsedStatus() != TaskStatus.IN_REVIEW && !isAdmin.value) {
            _statusBanner.value = "Move task to In Review first before QA can Request Changes back to In Progress."
            return
        }

        viewModelScope.launch {
            _uploadingMedia.value = attachedMediaUri != null
            var uploadedName: String? = null
            var uploadedLink: String? = null

            try {
                if (attachedMediaUri != null) {
                    val mimeType = context.contentResolver.getType(attachedMediaUri)
                        ?: if (attachedMediaType == MediaType.VIDEO) "video/mp4" else "image/png"
                    val fileName = driveService.resolveFileName(context, attachedMediaUri, mimeType)
                    val taskFolderName = "${task.listCode}_${task.taskCode}_${task.title.take(32)}"
                    val token = _driveAccessToken.value

                    uploadedName = fileName
                    if (!token.isNullOrBlank() && !_offlineModeEnabled.value) {
                        val uploadRes = driveService.uploadMediaToTaskFolder(
                            context = context,
                            accessToken = token,
                            existingRootFolderId = GoogleDriveService.SHARED_ROOT_FOLDER_ID,
                            existingTaskFolderId = task.driveFolderId,
                            taskFolderName = taskFolderName,
                            mediaUri = attachedMediaUri,
                            mimeType = mimeType
                        )
                        uploadRes.onSuccess { uploaded ->
                            uploadedLink = uploaded.fileWebViewLink
                            val record = TaskAttachment(
                                taskId = task.id,
                                uploadedByUid = currentUserId,
                                uploadedByName = reporterName,
                                fileName = fileName,
                                mediaType = attachedMediaType.name,
                                mimeType = mimeType,
                                driveFileId = uploaded.fileId,
                                driveFolderId = uploaded.folderId,
                                driveWebViewLink = uploaded.fileWebViewLink,
                                driveThumbnailUrl = uploaded.thumbnailUrl,
                                localUriString = attachedMediaUri.toString(),
                                syncStatus = AttachmentSyncStatus.SYNCED.name,
                                fileSizeBytes = uploaded.fileSizeBytes,
                                memberUids = task.memberUids
                            )
                            repository.attachMediaRecord(
                                task = task,
                                attachment = record,
                                driveFolderId = uploaded.folderId,
                                driveFolderUrl = uploaded.folderWebViewLink
                            )
                        }.onFailure {
                            queueAttachmentOffline(task, reporterName, fileName, attachedMediaType, mimeType, attachedMediaUri, taskFolderName)
                        }
                    } else {
                        queueAttachmentOffline(task, reporterName, fileName, attachedMediaType, mimeType, attachedMediaUri, taskFolderName)
                    }
                }

                repository.submitQaBugReport(
                    task = task,
                    reporterName = reporterName,
                    reporterRole = reporterRole,
                    severity = severity,
                    summary = summary,
                    reproSteps = reproSteps,
                    requestChanges = requestChanges,
                    attachmentName = uploadedName,
                    attachmentDriveLink = uploadedLink
                ).onSuccess {
                    val assigneeLabel = task.assigneeName ?: "Assignee"
                    val actionMsg = if (requestChanges) {
                        "Changes requested (${severity.label}) · Moved to In Progress & notified $assigneeLabel."
                    } else {
                        "Logged ${severity.label} bug report on ${task.taskCode}."
                    }
                    _statusBanner.value = actionMsg

                    if (profile?.deviceNotificationsEnabled != false) {
                        SprintNotificationManager.postTaskUpdateNotification(
                            context = context,
                            title = if (requestChanges) {
                                "QA Request Changes · ${task.taskCode} [${severity.label}]"
                            } else {
                                "QA Bug Logged · ${task.taskCode} [${severity.label}]"
                            },
                            body = "$summary — Assigned to $assigneeLabel${if (requestChanges) " (Moved to In Progress)" else ""}"
                        )
                    }

                    if (sendEmailNotice) {
                        val body = buildString {
                            appendLine("QA Review Update for ${task.taskCode} (${task.title})")
                            appendLine("Severity: ${severity.label}")
                            appendLine("Action: ${if (requestChanges) "Request Changes -> Moved back to In Progress" else "Bug Logged"}")
                            appendLine("Assignee: $assigneeLabel")
                            appendLine("Reported by: $reporterName ($reporterRole)")
                            appendLine()
                            appendLine("Summary: $summary")
                            if (reproSteps.isNotBlank()) {
                                appendLine()
                                appendLine("Repro Steps:")
                                appendLine(reproSteps)
                            }
                            if (!uploadedLink.isNullOrBlank()) {
                                appendLine()
                                appendLine("Drive Evidence: $uploadedLink")
                            }
                        }
                        SprintNotificationManager.launchEmailDigestComposer(
                            context = context,
                            recipientEmail = profile?.email.orEmpty(),
                            subject = "[SprintDock QA · ${severity.label}] ${task.taskCode}: $summary",
                            body = body
                        )
                    }
                }.onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not submit QA bug report"
                }
            } finally {
                _uploadingMedia.value = false
            }
        }
    }

    fun toggleBugReportResolved(task: SprintTask, report: QaBugReport) {
        viewModelScope.launch {
            val nextResolved = !report.resolved
            repository.setBugReportResolved(task, report.id, nextResolved)
                .onSuccess {
                    _statusBanner.value = if (nextResolved) {
                        "Marked bug '${report.summary.take(36)}' resolved."
                    } else {
                        "Re-opened bug '${report.summary.take(36)}'."
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not update bug status"
                }
        }
    }

    fun attachMediaToTask(
        context: Context,
        task: SprintTask,
        uri: Uri,
        mediaType: MediaType
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val uploaderName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Member"
        val mimeType = context.contentResolver.getType(uri)
            ?: if (mediaType == MediaType.VIDEO) "video/mp4" else "image/jpeg"
        val fileName = driveService.resolveFileName(context, uri, mimeType)
        val taskFolderName = "${task.listCode}_${task.taskCode}_${task.title.take(32)}"

        viewModelScope.launch {
            _uploadingMedia.value = true
            try {
                val token = _driveAccessToken.value
                if (!token.isNullOrBlank() && !_offlineModeEnabled.value) {
                    val uploadResult = driveService.uploadMediaToTaskFolder(
                        context = context,
                        accessToken = token,
                        existingRootFolderId = GoogleDriveService.SHARED_ROOT_FOLDER_ID,
                        existingTaskFolderId = task.driveFolderId,
                        taskFolderName = taskFolderName,
                        mediaUri = uri,
                        mimeType = mimeType
                    )
                    uploadResult.onSuccess { uploaded ->
                        val record = TaskAttachment(
                            taskId = task.id,
                            uploadedByUid = currentUserId,
                            uploadedByName = uploaderName,
                            fileName = fileName,
                            mediaType = mediaType.name,
                            mimeType = mimeType,
                            driveFileId = uploaded.fileId,
                            driveFolderId = uploaded.folderId,
                            driveWebViewLink = uploaded.fileWebViewLink,
                            driveThumbnailUrl = uploaded.thumbnailUrl,
                            localUriString = uri.toString(),
                            syncStatus = AttachmentSyncStatus.SYNCED.name,
                            fileSizeBytes = uploaded.fileSizeBytes,
                            memberUids = task.memberUids
                        )
                        repository.attachMediaRecord(
                            task = task,
                            attachment = record,
                            driveFolderId = uploaded.folderId,
                            driveFolderUrl = uploaded.folderWebViewLink
                        ).onSuccess {
                            _statusBanner.value = "Uploaded $fileName to Google Drive folder!"
                        }.onFailure { err ->
                            _statusBanner.value = err.localizedMessage ?: "Saved to Drive, metadata sync failed"
                        }
                    }.onFailure { err ->
                        queueAttachmentOffline(task, uploaderName, fileName, mediaType, mimeType, uri, taskFolderName)
                        _statusBanner.value = "Drive upload queued (${err.localizedMessage ?: "retry later"})"
                    }
                } else {
                    queueAttachmentOffline(task, uploaderName, fileName, mediaType, mimeType, uri, taskFolderName)
                    val reason = if (_offlineModeEnabled.value) {
                        "Saved locally (Offline Mode). Will upload to Drive when online."
                    } else {
                        "Saved locally. Tap 'Connect Google Drive' to auto-create Drive folder & sync."
                    }
                    _statusBanner.value = reason
                }
            } finally {
                _uploadingMedia.value = false
            }
        }
    }

    private suspend fun queueAttachmentOffline(
        task: SprintTask,
        uploaderName: String,
        fileName: String,
        mediaType: MediaType,
        mimeType: String,
        uri: Uri,
        taskFolderName: String
    ) {
        val status = if (_offlineModeEnabled.value) {
            AttachmentSyncStatus.PENDING_UPLOAD
        } else {
            AttachmentSyncStatus.LOCAL_ONLY
        }
        val record = TaskAttachment(
            taskId = task.id,
            uploadedByUid = currentUserId,
            uploadedByName = uploaderName,
            fileName = fileName,
            mediaType = mediaType.name,
            mimeType = mimeType,
            driveFileId = "",
            driveFolderId = task.driveFolderId.orEmpty(),
            driveWebViewLink = "",
            driveThumbnailUrl = "",
            localUriString = uri.toString(),
            syncStatus = status.name,
            fileSizeBytes = 0L,
            memberUids = task.memberUids
        )
        repository.attachMediaRecord(
            task = task,
            attachment = record,
            driveFolderId = task.driveFolderId,
            driveFolderUrl = task.driveFolderUrl
        ).onSuccess { attId ->
            _pendingUploads.value = _pendingUploads.value + PendingMediaUpload(
                taskId = task.id,
                attachmentId = attId,
                taskFolderName = taskFolderName,
                existingTaskFolderId = task.driveFolderId,
                uriString = uri.toString(),
                mimeType = mimeType
            )
        }
    }

    fun syncTaskMediaFromDrive(task: SprintTask, silentIfEmpty: Boolean = false) {
        val token = _driveAccessToken.value
        if (token.isNullOrBlank()) {
            if (!silentIfEmpty) {
                _statusBanner.value = "Connect Google Drive first to retrieve media from the shared folder."
            }
            return
        }
        if (_offlineModeEnabled.value) {
            if (!silentIfEmpty) {
                _statusBanner.value = "Switch off Offline Mode to sync media from Google Drive."
            }
            return
        }

        viewModelScope.launch {
            _syncingDriveMedia.value = true
            try {
                val taskFolderName = "${task.listCode}_${task.taskCode}_${task.title.take(32)}"
                val altFolderName = "${task.listCode}_${task.title.take(36)}"
                val resolvedFolder = if (!task.driveFolderId.isNullOrBlank()) {
                    task.driveFolderId to (task.driveFolderUrl ?: "https://drive.google.com/drive/folders/${task.driveFolderId}")
                } else {
                    val found = driveService.findExistingTaskFolder(
                        accessToken = token,
                        parentFolderId = GoogleDriveService.SHARED_ROOT_FOLDER_ID,
                        taskFolderName = taskFolderName
                    ) ?: driveService.findExistingTaskFolder(
                        accessToken = token,
                        parentFolderId = GoogleDriveService.SHARED_ROOT_FOLDER_ID,
                        taskFolderName = altFolderName
                    )
                    if (found != null) {
                        found.folderId to found.webViewLink
                    } else {
                        GoogleDriveService.SHARED_ROOT_FOLDER_ID to GoogleDriveService.SHARED_ROOT_FOLDER_URL
                    }
                }

                val targetFolderId = resolvedFolder.first
                val targetFolderUrl = resolvedFolder.second
                val remoteResult = driveService.listMediaInFolder(token, targetFolderId)
                remoteResult.onSuccess { remoteFiles ->
                    val existingDriveIds = (selectedTaskAttachments.value as? UiState.Success)?.data
                        .orEmpty()
                        .mapNotNull { it.driveFileId.takeIf(String::isNotBlank) }
                        .toSet()

                    val newRecords = remoteFiles
                        .filter { it.fileId !in existingDriveIds }
                        .map { remote ->
                            val isVideo = remote.mimeType.startsWith("video/", ignoreCase = true)
                            TaskAttachment(
                                id = "drive_${remote.fileId}",
                                taskId = task.id,
                                uploadedByUid = currentUserId,
                                uploadedByName = "Shared Drive",
                                fileName = remote.name,
                                mediaType = if (isVideo) MediaType.VIDEO.name else MediaType.IMAGE.name,
                                mimeType = remote.mimeType,
                                driveFileId = remote.fileId,
                                driveFolderId = remote.folderId,
                                driveWebViewLink = remote.webViewLink,
                                driveThumbnailUrl = remote.thumbnailUrl,
                                localUriString = null,
                                syncStatus = AttachmentSyncStatus.SYNCED.name,
                                fileSizeBytes = remote.sizeBytes,
                                memberUids = task.memberUids
                            )
                        }

                    // Keep retrieved files visible immediately for all roles (including Viewer)
                    if (newRecords.isNotEmpty()) {
                        val updatedMap = _liveDriveAttachments.value.toMutableMap()
                        updatedMap[task.id] = newRecords
                        _liveDriveAttachments.value = updatedMap

                        // Persist into Firestore if the current user can contribute to this task
                        if (task.canContribute(currentUserId, isAdmin.value)) {
                            val linkFolderId = targetFolderId.takeIf { it != GoogleDriveService.SHARED_ROOT_FOLDER_ID }
                                ?: task.driveFolderId
                            val linkFolderUrl = if (linkFolderId != null) targetFolderUrl else task.driveFolderUrl
                            for (record in newRecords) {
                                repository.attachMediaRecord(
                                    task = task,
                                    attachment = record,
                                    driveFolderId = linkFolderId,
                                    driveFolderUrl = linkFolderUrl
                                )
                            }
                        }
                        _statusBanner.value = "Retrieved ${newRecords.size} media file(s) from shared Google Drive."
                    } else if (!silentIfEmpty) {
                        _statusBanner.value = if (remoteFiles.isEmpty()) {
                            "No images or videos found in the Drive folder yet."
                        } else {
                            "All ${remoteFiles.size} Drive media file(s) are already synced."
                        }
                    }
                }.onFailure { err ->
                    if (!silentIfEmpty) {
                        _statusBanner.value = err.localizedMessage ?: "Could not read shared Drive folder"
                    }
                }
            } finally {
                _syncingDriveMedia.value = false
            }
        }
    }

    fun flushPendingDriveUploads(context: Context) {
        val token = _driveAccessToken.value ?: return
        if (_offlineModeEnabled.value) return
        val queue = _pendingUploads.value
        if (queue.isEmpty()) return

        viewModelScope.launch {
            val remaining = mutableListOf<PendingMediaUpload>()
            var syncedCount = 0
            for (item in queue) {
                val upload = driveService.uploadMediaToTaskFolder(
                    context = context,
                    accessToken = token,
                    existingRootFolderId = GoogleDriveService.SHARED_ROOT_FOLDER_ID,
                    existingTaskFolderId = item.existingTaskFolderId,
                    taskFolderName = item.taskFolderName,
                    mediaUri = Uri.parse(item.uriString),
                    mimeType = item.mimeType
                )
                upload.onSuccess { res ->
                    repository.markAttachmentSyncedToDrive(
                        taskId = item.taskId,
                        attachmentId = item.attachmentId,
                        driveFileId = res.fileId,
                        driveFolderId = res.folderId,
                        driveWebViewLink = res.fileWebViewLink,
                        driveThumbnailUrl = res.thumbnailUrl
                    )
                    syncedCount++
                }.onFailure {
                    remaining.add(item)
                }
            }
            _pendingUploads.value = remaining
            if (syncedCount > 0) {
                _statusBanner.value = "Synced $syncedCount queued media file(s) to shared Google Drive!"
            }
        }
    }

    fun createThread(
        title: String,
        threadType: ThreadType,
        selectedMembers: List<TeamMember>
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val teamId = profile?.activeTeamId?.takeIf { it.isNotBlank() } ?: "team_${currentUserId.take(24)}"
        val creatorName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Team Lead"

        viewModelScope.launch {
            repository.createDirectThread(
                teamId = teamId,
                title = title,
                threadType = threadType,
                creatorName = creatorName,
                selectedMembers = selectedMembers
            ).onSuccess { threadId ->
                _selectedThreadId.value = threadId
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to start conversation"
            }
        }
    }

    fun sendMessage(
        context: Context,
        thread: DirectThread,
        text: String,
        relatedTaskCode: String? = null
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val senderName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Member"
        val senderRole = profile?.role?.takeIf { it.isNotBlank() } ?: currentMemberCategory.value.label
        val allMembers = (teamMembers.value as? UiState.Success)?.data.orEmpty()
        val allTasks = (tasks.value as? UiState.Success)?.data?.items.orEmpty()
        val parsed = SmartMentionParser.parse(
            text = text,
            explicitTaskCode = relatedTaskCode,
            teamMembers = allMembers,
            tasks = allTasks
        )
        val mentionedUids = parsed.mentionedMembers.map { it.userId }
        val linkedCodes = parsed.linkedTaskCodes

        viewModelScope.launch {
            repository.sendDirectMessage(
                thread = thread,
                senderName = senderName,
                senderRole = senderRole,
                text = text,
                relatedTaskCode = linkedCodes.firstOrNull(),
                mentionedUids = mentionedUids,
                linkedTaskCodes = linkedCodes
            ).onSuccess {
                val mentionNames = parsed.mentionedMembers.map { "@${it.displayName}" }
                if (mentionNames.isNotEmpty() || linkedCodes.isNotEmpty()) {
                    val parts = buildList {
                        if (mentionNames.isNotEmpty()) add("alerted ${mentionNames.joinToString(", ")}")
                        if (linkedCodes.isNotEmpty()) add("linked ${linkedCodes.joinToString(", ") { "#$it" }}")
                    }
                    _statusBanner.value = "Sent · ${parts.joinToString(" & ")}"

                    if (profile?.deviceNotificationsEnabled == true && profile.notifyOnDirectMessages) {
                        SprintNotificationManager.postMessageNotification(
                            context = context,
                            sender = "Mention in ${thread.title} · $senderName",
                            body = text.take(180)
                        )
                    }
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to send message"
            }
        }
    }

    fun sendMentionEmailAlert(
        context: Context,
        thread: DirectThread,
        message: DirectMessage
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val codes = message.allLinkedTaskCodes().joinToString(", ") { "#$it" }
        val subject = buildString {
            append("[SprintDock Chat · ${thread.title}]")
            if (codes.isNotBlank()) append(" $codes")
        }
        val body = buildString {
            appendLine("Message from ${message.senderName} (${message.senderRole}) in ${thread.title}:")
            appendLine()
            appendLine(message.text)
            if (codes.isNotBlank()) {
                appendLine()
                appendLine("Linked Sprint Task(s): $codes")
            }
        }
        val launched = SprintNotificationManager.launchEmailDigestComposer(
            context = context,
            recipientEmail = profile?.email.orEmpty(),
            subject = subject,
            body = body
        )
        if (!launched) {
            _statusBanner.value = "No email app found on this device to send mention mail."
        }
    }

    fun openTaskByCode(taskCode: String): Boolean {
        val cleaned = taskCode.trim().removePrefix("#").uppercase()
        val match = (tasks.value as? UiState.Success)?.data?.items
            ?.firstOrNull { it.taskCode.equals(cleaned, ignoreCase = true) }
        return if (match != null) {
            selectTask(match.id)
            true
        } else {
            _statusBanner.value = "Task #$cleaned is not in your visible assigned tasks."
            false
        }
    }

    fun createCalendarEvent(
        title: String,
        description: String,
        projectName: String,
        eventType: CalendarEventType,
        startTimeMillis: Long,
        endTimeMillis: Long,
        relatedListCode: String?
    ) {
        val profile = (userProfile.value as? UiState.Success)?.data
        val teamId = profile?.activeTeamId?.takeIf { it.isNotBlank() } ?: "team_${currentUserId.take(24)}"
        val creatorName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Lead"
        val members = (teamMembers.value as? UiState.Success)?.data
            ?.filter { it.teamId == teamId }
            ?.map { it.userId }
            .orEmpty()

        viewModelScope.launch {
            repository.createCalendarEvent(
                teamId = teamId,
                title = title,
                description = description,
                projectName = projectName,
                eventType = eventType,
                startTimeMillis = startTimeMillis,
                endTimeMillis = endTimeMillis,
                relatedListCode = relatedListCode,
                creatorName = creatorName,
                memberUids = members
            ).onSuccess {
                _statusBanner.value = "Scheduled '$title' on shared calendar."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to schedule event"
            }
        }
    }

    fun deleteCalendarEvent(eventId: String) {
        viewModelScope.launch {
            repository.deleteCalendarEvent(eventId)
                .onSuccess { _statusBanner.value = "Event removed." }
                .onFailure { err -> _statusBanner.value = err.localizedMessage ?: "Could not delete event" }
        }
    }

    fun triggerDeadlineCheckAndNotify(context: Context) {
        val profile = (userProfile.value as? UiState.Success)?.data ?: return
        val allTasks = (tasks.value as? UiState.Success)?.data?.items.orEmpty()
        val now = System.currentTimeMillis()
        val windowMs = profile.deadlineReminderHours * 3600_000L
        val impending = allTasks.filter { task ->
            task.parsedStatus() != TaskStatus.DONE &&
                task.dueDateMillis > 0L &&
                task.dueDateMillis - now <= windowMs
        }
        val summary = if (impending.isEmpty()) {
            "No urgent deadlines within the next ${profile.deadlineReminderHours}h."
        } else {
            impending.take(3).joinToString("; ") { "${it.taskCode}: ${it.title}" }
        }
        if (profile.deviceNotificationsEnabled) {
            val posted = SprintNotificationManager.postDeadlineNotification(
                context = context,
                title = "SprintDock Deadline Check (${impending.size} upcoming)",
                body = summary
            )
            _statusBanner.value = if (posted) {
                "Device alert dispatched (${impending.size} impending task(s))."
            } else {
                "Grant notification permission to display device alerts."
            }
        }
    }

    fun sendDeadlineEmailDigest(context: Context) {
        val profile = (userProfile.value as? UiState.Success)?.data ?: return
        val allTasks = (tasks.value as? UiState.Success)?.data?.items.orEmpty()
        val active = allTasks.filter { it.parsedStatus() != TaskStatus.DONE }
        val body = buildString {
            appendLine("SprintDock Deadline & Task Update Digest")
            appendLine("Team Member: ${profile.displayName} (${profile.role})")
            appendLine("Reminder Window: ${profile.deadlineReminderHours}h")
            appendLine()
            if (active.isEmpty()) {
                appendLine("All sprint tasks are currently completed!")
            } else {
                active.take(10).forEach { t ->
                    appendLine("- [${t.taskCode}] ${t.title} | ${t.parsedStatus().label} | Priority: ${t.parsedPriority().label}")
                }
            }
        }
        val launched = SprintNotificationManager.launchEmailDigestComposer(
            context = context,
            recipientEmail = profile.email,
            subject = "SprintDock Alert: ${active.size} Active Sprint Tasks",
            body = body
        )
        if (!launched) {
            _statusBanner.value = "No email app found on this device to compose mail alert."
        }
    }

    fun combinedSyncMetadata(): SyncMetadata {
        val listMeta = (taskLists.value as? UiState.Success)?.data?.syncMetadata
        val taskMeta = (tasks.value as? UiState.Success)?.data?.syncMetadata
        return SyncMetadata(
            fromCache = (listMeta?.fromCache == true) || (taskMeta?.fromCache == true),
            hasPendingWrites = (listMeta?.hasPendingWrites == true) ||
                (taskMeta?.hasPendingWrites == true) ||
                _pendingUploads.value.isNotEmpty()
        )
    }

    private fun <T> Flow<T>.toUiStateFlow(errorFallback: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreOrThrowCancellation(error)
                Log.w(TAG, errorFallback, root)
                emit(UiState.Error(root.message ?: errorFallback))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private fun unwrapFirestoreOrThrowCancellation(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    companion object {
        private const val TAG = "SprintDockVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
