package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DEFAULT_ADMIN_EMAIL
import com.example.data.model.MemberCategory
import com.example.data.model.SprintTask
import com.example.data.model.TaskList
import com.example.data.model.TaskStatus
import com.example.data.model.Team
import com.example.data.model.TeamMember
import com.example.data.model.UserProfile
import com.example.data.model.isDefaultAdminEmail
import com.example.ui.components.AdminAnalyticsSection
import com.example.ui.components.AuthorityBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.TaskCodeBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.VioletReview

private enum class AdminSectionTab(val label: String) {
    ANALYTICS("Analytics & Burndown"),
    TEAM_ROLES("Team & Roles")
}

private enum class AdminRosterFilter(val label: String) {
    ALL("All"),
    ADMINS("Admins"),
    STANDARD("Members")
}

private data class PendingAdminToggle(
    val member: TeamMember,
    val promoteToAdmin: Boolean
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    currentUserId: String,
    profile: UserProfile?,
    activeTeam: Team?,
    teamMembers: List<TeamMember>,
    taskLists: List<TaskList>,
    tasks: List<SprintTask>,
    snackbarHostState: SnackbarHostState? = null,
    onBack: (() -> Unit)? = null,
    onSetMemberAdmin: (TeamMember, Boolean) -> Unit,
    onUpdateMemberCategory: (TeamMember, MemberCategory) -> Unit,
    onOpenTaskList: (String?) -> Unit,
    onCopyTeamCodeFeedback: (String) -> Unit
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val isDefaultAdmin = isDefaultAdminEmail(profile?.email)

    var selectedSection by remember { mutableStateOf(AdminSectionTab.ANALYTICS) }
    var searchQuery by remember { mutableStateOf("") }
    var authorityFilter by remember { mutableStateOf(AdminRosterFilter.ALL) }
    var categoryFilter by remember { mutableStateOf<MemberCategory?>(null) }
    var expandedMemberId by remember { mutableStateOf<String?>(null) }
    var showPermissionsGuide by remember { mutableStateOf(false) }
    var pendingAdminToggle by remember { mutableStateOf<PendingAdminToggle?>(null) }

    val sortedMembers = remember(teamMembers) {
        teamMembers.sortedWith(
            compareByDescending<TeamMember> { it.defaultAdmin }
                .thenByDescending { it.workspaceAdmin }
                .thenBy { it.displayName.lowercase() }
        )
    }

    val filteredMembers = remember(sortedMembers, searchQuery, authorityFilter, categoryFilter) {
        val q = searchQuery.trim().lowercase()
        sortedMembers.filter { member ->
            val matchesQuery = q.isEmpty() ||
                member.displayName.lowercase().contains(q) ||
                member.parsedCategory().label.lowercase().contains(q)
            val matchesAuthority = when (authorityFilter) {
                AdminRosterFilter.ALL -> true
                AdminRosterFilter.ADMINS -> member.workspaceAdmin || member.defaultAdmin
                AdminRosterFilter.STANDARD -> !member.workspaceAdmin && !member.defaultAdmin
            }
            val matchesCategory = categoryFilter == null || member.parsedCategory() == categoryFilter
            matchesQuery && matchesAuthority && matchesCategory
        }
    }

    val adminCount = remember(teamMembers) {
        teamMembers.count { it.workspaceAdmin || it.defaultAdmin }
    }
    val openTasksCount = remember(tasks) {
        tasks.count { it.parsedStatus() != TaskStatus.DONE }
    }
    val tasksByAssignee = remember(tasks) {
        tasks.groupingBy { it.assigneeId.orEmpty() }.eachCount()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            if (snackbarHostState != null) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Admin Dashboard",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = activeTeam?.name ?: "Workspace Controls",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("admin_dashboard_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back from Admin Dashboard"
                            )
                        }
                    }
                )
            }
        }
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
                    .testTag("admin_dashboard_screen"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
        // Hero Header Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, VioletReview.copy(alpha = 0.45f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    VioletReview.copy(alpha = 0.22f),
                                    ElectricCobalt.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AdminPanelSettings,
                                        contentDescription = "Admin Command Center",
                                        tint = VioletReview,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = if (isDefaultAdmin) "DEFAULT ADMIN CONSOLE" else "ADMIN CONSOLE",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = VioletReview,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Team Authority & Roles",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${activeTeam?.name ?: "SprintDock Team"} · Primary Admin: $DEFAULT_ADMIN_EMAIL",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (activeTeam != null && activeTeam.joinCode.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(
                                                ClipData.newPlainText("Team Invite Code", activeTeam.joinCode)
                                            )
                                            onCopyTeamCodeFeedback("Copied invite code ${activeTeam.joinCode}")
                                        }
                                        .testTag("admin_copy_invite_code")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = activeTeam.joinCode,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy team invite code",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AdminMetricCell(
                                label = "Members",
                                value = "${teamMembers.size}/15",
                                tint = ElectricCyan,
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricCell(
                                label = "Admins",
                                value = adminCount.toString(),
                                tint = VioletReview,
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricCell(
                                label = "Task Lists",
                                value = taskLists.size.toString(),
                                tint = ElectricCobalt,
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricCell(
                                label = "Open Tasks",
                                value = openTasksCount.toString(),
                                tint = EmeraldSync,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Section Switcher: Analytics & Burndown vs Team & Roles
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdminSectionTab.entries.forEach { tab ->
                    val active = selectedSection == tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedSection = tab }
                            .testTag("admin_tab_${tab.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (tab == AdminSectionTab.ANALYTICS) {
                                    Icons.Rounded.Analytics
                                } else {
                                    Icons.Rounded.Group
                                },
                                contentDescription = tab.label,
                                tint = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (selectedSection == AdminSectionTab.ANALYTICS) {
            item {
                AdminAnalyticsSection(
                    teamMembers = teamMembers,
                    tasks = tasks,
                    taskLists = taskLists,
                    onSelectMember = { member ->
                        searchQuery = member.displayName
                        expandedMemberId = member.id
                        selectedSection = AdminSectionTab.TEAM_ROLES
                    }
                )
            }
        }

        if (selectedSection == AdminSectionTab.TEAM_ROLES) {

        // Collapsible Category Status Permissions Reference
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showPermissionsGuide = !showPermissionsGuide }
                    .testTag("admin_permissions_guide_toggle"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "Category status permissions",
                                tint = ElectricCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Category Status Matrix",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = if (showPermissionsGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showPermissionsGuide) "Collapse matrix" else "Expand matrix",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(
                        visible = showPermissionsGuide,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PermissionRuleRow(
                                roles = "Team Lead · CEO · CTO",
                                access = "To Do, In Progress, In Review, Done + identical full role authority",
                                accent = VioletReview
                            )
                            PermissionRuleRow(
                                roles = "Android Dev · Game Dev · Artist",
                                access = "To Do, In Progress, Done",
                                accent = ElectricCobalt
                            )
                            PermissionRuleRow(
                                roles = "QA",
                                access = "In Review, Done",
                                accent = AmberWarn
                            )
                            PermissionRuleRow(
                                roles = "Admin Authority",
                                access = "View all task lists, create lists/tasks, promote or demote members",
                                accent = EmeraldSync
                            )
                        }
                    }
                }
            }
        }

        // Search & Filter Controls
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search member by name or category...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search members"
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_member_search_input")
                )

                // Authority Filter Row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AdminRosterFilter.entries) { filter ->
                        val count = when (filter) {
                            AdminRosterFilter.ALL -> teamMembers.size
                            AdminRosterFilter.ADMINS -> adminCount
                            AdminRosterFilter.STANDARD -> (teamMembers.size - adminCount).coerceAtLeast(0)
                        }
                        FilterChip(
                            selected = authorityFilter == filter,
                            onClick = { authorityFilter = filter },
                            label = { Text("${filter.label} ($count)") },
                            modifier = Modifier.testTag("admin_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                // Category Filter Row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = categoryFilter == null,
                            onClick = { categoryFilter = null },
                            label = { Text("All Categories") }
                        )
                    }
                    items(MemberCategory.entries) { cat ->
                        val catCount = teamMembers.count { it.parsedCategory() == cat }
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = {
                                categoryFilter = if (categoryFilter == cat) null else cat
                            },
                            label = {
                                Text(if (catCount > 0) "${cat.label} ($catCount)" else cat.label)
                            },
                            modifier = Modifier.testTag("admin_cat_filter_${cat.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Roster Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Team Roster (${filteredMembers.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Tap category to edit",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Member Management Cards
        if (filteredMembers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Group,
                    title = if (teamMembers.isEmpty()) "No Team Members Yet" else "No Matching Members",
                    subtitle = if (teamMembers.isEmpty()) {
                        "Share your invite code (${activeTeam?.joinCode ?: "available in Profile"}) so teammates can join and appear here for category & admin management."
                    } else {
                        "Try clearing your search or category filter to view all members."
                    }
                )
            }
        } else {
            items(filteredMembers, key = { it.id }) { member ->
                val isExpanded = expandedMemberId == member.id
                val assignedCount = tasksByAssignee[member.userId] ?: 0
                AdminMemberCard(
                    member = member,
                    isSelf = member.userId == currentUserId,
                    assignedTasksCount = assignedCount,
                    isCategoryPickerExpanded = isExpanded,
                    onToggleCategoryPicker = {
                        expandedMemberId = if (isExpanded) null else member.id
                    },
                    onSelectCategory = { newCategory ->
                        if (newCategory != member.parsedCategory()) {
                            onUpdateMemberCategory(member, newCategory)
                        }
                        expandedMemberId = null
                    },
                    onRequestAdminToggle = { promote ->
                        pendingAdminToggle = PendingAdminToggle(member, promote)
                    }
                )
            }
        }

        // Workspace Task Lists Oversight Strip
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "All Task Lists Oversight (${taskLists.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = { onOpenTaskList(null) },
                    modifier = Modifier.testTag("admin_open_all_lists_btn")
                ) {
                    Text("Manage Lists")
                }
            }
        }

        if (taskLists.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "No task lists created yet. Open the Tasks tab to create a sprint list and assign tasks to team members.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(taskLists, key = { it.id }) { list ->
                        val listTasks = tasks.filter { it.listId == list.id }
                        val doneCount = listTasks.count { it.parsedStatus() == TaskStatus.DONE }
                        Surface(
                            modifier = Modifier
                                .width(230.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenTaskList(list.id) }
                                .testTag("admin_list_card_${list.codeNumber}"),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TaskCodeBadge(code = list.codeNumber)
                                    AuthorityBadge(authority = list.parsedAuthority().name)
                                }
                                Text(
                                    text = list.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${list.projectName} · $doneCount/${listTasks.size} done",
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

        item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    // Confirmation dialog for promoting / revoking Admin authority
    val pending = pendingAdminToggle
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingAdminToggle = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = "Confirm admin authority change",
                    tint = if (pending.promoteToAdmin) EmeraldSync else AmberWarn
                )
            },
            title = {
                Text(
                    if (pending.promoteToAdmin) {
                        "Promote to Admin?"
                    } else {
                        "Revoke Admin Access?"
                    }
                )
            },
            text = {
                Text(
                    if (pending.promoteToAdmin) {
                        "${pending.member.displayName} will be able to view all task lists, create and manage lists, update member categories, and promote other members to Admin."
                    } else {
                        "${pending.member.displayName} will switch to Standard Member access and will only see tasks explicitly assigned to them."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetMemberAdmin(pending.member, pending.promoteToAdmin)
                        pendingAdminToggle = null
                    },
                    colors = if (pending.promoteToAdmin) {
                        ButtonDefaults.buttonColors(containerColor = EmeraldSync)
                    } else {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier.testTag("confirm_admin_change_btn")
                ) {
                    Text(if (pending.promoteToAdmin) "Promote to Admin" else "Revoke Admin")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAdminToggle = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminMemberCard(
    member: TeamMember,
    isSelf: Boolean,
    assignedTasksCount: Int,
    isCategoryPickerExpanded: Boolean,
    onToggleCategoryPicker: () -> Unit,
    onSelectCategory: (MemberCategory) -> Unit,
    onRequestAdminToggle: (Boolean) -> Unit
) {
    val category = member.parsedCategory()
    val hasAdmin = member.workspaceAdmin || member.defaultAdmin
    val accentColor = when {
        member.defaultAdmin -> VioletReview
        member.workspaceAdmin -> EmeraldSync
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_member_card_${member.userId}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (hasAdmin) 1.25.dp else 1.dp,
            color = if (hasAdmin) accentColor.copy(alpha = 0.55f) else accentColor
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MemberAvatar(
                    name = member.displayName,
                    photoUrl = member.photoUrl,
                    size = 46.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isSelf) {
                            Text(
                                text = "(You)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = when {
                                member.defaultAdmin -> VioletReview.copy(alpha = 0.2f)
                                member.workspaceAdmin -> EmeraldSync.copy(alpha = 0.2f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        member.defaultAdmin -> Icons.Rounded.Lock
                                        member.workspaceAdmin -> Icons.Rounded.VerifiedUser
                                        else -> Icons.Rounded.Badge
                                    },
                                    contentDescription = "Member authority level",
                                    tint = when {
                                        member.defaultAdmin -> VioletReview
                                        member.workspaceAdmin -> EmeraldSync
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = when {
                                        member.defaultAdmin -> "Default Admin"
                                        member.workspaceAdmin -> "Admin"
                                        else -> "Standard Member"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        member.defaultAdmin -> VioletReview
                                        member.workspaceAdmin -> EmeraldSync
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = "$assignedTasksCount task${if (assignedTasksCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Action Row: Category Picker Toggle + Admin Promotion Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onToggleCategoryPicker,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("admin_category_btn_${member.userId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Badge,
                        contentDescription = "Change member category",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (isCategoryPickerExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Toggle category selector",
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (member.defaultAdmin) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VioletReview.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Permanent Default Admin",
                                tint = VioletReview,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Locked Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = VioletReview,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (member.workspaceAdmin) "Admin" else "Make Admin",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (member.workspaceAdmin) EmeraldSync else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        Switch(
                            checked = member.workspaceAdmin,
                            onCheckedChange = { checked -> onRequestAdminToggle(checked) },
                            modifier = Modifier.testTag("admin_dashboard_promote_switch_${member.userId}")
                        )
                    }
                }
            }

            // Expandable Inline 7-Category Selector
            AnimatedVisibility(
                visible = isCategoryPickerExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Assign Member Category",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MemberCategory.entries.forEach { cat ->
                            val selected = cat == category
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectCategory(cat) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected category",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("admin_pick_cat_${member.userId}_${cat.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = category.statusPermissionSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCell(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = tint,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun PermissionRuleRow(
    roles: String,
    access: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(RoundedCornerShape(50))
                .background(accent)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = roles,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = access,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
