package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AuthorityType
import com.example.data.model.MemberCategory
import com.example.data.model.SprintTask
import com.example.data.model.TaskList
import com.example.data.model.TaskPriority
import com.example.data.model.TaskStatus
import com.example.data.model.TeamMember
import com.example.ui.components.AuthorityBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.TaskCodeBadge
import com.example.ui.components.TaskPriorityBadge
import com.example.ui.components.TaskStatusChip
import com.example.ui.components.formatShortDate
import com.example.ui.theme.EmeraldSync

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasksScreen(
    currentUserId: String,
    isAdmin: Boolean,
    currentCategory: MemberCategory,
    initialSelectedListId: String?,
    taskLists: List<TaskList>,
    tasks: List<SprintTask>,
    teamMembers: List<TeamMember>,
    onCreateList: (String, String, String, String, AuthorityType, List<TeamMember>, Long) -> Unit,
    onUpdateListSharing: (TaskList, AuthorityType, List<TeamMember>) -> Unit,
    onCreateTask: (TaskList, String, String, TaskPriority, Long, TeamMember?, Long) -> Unit,
    onQuickStatusAdvance: (SprintTask, TaskStatus) -> Unit,
    onOpenTaskDetail: (SprintTask) -> Unit
) {
    var selectedListId by remember { mutableStateOf(initialSelectedListId) }
    var statusFilter by remember { mutableStateOf<TaskStatus?>(null) }
    var showCreateListDialog by remember { mutableStateOf(false) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var listToShare by remember { mutableStateOf<TaskList?>(null) }

    LaunchedEffect(initialSelectedListId, taskLists, isAdmin) {
        if (!isAdmin) {
            selectedListId = null
        } else if (initialSelectedListId != null && taskLists.any { it.id == initialSelectedListId }) {
            selectedListId = initialSelectedListId
        } else if (selectedListId != null && taskLists.none { it.id == selectedListId }) {
            selectedListId = taskLists.firstOrNull()?.id
        }
    }

    val selectedList = if (isAdmin) taskLists.firstOrNull { it.id == selectedListId } else null
    val filteredTasks = remember(tasks, selectedListId, statusFilter, isAdmin) {
        tasks.filter { task ->
            val matchesList = !isAdmin || selectedListId == null || task.listId == selectedListId
            val matchesStatus = statusFilter == null || task.parsedStatus() == statusFilter
            matchesList && matchesStatus
        }
    }

    val canAddTaskToSelectedList = isAdmin && selectedList != null

    Scaffold(
        floatingActionButton = {
            if (canAddTaskToSelectedList) {
                FloatingActionButton(
                    onClick = { showCreateTaskDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_task_fab")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create sprint task"
                    )
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .testTag("tasks_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAdmin) "All Sprint Task Lists" else "My Assigned Tasks",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (isAdmin) {
                                "Admin view · ${currentCategory.label} · ${currentCategory.statusPermissionSummary()}"
                            } else {
                                "Assigned to you · ${currentCategory.label} · ${currentCategory.statusPermissionSummary()}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isAdmin) {
                        Button(
                            onClick = { showCreateListDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("create_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "New List",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New List", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Admin-Only Task Lists Selector Strip
            if (isAdmin) {
                if (taskLists.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            title = "No Project Lists Yet",
                            subtitle = "Tap 'New List' to generate a unique list code, pick teammates to share with, and choose their authority level."
                        )
                    }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            item(key = "all_lists_chip") {
                                val allSelected = selectedListId == null
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedListId = null }
                                        .testTag("task_list_selector_all"),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (allSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        width = if (allSelected) 1.5.dp else 1.dp,
                                        color = if (allSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "All Lists",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "${taskLists.size} list(s) · ${tasks.size} task(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            items(taskLists, key = { it.id }) { list ->
                                val selected = list.id == selectedListId
                                Surface(
                                    modifier = Modifier
                                        .width(236.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedListId = list.id }
                                        .testTag("task_list_selector_${list.codeNumber}"),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TaskCodeBadge(code = list.codeNumber)
                                            AuthorityBadge(authority = list.effectiveAuthorityFor(currentUserId))
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = list.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${list.projectName} · ${list.sprintName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Selected List Authority & Sharing Info Bar (Admin)
            if (isAdmin && selectedList != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${selectedList.codeNumber} · ${selectedList.projectName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Shared with ${selectedList.memberUids.size} member(s) · Authority: ${selectedList.parsedAuthority().label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { listToShare = selectedList },
                                modifier = Modifier.testTag("manage_list_sharing_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GroupAdd,
                                    contentDescription = "Manage list sharing and authority",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Status Filter Chips (Always visible for Admin & Normal Members)
            if (!isAdmin || taskLists.isNotEmpty() || tasks.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = statusFilter == null,
                                onClick = { statusFilter = null },
                                label = { Text("All") }
                            )
                        }
                        items(TaskStatus.entries) { status ->
                            FilterChip(
                                selected = statusFilter == status,
                                onClick = {
                                    statusFilter = if (statusFilter == status) null else status
                                },
                                label = { Text(status.label) }
                            )
                        }
                    }
                }

                // Task Cards
                if (filteredTasks.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.CheckCircle,
                            title = if (isAdmin) "No Tasks in This View" else "No Assigned Tasks Yet",
                            subtitle = when {
                                isAdmin && selectedList != null ->
                                    "Tap the + button to add a sprint task. Attach pictures and videos directly to Google Drive inside task details."
                                isAdmin ->
                                    "Select a task list above and tap + to create a new task."
                                else ->
                                    "Only tasks assigned to you appear here. Ask an Admin to assign a task to you."
                            }
                        )
                    }
                } else {
                    items(filteredTasks, key = { it.id }) { task ->
                        TaskRowCard(
                            task = task,
                            canContribute = task.canContribute(currentUserId, isAdmin),
                            onClick = { onOpenTaskDetail(task) },
                            onAdvanceStatus = {
                                val next = currentCategory.nextAllowedStatus(task.parsedStatus())
                                onQuickStatusAdvance(task, next)
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showCreateListDialog) {
        CreateTaskListDialog(
            currentUserId = currentUserId,
            teamMembers = teamMembers,
            onDismiss = { showCreateListDialog = false },
            onConfirm = { title, project, sprint, goal, authority, shared, dueMillis ->
                onCreateList(title, project, sprint, goal, authority, shared, dueMillis)
                showCreateListDialog = false
            }
        )
    }

    if (showCreateTaskDialog && selectedList != null) {
        CreateTaskDialog(
            list = selectedList,
            teamMembers = teamMembers,
            onDismiss = { showCreateTaskDialog = false },
            onConfirm = { title, desc, priority, points, assignee, dueMillis ->
                onCreateTask(selectedList, title, desc, priority, points, assignee, dueMillis)
                showCreateTaskDialog = false
            }
        )
    }

    val editingShareList = listToShare
    if (editingShareList != null) {
        ManageListSharingDialog(
            list = editingShareList,
            currentUserId = currentUserId,
            teamMembers = teamMembers,
            onDismiss = { listToShare = null },
            onSave = { authority, shared ->
                onUpdateListSharing(editingShareList, authority, shared)
                listToShare = null
            }
        )
    }
}

@Composable
private fun TaskRowCard(
    task: SprintTask,
    canContribute: Boolean,
    onClick: () -> Unit,
    onAdvanceStatus: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("task_item_card_${task.taskCode}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TaskCodeBadge(code = task.taskCode)
                    TaskPriorityBadge(priority = task.parsedPriority())
                    Text(
                        text = "${task.storyPoints} pts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TaskStatusChip(
                    status = task.parsedStatus(),
                    modifier = if (canContribute) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onAdvanceStatus)
                    } else Modifier
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (task.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = task.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Due date",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = formatShortDate(task.dueDateMillis),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (task.attachmentsCount > 0 || !task.driveFolderId.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (!task.driveFolderId.isNullOrBlank()) {
                                    Icons.Rounded.FolderShared
                                } else {
                                    Icons.Rounded.AttachFile
                                },
                                contentDescription = "Drive media attached",
                                tint = EmeraldSync,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${task.attachmentsCount} media",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldSync
                            )
                        }
                    }
                }
                Text(
                    text = task.assigneeName ?: "Unassigned",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskListDialog(
    currentUserId: String,
    teamMembers: List<TeamMember>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, AuthorityType, List<TeamMember>, Long) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }
    var sprintName by remember { mutableStateOf("Sprint 1") }
    var sprintGoal by remember { mutableStateOf("") }
    var selectedAuthority by remember { mutableStateOf(AuthorityType.CONTRIBUTOR) }
    val selectedMemberIds = remember { mutableStateListOf<String>() }
    val teammates = remember(teamMembers, currentUserId) {
        teamMembers.filter { it.userId != currentUserId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Coded Sprint List") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "A unique code number (e.g. API-4821) is generated automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("List Title *") },
                    placeholder = { Text("e.g. Payment Gateway & Auth") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("list_title_input")
                )
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project Name *") },
                    placeholder = { Text("e.g. Core Mobile App") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("list_project_input")
                )
                OutlinedTextField(
                    value = sprintName,
                    onValueChange = { sprintName = it },
                    label = { Text("Sprint Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sprintGoal,
                    onValueChange = { sprintGoal = it },
                    label = { Text("Sprint Goal (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Authority Type for Shared Members",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AuthorityType.entries.forEach { authType ->
                        FilterChip(
                            selected = selectedAuthority == authType,
                            onClick = { selectedAuthority = authType },
                            label = { Text(authType.label) }
                        )
                    }
                }
                Text(
                    text = selectedAuthority.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (teammates.isNotEmpty()) {
                    Text(
                        text = "Share With Team Members",
                        style = MaterialTheme.typography.titleSmall
                    )
                    teammates.forEach { member ->
                        val checked = member.userId in selectedMemberIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedMemberIds.remove(member.userId)
                                    else selectedMemberIds.add(member.userId)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) selectedMemberIds.add(member.userId)
                                    else selectedMemberIds.remove(member.userId)
                                }
                            )
                            Column {
                                Text(member.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    member.role,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = teammates.filter { it.userId in selectedMemberIds }
                    val twoWeeks = System.currentTimeMillis() + 14L * 86_400_000L
                    onConfirm(
                        title,
                        projectName,
                        sprintName,
                        sprintGoal,
                        selectedAuthority,
                        chosen,
                        twoWeeks
                    )
                },
                enabled = title.isNotBlank() && projectName.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_list_btn")
            ) {
                Text("Create List")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageListSharingDialog(
    list: TaskList,
    currentUserId: String,
    teamMembers: List<TeamMember>,
    onDismiss: () -> Unit,
    onSave: (AuthorityType, List<TeamMember>) -> Unit
) {
    var selectedAuthority by remember { mutableStateOf(list.parsedAuthority()) }
    val teammates = remember(teamMembers, list.ownerId) {
        teamMembers.filter { it.userId != list.ownerId }
    }
    val selectedIds = remember {
        mutableStateListOf<String>().apply {
            addAll(list.memberUids.filter { it != list.ownerId })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sharing & Authority · ${list.codeNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Authority Type", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AuthorityType.entries.forEach { auth ->
                        FilterChip(
                            selected = selectedAuthority == auth,
                            onClick = { selectedAuthority = auth },
                            label = { Text(auth.label) }
                        )
                    }
                }
                Text(
                    text = selectedAuthority.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Authorized Team Members", style = MaterialTheme.typography.titleSmall)
                if (teammates.isEmpty()) {
                    Text(
                        text = "Invite teammates using your Team Code in Profile to share this list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    teammates.forEach { member ->
                        val checked = member.userId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(member.userId)
                                    else selectedIds.add(member.userId)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) selectedIds.add(member.userId)
                                    else selectedIds.remove(member.userId)
                                }
                            )
                            Text("${member.displayName} (${member.role})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val chosen = teammates.filter { it.userId in selectedIds }
                onSave(selectedAuthority, chosen)
            }) {
                Text("Save Access")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskDialog(
    list: TaskList,
    teamMembers: List<TeamMember>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, TaskPriority, Long, TeamMember?, Long) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var points by remember { mutableLongStateOf(3L) }
    var dueInDays by remember { mutableLongStateOf(3L) }
    var selectedAssignee by remember { mutableStateOf<TeamMember?>(teamMembers.firstOrNull()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Task · ${list.codeNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title *") },
                    placeholder = { Text("e.g. Build offline retry queue") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Technical Notes") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Priority", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                Text("Story Points", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1L, 2L, 3L, 5L, 8L, 13L).forEach { pt ->
                        FilterChip(
                            selected = points == pt,
                            onClick = { points = pt },
                            label = { Text("$pt pt") }
                        )
                    }
                }
                Text("Due In", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1L to "Tomorrow", 3L to "3 Days", 7L to "1 Week", 14L to "2 Weeks").forEach { (days, label) ->
                        FilterChip(
                            selected = dueInDays == days,
                            onClick = { dueInDays = days },
                            label = { Text(label) }
                        )
                    }
                }
                if (teamMembers.isNotEmpty()) {
                    Text("Assignee", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        teamMembers.forEach { m ->
                            FilterChip(
                                selected = selectedAssignee?.userId == m.userId,
                                onClick = { selectedAssignee = m },
                                label = { Text(m.displayName) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dueMillis = System.currentTimeMillis() + dueInDays * 86_400_000L
                    onConfirm(title, description, priority, points, selectedAssignee, dueMillis)
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_task_btn")
            ) {
                Text("Add Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
