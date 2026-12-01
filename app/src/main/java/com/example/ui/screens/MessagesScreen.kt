package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DirectMessage
import com.example.data.model.DirectThread
import com.example.data.model.SmartMentionParser
import com.example.data.model.SprintTask
import com.example.data.model.TeamMember
import com.example.data.model.ThreadType
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.TaskCodeBadge
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.VioletReview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesScreen(
    currentUserId: String,
    threads: List<DirectThread>,
    selectedThread: DirectThread?,
    messages: List<DirectMessage>,
    teamMembers: List<TeamMember>,
    tasks: List<SprintTask>,
    onSelectThread: (String?) -> Unit,
    onCreateThread: (String, ThreadType, List<TeamMember>) -> Unit,
    onSendMessage: (DirectThread, String, String?) -> Unit,
    onOpenTaskByCode: (String) -> Unit,
    onSendMentionEmail: (DirectThread, DirectMessage) -> Unit
) {
    var showNewThreadDialog by remember { mutableStateOf(false) }

    if (selectedThread != null) {
        BackHandler { onSelectThread(null) }
        ThreadConversationScreen(
            currentUserId = currentUserId,
            thread = selectedThread,
            messages = messages,
            teamMembers = teamMembers,
            tasks = tasks,
            onBack = { onSelectThread(null) },
            onSend = { text, code -> onSendMessage(selectedThread, text, code) },
            onOpenTaskByCode = onOpenTaskByCode,
            onSendMentionEmail = { msg -> onSendMentionEmail(selectedThread, msg) }
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewThreadDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("new_message_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddComment,
                    contentDescription = "Start direct message or team channel"
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .testTag("messages_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Team Messaging",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Direct messages & sprint channels synced in real time",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (threads.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Forum,
                        title = "Start a Team Conversation",
                        subtitle = "Create a direct message with a teammate or spin up a sprint channel to coordinate PR reviews and blockers."
                    )
                }
            } else {
                items(threads, key = { it.id }) { thread ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectThread(thread.id) }
                            .testTag("thread_card_${thread.id}"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberAvatar(
                                name = thread.title.removePrefix("#"),
                                photoUrl = null,
                                size = 44.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = thread.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (thread.parsedThreadType() == ThreadType.DIRECT) "DM" else "${thread.memberUids.size} members",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "${thread.lastMessageSenderName}: ${thread.lastMessageText}",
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

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showNewThreadDialog) {
        CreateThreadDialog(
            currentUserId = currentUserId,
            teamMembers = teamMembers,
            onDismiss = { showNewThreadDialog = false },
            onCreate = { title, type, members ->
                onCreateThread(title, type, members)
                showNewThreadDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadConversationScreen(
    currentUserId: String,
    thread: DirectThread,
    messages: List<DirectMessage>,
    teamMembers: List<TeamMember>,
    tasks: List<SprintTask>,
    onBack: () -> Unit,
    onSend: (String, String?) -> Unit,
    onOpenTaskByCode: (String) -> Unit,
    onSendMentionEmail: (DirectMessage) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var linkedTaskCode by remember { mutableStateOf<String?>(null) }

    val tasksByCode = remember(tasks) {
        tasks.associateBy { it.taskCode.uppercase() }
    }
    val activeTrigger = remember(draft) { SmartMentionParser.activeTriggerToken(draft) }
    val suggestedMembers = remember(activeTrigger, teamMembers) {
        if (activeTrigger?.first == '@') {
            val q = activeTrigger.second.lowercase()
            teamMembers.filter {
                q.isEmpty() ||
                    it.displayName.lowercase().contains(q) ||
                    it.parsedCategory().label.lowercase().contains(q)
            }.take(6)
        } else {
            emptyList()
        }
    }
    val suggestedTasks = remember(activeTrigger, tasks) {
        if (activeTrigger?.first == '#') {
            val q = activeTrigger.second.lowercase()
            tasks.filter {
                q.isEmpty() ||
                    it.taskCode.lowercase().contains(q) ||
                    it.title.lowercase().contains(q)
            }.take(6)
        } else {
            emptyList()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = thread.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = thread.memberNames.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to messages"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Forum,
                            title = "No Messages Yet",
                            subtitle = "Type @Name to mention a teammate or #TASK-CODE to link a sprint task card."
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val isMe = msg.senderId == currentUserId
                        val linkedCodes = remember(msg) { msg.allLinkedTaskCodes() }
                        val isMentioningMe = currentUserId in msg.mentionedUids
                        val styledText = remember(msg.text, isMe) {
                            formatSmartMessageText(
                                text = msg.text,
                                mentionColor = if (isMe) CyanGlow else VioletReview,
                                taskColor = if (isMe) Color.White else ElectricCyan
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                modifier = Modifier.widthIn(max = 310.dp),
                                shape = RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = if (isMe) 16.dp else 4.dp,
                                    bottomEnd = if (isMe) 4.dp else 16.dp
                                ),
                                color = if (isMe) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainer,
                                border = when {
                                    isMentioningMe && !isMe -> BorderStroke(1.5.dp, ElectricCyan)
                                    isMe -> null
                                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!isMe) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${msg.senderName} · ${msg.senderRole}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (isMentioningMe) {
                                                Text(
                                                    text = "@you",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ElectricCyan,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = styledText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isMe) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurface
                                    )

                                    // Interactive Mini Task Cards for every linked #TASK-CODE
                                    if (linkedCodes.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            linkedCodes.forEach { code ->
                                                val matchedTask = tasksByCode[code]
                                                Surface(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable { onOpenTaskByCode(code) }
                                                        .testTag("chat_task_link_$code"),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isMe) {
                                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.28f)
                                                        else ElectricCyan.copy(alpha = 0.4f)
                                                    )
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = "#$code",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = if (isMe) CyanGlow else ElectricCyan,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                            Text(
                                                                text = matchedTask?.title ?: "Tap to inspect sprint task",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = if (isMe) MaterialTheme.colorScheme.onPrimary
                                                                else MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (matchedTask != null) {
                                                                Text(
                                                                    text = "${matchedTask.parsedStatus().label} · ${matchedTask.assigneeName ?: "Unassigned"}",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1
                                                                )
                                                            }
                                                        }
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                            contentDescription = "Open linked task $code",
                                                            tint = if (isMe) MaterialTheme.colorScheme.onPrimary
                                                            else ElectricCyan,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Targeted Email Alert Action for Messages with @Mentions or #Task Links
                                    if (msg.mentionedUids.isNotEmpty() || linkedCodes.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { onSendMentionEmail(msg) }
                                                    .testTag("chat_email_alert_${msg.id}"),
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isMe) {
                                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
                                                } else {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Email,
                                                        contentDescription = "Send email alert for mention",
                                                        tint = if (isMe) MaterialTheme.colorScheme.onPrimary
                                                        else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = "Email Alert",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isMe) MaterialTheme.colorScheme.onPrimary
                                                        else MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live @Name / #TASK-CODE Autocomplete Popup Strip
            if (suggestedMembers.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mention_autocomplete_strip")
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(suggestedMembers, key = { it.userId }) { member ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    draft = SmartMentionParser.replaceActiveTriggerToken(
                                        draft = draft,
                                        replacement = "@${member.displayName}"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AlternateEmail,
                                        contentDescription = "Mention ${member.displayName}",
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${member.displayName} · ${member.parsedCategory().label}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("mention_suggestion_${member.userId}")
                            )
                        }
                    }
                }
            } else if (suggestedTasks.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_autocomplete_strip")
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(suggestedTasks, key = { it.id }) { task ->
                            FilterChip(
                                selected = linkedTaskCode == task.taskCode,
                                onClick = {
                                    draft = SmartMentionParser.replaceActiveTriggerToken(
                                        draft = draft,
                                        replacement = "#${task.taskCode}"
                                    )
                                    linkedTaskCode = task.taskCode
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Tag,
                                        contentDescription = "Link task ${task.taskCode}",
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${task.taskCode} · ${task.title.take(22)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("task_suggestion_${task.taskCode}")
                            )
                        }
                    }
                }
            } else if (tasks.isNotEmpty()) {
                // Quick task code reference strip when not actively autocompleting
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(tasks.take(8), key = { it.id }) { task ->
                        FilterChip(
                            selected = linkedTaskCode == task.taskCode,
                            onClick = {
                                if (linkedTaskCode == task.taskCode) {
                                    linkedTaskCode = null
                                } else {
                                    linkedTaskCode = task.taskCode
                                    if (!draft.contains("#${task.taskCode}", ignoreCase = true)) {
                                        draft = if (draft.isBlank()) "#${task.taskCode} " else "${draft.trimEnd()} #${task.taskCode} "
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Tag,
                                    contentDescription = "Tag task",
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = { Text(task.taskCode, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            // Message Composer
            Surface(
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = {
                            Text(
                                if (linkedTaskCode != null) "Message about #$linkedTaskCode..."
                                else "Type @Name or #TASK-CODE..."
                            )
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSend(draft, linkedTaskCode)
                                draft = ""
                                linkedTaskCode = null
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.testTag("send_message_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private val SMART_TOKEN_REGEX = Regex("(#[A-Za-z]{2,4}-[0-9A-Za-z]{3,6}(?:-[0-9]{1,3})?|@[A-Za-z0-9_.-]+(?:\\s+[A-Za-z0-9_.-]+)?)")

private fun formatSmartMessageText(
    text: String,
    mentionColor: Color,
    taskColor: Color
): AnnotatedString = buildAnnotatedString {
    append(text)
    SMART_TOKEN_REGEX.findAll(text).forEach { match ->
        val token = match.value
        val style = if (token.startsWith("#")) {
            SpanStyle(
                color = taskColor,
                fontWeight = FontWeight.Bold,
                textDecoration = TextDecoration.Underline
            )
        } else {
            SpanStyle(
                color = mentionColor,
                fontWeight = FontWeight.Bold
            )
        }
        addStyle(style, match.range.first, match.range.last + 1)
    }
}

@Composable
private fun CreateThreadDialog(
    currentUserId: String,
    teamMembers: List<TeamMember>,
    onDismiss: () -> Unit,
    onCreate: (String, ThreadType, List<TeamMember>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var threadType by remember { mutableStateOf(ThreadType.GROUP) }
    val selectedIds = remember { mutableStateListOf<String>() }
    val teammates = remember(teamMembers, currentUserId) {
        teamMembers.filter { it.userId != currentUserId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Conversation") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThreadType.entries.forEach { t ->
                        FilterChip(
                            selected = threadType == t,
                            onClick = { threadType = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (threadType == ThreadType.GROUP) "Channel Name *" else "DM Title *") },
                    placeholder = { Text(if (threadType == ThreadType.GROUP) "#mobile-release" else "Quick Sync") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (teammates.isNotEmpty()) {
                    Text("Participants", style = MaterialTheme.typography.titleSmall)
                    teammates.forEach { m ->
                        val checked = m.userId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(m.userId)
                                    else selectedIds.add(m.userId)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) selectedIds.add(m.userId)
                                    else selectedIds.remove(m.userId)
                                }
                            )
                            Text("${m.displayName} (${m.role})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = teammates.filter { it.userId in selectedIds }
                    onCreate(title, threadType, chosen)
                },
                enabled = title.isNotBlank()
            ) {
                Text("Start")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
