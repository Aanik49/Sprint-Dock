package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.drive.GoogleDriveService
import com.example.data.model.DEFAULT_ADMIN_EMAIL
import com.example.data.model.MemberCategory
import com.example.data.model.SprintTask
import com.example.data.model.SyncMetadata
import com.example.data.model.TaskList
import com.example.data.model.TaskStatus
import com.example.data.model.Team
import com.example.data.model.TeamMember
import com.example.data.model.UserProfile
import com.example.data.model.isDefaultAdminEmail
import com.example.data.notifications.SprintNotificationManager
import com.example.ui.components.AuthorityBadge
import com.example.ui.components.MemberAvatar
import com.example.ui.components.SyncStatusPill
import com.example.ui.components.TaskCodeBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.VioletReview

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    currentUserId: String,
    isAdmin: Boolean,
    currentCategory: MemberCategory,
    profile: UserProfile?,
    activeTeam: Team?,
    teamMembers: List<TeamMember>,
    taskLists: List<TaskList>,
    tasks: List<SprintTask>,
    offlineMode: Boolean,
    syncMetadata: SyncMetadata,
    driveConnected: Boolean,
    pendingDriveUploadsCount: Int,
    onToggleOfflineMode: (Boolean) -> Unit,
    onConnectDrive: () -> Unit,
    onSaveProfileAndNotifications: (String, String, Boolean, Boolean, Long, Boolean, Boolean) -> Unit,
    onSetMemberAdmin: (TeamMember, Boolean) -> Unit,
    onUpdateMemberCategory: (TeamMember, MemberCategory) -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onJoinTeam: (String) -> Unit,
    onTestDeadlineAlert: () -> Unit,
    onSendEmailDigest: () -> Unit,
    onCopyTeamCodeFeedback: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current

    var displayName by remember(profile?.displayName) {
        mutableStateOf(profile?.displayName ?: "Team Member")
    }
    var selectedCategory by remember(profile?.role, currentCategory) {
        mutableStateOf(profile?.parsedCategory() ?: currentCategory)
    }
    var emailNotif by remember(profile?.emailNotificationsEnabled) {
        mutableStateOf(profile?.emailNotificationsEnabled ?: true)
    }
    var deviceNotif by remember(profile?.deviceNotificationsEnabled) {
        mutableStateOf(profile?.deviceNotificationsEnabled ?: true)
    }
    var deadlineHours by remember(profile?.deadlineReminderHours) {
        mutableLongStateOf(profile?.deadlineReminderHours ?: 24L)
    }
    var notifyTaskUpdates by remember(profile?.notifyOnTaskUpdates) {
        mutableStateOf(profile?.notifyOnTaskUpdates ?: true)
    }
    var notifyDms by remember(profile?.notifyOnDirectMessages) {
        mutableStateOf(profile?.notifyOnDirectMessages ?: true)
    }
    var joinCodeInput by remember { mutableStateOf("") }
    var memberEditingCategory by remember { mutableStateOf<TeamMember?>(null) }
    val isDefaultAdmin = isDefaultAdminEmail(profile?.email)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            deviceNotif = true
            onTestDeadlineAlert()
        }
    }

    val assignedTasks = remember(tasks, currentUserId) {
        tasks.filter { it.assigneeId == currentUserId || it.creatorId == currentUserId }
    }
    val openAssignedCount = assignedTasks.count { it.parsedStatus() != TaskStatus.DONE }
    val completedAssignedCount = assignedTasks.count { it.parsedStatus() == TaskStatus.DONE }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("profile_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Header Card (Picture, Name, Gmail, Role, Assigned Tasks)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        MemberAvatar(
                            name = displayName,
                            photoUrl = profile?.photoUrl,
                            size = 64.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = profile?.email ?: "Google Workspace Account",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = selectedCategory.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        isDefaultAdmin -> VioletReview.copy(alpha = 0.22f)
                                        isAdmin -> EmeraldSync.copy(alpha = 0.22f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ) {
                                    Text(
                                        text = when {
                                            isDefaultAdmin -> "Default Admin"
                                            isAdmin -> "Workspace Admin"
                                            else -> "Standard Member"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            isDefaultAdmin -> VioletReview
                                            isAdmin -> EmeraldSync
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("profile_authority_badge")
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStatColumn("Active Tasks", openAssignedCount.toString())
                        ProfileStatColumn("Completed", completedAssignedCount.toString())
                        ProfileStatColumn(
                            if (isAdmin) "All Lists" else "Assigned",
                            if (isAdmin) taskLists.size.toString() else tasks.size.toString()
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Member Category",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("profile_category_selector")
                    ) {
                        MemberCategory.entries.forEach { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                label = { Text(category.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("category_chip_${category.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = selectedCategory.statusPermissionSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Admin-Only Team Authority & Category Management
        if (isAdmin) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_authority_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, VioletReview.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Admin Authority Controls",
                                tint = VioletReview
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Admin Authority & Member Roles",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Only Admins can grant Admin access & view all task lists. Default admin: $DEFAULT_ADMIN_EMAIL",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onOpenAdminDashboard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("profile_open_admin_dashboard_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Open full Admin Dashboard",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Full Admin Dashboard")
                        }

                        if (teamMembers.isEmpty()) {
                            Text(
                                text = "Invite teammates with your Team Code below to assign their categories or grant Admin access.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            teamMembers.forEachIndexed { index, member ->
                                if (index > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MemberAvatar(
                                        name = member.displayName,
                                        photoUrl = member.photoUrl,
                                        size = 38.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = member.displayName + if (member.userId == currentUserId) " (You)" else "",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { memberEditingCategory = member }
                                                    .testTag("edit_member_category_${member.userId}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Badge,
                                                        contentDescription = "Change member category",
                                                        modifier = Modifier.size(12.dp),
                                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                    Text(
                                                        text = member.parsedCategory().label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                }
                                            }
                                            if (member.defaultAdmin) {
                                                Text(
                                                    text = "Default Admin",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = VioletReview,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            } else if (member.workspaceAdmin) {
                                                Text(
                                                    text = "Admin",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = EmeraldSync,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    if (member.defaultAdmin) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = "Permanent Default Admin",
                                            tint = VioletReview,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Switch(
                                            checked = member.workspaceAdmin,
                                            onCheckedChange = { makeAdmin ->
                                                onSetMemberAdmin(member, makeAdmin)
                                            },
                                            modifier = Modifier.testTag("admin_toggle_${member.userId}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Authority & Accessible Lists / Groups Matrix
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = "List Authority Matrix",
                            tint = ElectricCobalt
                        )
                        Text(
                            text = "Authority & Group Access",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = if (isAdmin) {
                            "Admin access enabled — viewing all ${taskLists.size} workspace task list(s):"
                        } else {
                            "Standard Member View — Only Admins can view all task lists. Your assigned tasks appear in Dashboard & Tasks."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (isAdmin) {
                        if (taskLists.isEmpty()) {
                            Text(
                                text = "No sprint lists created yet. Create a list in the Tasks tab.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            taskLists.forEach { list ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TaskCodeBadge(code = list.codeNumber)
                                            Text(
                                                text = list.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Text(
                                            text = "${list.projectName} · ${list.sprintName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    AuthorityBadge(authority = list.effectiveAuthorityFor(currentUserId))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Offline Sync Mode & Google Drive Storage
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sync & Google Drive",
                            style = MaterialTheme.typography.titleMedium
                        )
                        SyncStatusPill(
                            offlineMode = offlineMode,
                            syncMetadata = syncMetadata,
                            onClick = { onToggleOfflineMode(!offlineMode) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (offlineMode) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                                contentDescription = "Offline Synchronization Mode",
                                tint = if (offlineMode) AmberWarn else EmeraldSync
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Offline Synchronization Mode",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (offlineMode) {
                                        "Working locally — auto-syncs when switched back online"
                                    } else {
                                        "Real-time cloud sync active across all team devices"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = offlineMode,
                            onCheckedChange = onToggleOfflineMode,
                            modifier = Modifier.testTag("offline_mode_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderShared,
                                contentDescription = "Google Drive Storage",
                                tint = if (driveConnected) EmeraldSync else ElectricCobalt
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (driveConnected) "Shared Google Drive Linked" else "Shared Google Drive Folder",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (pendingDriveUploadsCount > 0) {
                                        "$pendingDriveUploadsCount media file(s) queued for folder ${GoogleDriveService.SHARED_ROOT_FOLDER_ID.take(10)}..."
                                    } else {
                                        "Folder ID: ${GoogleDriveService.SHARED_ROOT_FOLDER_ID.take(14)}... (auto-creates per-task subfolders)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onConnectDrive,
                                modifier = Modifier.testTag("profile_connect_drive_btn")
                            ) {
                                Text(if (driveConnected) "Reconnect Drive" else "Connect Drive")
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(GoogleDriveService.SHARED_ROOT_FOLDER_URL)
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier.testTag("profile_open_shared_drive_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open shared Google Drive folder",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Shared Folder")
                            }
                        }
                    }
                }
            }
        }

        // Mail & Device Notification Settings
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "Notification Settings",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Mail & Device Notifications",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    NotificationToggleRow(
                        title = "Device Push Alerts",
                        subtitle = "Android notifications for deadlines & task changes",
                        checked = deviceNotif,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !SprintNotificationManager.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                deviceNotif = enabled
                            }
                        },
                        testTag = "device_notif_switch"
                    )

                    NotificationToggleRow(
                        title = "Email Deadline Alerts",
                        subtitle = "Mail alerts to ${profile?.email ?: "your Gmail"} for impending due dates",
                        checked = emailNotif,
                        onCheckedChange = { emailNotif = it },
                        testTag = "email_notif_switch"
                    )

                    NotificationToggleRow(
                        title = "Task Status & Media Updates",
                        subtitle = "Alert when teammates move tasks or upload Drive files",
                        checked = notifyTaskUpdates,
                        onCheckedChange = { notifyTaskUpdates = it },
                        testTag = "task_update_notif_switch"
                    )

                    NotificationToggleRow(
                        title = "Direct Message Alerts",
                        subtitle = "Notify on incoming team DMs and sprint channel pings",
                        checked = notifyDms,
                        onCheckedChange = { notifyDms = it },
                        testTag = "dm_notif_switch"
                    )

                    Text(
                        text = "Deadline Alert Lead Time",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6L to "6h before", 12L to "12h before", 24L to "24h before", 48L to "48h before")
                            .forEach { (hrs, label) ->
                                FilterChip(
                                    selected = deadlineHours == hrs,
                                    onClick = { deadlineHours = hrs },
                                    label = { Text(label) }
                                )
                            }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !SprintNotificationManager.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onTestDeadlineAlert()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_device_alert_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = "Test device alert",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Alert")
                        }

                        OutlinedButton(
                            onClick = onSendEmailDigest,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_mail_digest_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Email,
                                contentDescription = "Send mail digest",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mail Digest")
                        }
                    }

                    Button(
                        onClick = {
                            onSaveProfileAndNotifications(
                                selectedCategory.label,
                                displayName,
                                emailNotif,
                                deviceNotif,
                                deadlineHours,
                                notifyTaskUpdates,
                                notifyDms
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_profile_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save preferences",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Profile & Notification Settings")
                    }
                }
            }
        }

        // Team Workspace & Join Code (10-15 Members)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GroupAdd,
                            contentDescription = "Team Invite",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Team Workspace (${teamMembers.size}/15)",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    if (activeTeam != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = activeTeam.name,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Invite Code: ${activeTeam.joinCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Team Join Code", activeTeam.joinCode))
                                        onCopyTeamCodeFeedback("Copied team code ${activeTeam.joinCode}")
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy team join code"
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = joinCodeInput,
                            onValueChange = { joinCodeInput = it.uppercase() },
                            label = { Text("Join Another Team Code") },
                            placeholder = { Text("SD-7K4M") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (joinCodeInput.isNotBlank()) {
                                    onJoinTeam(joinCodeInput)
                                    joinCodeInput = ""
                                }
                            },
                            enabled = joinCodeInput.length >= 4,
                            modifier = Modifier.height(52.dp)
                        ) {
                            Text("Join")
                        }
                    }
                }
            }
        }

        // Sign Out
        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "Sign out",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out of Google Account")
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    val editingMember = memberEditingCategory
    if (editingMember != null) {
        var pickedCategory by remember(editingMember.id) {
            mutableStateOf(editingMember.parsedCategory())
        }
        AlertDialog(
            onDismissRequest = { memberEditingCategory = null },
            title = { Text("Category · ${editingMember.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MemberCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = pickedCategory == cat,
                                onClick = { pickedCategory = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    Text(
                        text = pickedCategory.statusPermissionSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateMemberCategory(editingMember, pickedCategory)
                    memberEditingCategory = null
                }) {
                    Text("Save Category")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberEditingCategory = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ProfileStatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
