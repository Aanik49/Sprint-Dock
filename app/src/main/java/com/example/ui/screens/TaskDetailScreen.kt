package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.drive.GoogleDriveService
import com.example.data.model.AttachmentSyncStatus
import com.example.data.model.BugSeverity
import com.example.data.model.MediaType
import com.example.data.model.MemberCategory
import com.example.data.model.QaBugReport
import com.example.data.model.SprintTask
import com.example.data.model.TaskAttachment
import com.example.data.model.TaskStatus
import com.example.ui.components.AuthorityBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ScreenshotAnnotatorDialog
import com.example.ui.components.TaskCodeBadge
import com.example.ui.components.TaskPriorityBadge
import com.example.ui.components.formatShortDate
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralUrgent
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.VioletReview

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailScreen(
    currentUserId: String,
    isAdmin: Boolean,
    currentCategory: MemberCategory,
    task: SprintTask,
    attachments: List<TaskAttachment>,
    bugReports: List<QaBugReport>,
    driveConnected: Boolean,
    driveAccessToken: String?,
    uploadingMedia: Boolean,
    syncingDriveMedia: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onConnectDrive: () -> Unit,
    onRefreshFromDrive: () -> Unit,
    onStatusChange: (TaskStatus) -> Unit,
    onUpdateDescription: (String) -> Unit,
    onAttachMedia: (Uri, MediaType) -> Unit,
    onSubmitQaBugReport: (BugSeverity, String, String, Boolean, Uri?, MediaType, Boolean) -> Unit,
    onToggleBugResolved: (QaBugReport) -> Unit,
    onDeleteTask: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val canContribute = task.canContribute(currentUserId, isAdmin)
    val canDelete = task.canDelete(currentUserId, isAdmin, currentCategory)
    val canRunQaReview = task.canRunQaReview(currentUserId, isAdmin, currentCategory)

    var notesText by remember(task.id, task.description) { mutableStateOf(task.description) }
    var previewAttachment by remember { mutableStateOf<TaskAttachment?>(null) }
    var pendingAnnotateUri by remember { mutableStateOf<Uri?>(null) }
    var showQaBugDialog by remember { mutableStateOf(false) }

    // Google Play compliant zero-permission Android Photo Picker for Images & Videos
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachMedia(uri, MediaType.IMAGE)
        }
    }

    val annotateImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingAnnotateUri = uri
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachMedia(uri, MediaType.VIDEO)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = task.taskCode,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = task.projectName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("task_detail_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to tasks"
                        )
                    }
                },
                actions = {
                    if (canDelete) {
                        IconButton(
                            onClick = onDeleteTask,
                            modifier = Modifier.testTag("delete_task_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete task",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("task_detail_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Task Title & Badges
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TaskCodeBadge(code = task.listCode)
                        TaskPriorityBadge(priority = task.parsedPriority())
                        AuthorityBadge(
                            authority = if (task.listOwnerId == currentUserId) "OWNER"
                            else task.listAuthorityType
                        )
                    }
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Due date",
                                tint = AmberWarn,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Due ${formatShortDate(task.dueDateMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Assignee: ${task.assigneeName ?: "Unassigned"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${task.storyPoints} pts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Status Selector
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Task Status",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TaskStatus.entries.forEach { st ->
                            val canSelect = canContribute && currentCategory.canSelectStatus(st)
                            FilterChip(
                                selected = task.parsedStatus() == st,
                                onClick = { if (canSelect) onStatusChange(st) },
                                enabled = canSelect,
                                label = { Text(st.label) },
                                modifier = Modifier.testTag("task_status_chip_${st.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = "${currentCategory.label} · ${currentCategory.statusPermissionSummary()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // QA Bug-Repro & Review Card
            item {
                val openBugCount = bugReports.count { !it.resolved }.coerceAtLeast(task.openBugsCount.toInt())
                val lastSeverity = task.parsedLastBugSeverity()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_review_section_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (openBugCount > 0) CoralUrgent.copy(alpha = 0.55f)
                        else VioletReview.copy(alpha = 0.35f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BugReport,
                                    contentDescription = "QA Bug-Repro and Review",
                                    tint = if (openBugCount > 0) CoralUrgent else VioletReview,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column {
                                    Text(
                                        text = "QA Bug-Repro & Review",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (openBugCount > 0) {
                                            "$openBugCount open bug${if (openBugCount == 1) "" else "s"} logged"
                                        } else {
                                            "Attach annotated screenshots or videos & request changes"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (openBugCount > 0) CoralUrgent
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (lastSeverity != null && openBugCount > 0) {
                                BugSeverityPill(severity = lastSeverity)
                            }
                        }

                        if (!task.lastQaNote.isNullOrBlank() && openBugCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CoralUrgent.copy(alpha = 0.1f)
                            ) {
                                Text(
                                    text = "Latest QA note: ${task.lastQaNote}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }

                        if (canRunQaReview) {
                            Button(
                                onClick = { showQaBugDialog = true },
                                enabled = !uploadingMedia,
                                colors = ButtonDefaults.buttonColors(containerColor = CoralUrgent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("qa_request_changes_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = "Log bug or request changes",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Log Bug / Request Changes")
                            }
                        }

                        if (bugReports.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                bugReports.forEach { report ->
                                    QaBugReportCard(
                                        report = report,
                                        canResolve = canContribute,
                                        onToggleResolved = { onToggleBugResolved(report) },
                                        onOpenDriveLink = { url ->
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                            runCatching { context.startActivity(intent) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Editable Technical Notes
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Documentation & Notes",
                        style = MaterialTheme.typography.titleSmall
                    )
                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        enabled = canContribute,
                        minLines = 3,
                        maxLines = 6,
                        placeholder = { Text("Add acceptance criteria, repro steps, or PR notes...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canContribute && notesText != task.description) {
                        FilledTonalButton(
                            onClick = { onUpdateDescription(notesText) },
                            modifier = Modifier.testTag("save_task_notes_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = "Save notes",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Notes")
                        }
                    }
                }
            }

            // Google Drive Auto-Folder Card (anchored to shared public Drive folder)
            item {
                val targetFolderUrl = task.driveFolderUrl?.takeIf { it.isNotBlank() }
                    ?: GoogleDriveService.SHARED_ROOT_FOLDER_URL
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (driveConnected || !task.driveFolderId.isNullOrBlank()) {
                            EmeraldSync.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderShared,
                                    contentDescription = "Google Drive Folder",
                                    tint = if (driveConnected) EmeraldSync else ElectricCobalt,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Shared Google Drive Folder",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = when {
                                            !task.driveFolderId.isNullOrBlank() ->
                                                "Task subfolder inside shared Drive (${task.taskCode})"
                                            driveConnected ->
                                                "Linked to shared Drive (${GoogleDriveService.SHARED_ROOT_FOLDER_ID.take(10)}...) — subfolder auto-creates on upload"
                                            else ->
                                                "Uploads & retrieval linked to shared Drive (${GoogleDriveService.SHARED_ROOT_FOLDER_ID.take(10)}...)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!driveConnected) {
                                Button(
                                    onClick = onConnectDrive,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("task_connect_drive_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudUpload,
                                        contentDescription = "Connect Drive",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Connect Drive")
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (driveConnected) onRefreshFromDrive() else onConnectDrive()
                                },
                                enabled = !syncingDriveMedia,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("sync_drive_media_btn")
                            ) {
                                if (syncingDriveMedia) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Sync media from Drive",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (syncingDriveMedia) "Syncing..." else "Sync from Drive")
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(targetFolderUrl)
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("open_drive_folder_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open shared Drive folder",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (!task.driveFolderUrl.isNullOrBlank()) "Open Task Folder" else "Open Shared Drive")
                            }
                        }
                    }
                }
            }

            // Picture & Video Attachments Header + Pickers
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Pictures & Videos (${attachments.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (uploadingMedia) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Uploading to Drive...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricCyan
                                )
                            }
                        }
                    }

                    if (canContribute) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        imagePicker.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    },
                                    enabled = !uploadingMedia,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("attach_photo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddPhotoAlternate,
                                        contentDescription = "Attach Picture",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Photo")
                                }

                                FilledTonalButton(
                                    onClick = {
                                        videoPicker.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.VideoOnly
                                            )
                                        )
                                    },
                                    enabled = !uploadingMedia,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("attach_video_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoLibrary,
                                        contentDescription = "Attach Video",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Video")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    annotateImagePicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                enabled = !uploadingMedia,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("annotate_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Brush,
                                    contentDescription = "Annotate Screenshot",
                                    tint = CoralUrgent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Annotate Screenshot & Upload to Drive")
                            }
                        }
                    }
                }
            }

            // Attachments List
            if (attachments.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.AddPhotoAlternate,
                        title = "No Media Documentation Yet",
                        subtitle = "Attach screenshots or bug-repro videos, or tap Sync from Drive to retrieve files from your shared Google Drive folder."
                    )
                }
            } else {
                items(attachments, key = { it.id }) { att ->
                    AttachmentCard(
                        attachment = att,
                        driveAccessToken = driveAccessToken,
                        onOpen = {
                            if (att.parsedMediaType() == MediaType.IMAGE) {
                                previewAttachment = att
                            } else {
                                val targetUrl = att.driveWebViewLink
                                    .ifBlank { att.localUriString.orEmpty() }
                                    .ifBlank { GoogleDriveService.SHARED_ROOT_FOLDER_URL }
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                runCatching { context.startActivity(intent) }
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    val activePreview = previewAttachment
    if (activePreview != null) {
        AlertDialog(
            onDismissRequest = { previewAttachment = null },
            title = {
                Text(
                    text = activePreview.fileName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val imageRequest = remember(activePreview, driveAccessToken) {
                        buildAttachmentImageRequest(context, activePreview, driveAccessToken)
                    }
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = activePreview.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                    )
                    Text(
                        text = "Uploaded by ${activePreview.uploadedByName} · ${activePreview.parsedSyncStatus().label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                val driveUrl = activePreview.driveWebViewLink
                    .ifBlank { GoogleDriveService.SHARED_ROOT_FOLDER_URL }
                Button(onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(driveUrl))
                    runCatching { context.startActivity(intent) }
                }) {
                    Text("Open in Drive")
                }
            },
            dismissButton = {
                TextButton(onClick = { previewAttachment = null }) { Text("Close") }
            }
        )
    }

    val uriToAnnotate = pendingAnnotateUri
    if (uriToAnnotate != null) {
        ScreenshotAnnotatorDialog(
            sourceUri = uriToAnnotate,
            onDismiss = { pendingAnnotateUri = null },
            onSaved = { annotatedUri ->
                pendingAnnotateUri = null
                onAttachMedia(annotatedUri, MediaType.IMAGE)
            }
        )
    }

    if (showQaBugDialog) {
        QaBugReportDialog(
            task = task,
            currentCategory = currentCategory,
            isAdmin = isAdmin,
            onDismiss = { showQaBugDialog = false },
            onSubmit = { severity, summary, repro, reqChanges, uri, mediaType, sendEmail ->
                showQaBugDialog = false
                onSubmitQaBugReport(severity, summary, repro, reqChanges, uri, mediaType, sendEmail)
            }
        )
    }
}

@Composable
private fun BugSeverityPill(severity: BugSeverity) {
    val tint = when (severity) {
        BugSeverity.CRITICAL -> CoralUrgent
        BugSeverity.HIGH -> AmberWarn
        BugSeverity.MEDIUM -> ElectricCobalt
        BugSeverity.LOW -> EmeraldSync
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.16f)
    ) {
        Text(
            text = severity.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QaBugReportCard(
    report: QaBugReport,
    canResolve: Boolean,
    onToggleResolved: () -> Unit,
    onOpenDriveLink: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qa_bug_card_${report.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (report.resolved) 0.5f else 0.9f),
        border = BorderStroke(
            1.dp,
            if (report.resolved) EmeraldSync.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
        )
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BugSeverityPill(severity = report.parsedSeverity())
                    if (report.requestedChanges) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AmberWarn.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Changes Requested",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (report.resolved) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = EmeraldSync.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Resolved",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSync,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                if (canResolve) {
                    TextButton(
                        onClick = onToggleResolved,
                        modifier = Modifier.testTag("qa_bug_resolve_btn_${report.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = if (report.resolved) "Reopen bug" else "Resolve bug",
                            tint = if (report.resolved) MaterialTheme.colorScheme.onSurfaceVariant else EmeraldSync,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (report.resolved) "Reopen" else "Resolve")
                    }
                }
            }

            Text(
                text = report.summary,
                style = MaterialTheme.typography.titleSmall,
                textDecoration = if (report.resolved) TextDecoration.LineThrough else TextDecoration.None,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (report.reproSteps.isNotBlank()) {
                Text(
                    text = report.reproSteps,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "By ${report.reporterName} (${report.reporterRole})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!report.attachmentDriveLink.isNullOrBlank()) {
                    TextButton(onClick = { onOpenDriveLink(report.attachmentDriveLink) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open Drive evidence",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Evidence", style = MaterialTheme.typography.labelSmall)
                    }
                } else if (!report.attachmentName.isNullOrBlank()) {
                    Text(
                        text = report.attachmentName,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QaBugReportDialog(
    task: SprintTask,
    currentCategory: MemberCategory,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (BugSeverity, String, String, Boolean, Uri?, MediaType, Boolean) -> Unit
) {
    var severity by remember { mutableStateOf(BugSeverity.HIGH) }
    var summary by remember { mutableStateOf("") }
    var reproSteps by remember { mutableStateOf("") }
    val canRequestChangesHere = isAdmin ||
        currentCategory.isExecutiveOrLead() ||
        task.parsedStatus() == TaskStatus.IN_REVIEW
    var requestChanges by remember(canRequestChangesHere) { mutableStateOf(canRequestChangesHere) }
    var sendEmail by remember { mutableStateOf(false) }

    var attachedUri by remember { mutableStateOf<Uri?>(null) }
    var attachedType by remember { mutableStateOf(MediaType.IMAGE) }
    var rawUriToAnnotate by remember { mutableStateOf<Uri?>(null) }

    val qaPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            rawUriToAnnotate = uri
        }
    }

    val qaVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedUri = uri
            attachedType = MediaType.VIDEO
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.BugReport,
                contentDescription = "Log QA bug",
                tint = CoralUrgent
            )
        },
        title = { Text("QA Bug-Repro & Review") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Bug Severity",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BugSeverity.entries.forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(sev.label) },
                            modifier = Modifier.testTag("qa_severity_${sev.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Bug Summary *") },
                    placeholder = { Text("e.g., Crash when rotating shader preview") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_bug_summary_input")
                )

                OutlinedTextField(
                    value = reproSteps,
                    onValueChange = { reproSteps = it },
                    label = { Text("Reproduction Steps") },
                    placeholder = { Text("1. Open level 2\n2. Tap inventory...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qa_bug_repro_input")
                )

                // Annotated Screenshot or Repro Video Attachment
                Text(
                    text = "Repro Evidence (Optional)",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            qaPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qa_dialog_annotate_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = "Annotate screenshot",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Annotate", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            qaVideoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qa_dialog_video_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = "Attach repro video",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Video", maxLines = 1)
                    }
                }

                if (attachedUri != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldSync.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (attachedType == MediaType.VIDEO) "Repro video ready to upload"
                                else "Annotated screenshot ready to upload",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSync,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = { attachedUri = null }) {
                                Text("Remove", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Request Changes Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Request Changes",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (canRequestChangesHere) {
                                "Moves task back to In Progress & notifies ${task.assigneeName ?: "assignee"}"
                            } else {
                                "Move task to In Review first for QA to return it to In Progress"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = requestChanges,
                        onCheckedChange = { requestChanges = it },
                        enabled = canRequestChangesHere,
                        modifier = Modifier.testTag("qa_request_changes_switch")
                    )
                }

                // Email Alert Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Also Compose Email Alert",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Open email with repro steps & Drive link",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = sendEmail,
                        onCheckedChange = { sendEmail = it },
                        modifier = Modifier.testTag("qa_email_alert_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        severity,
                        summary.trim(),
                        reproSteps.trim(),
                        requestChanges,
                        attachedUri,
                        attachedType,
                        sendEmail
                    )
                },
                enabled = summary.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (requestChanges) CoralUrgent else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("qa_submit_bug_btn")
            ) {
                Text(if (requestChanges) "Request Changes" else "Log Bug")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    val pendingRaw = rawUriToAnnotate
    if (pendingRaw != null) {
        ScreenshotAnnotatorDialog(
            sourceUri = pendingRaw,
            onDismiss = { rawUriToAnnotate = null },
            onSaved = { annotated ->
                rawUriToAnnotate = null
                attachedUri = annotated
                attachedType = MediaType.IMAGE
            }
        )
    }
}

private fun buildAttachmentImageRequest(
    context: android.content.Context,
    attachment: TaskAttachment,
    driveAccessToken: String?
): ImageRequest {
    val builder = ImageRequest.Builder(context).crossfade(true)
    return when {
        !driveAccessToken.isNullOrBlank() && attachment.driveFileId.isNotBlank() -> {
            builder
                .data(GoogleDriveService.buildDriveMediaDownloadUrl(attachment.driveFileId))
                .addHeader("Authorization", "Bearer $driveAccessToken")
                .build()
        }
        attachment.driveThumbnailUrl.isNotBlank() -> {
            builder.data(attachment.driveThumbnailUrl).build()
        }
        else -> {
            builder.data(attachment.localUriString.orEmpty()).build()
        }
    }
}

@Composable
private fun AttachmentCard(
    attachment: TaskAttachment,
    driveAccessToken: String?,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    val isVideo = attachment.parsedMediaType() == MediaType.VIDEO
    val syncStatus = attachment.parsedSyncStatus()
    val syncColor = when (syncStatus) {
        AttachmentSyncStatus.SYNCED -> EmeraldSync
        AttachmentSyncStatus.PENDING_UPLOAD -> AmberWarn
        AttachmentSyncStatus.LOCAL_ONLY -> ElectricCyan
    }
    val hasPreview = attachment.driveFileId.isNotBlank() ||
        attachment.driveThumbnailUrl.isNotBlank() ||
        !attachment.localUriString.isNullOrBlank()
    val imageRequest = remember(attachment, driveAccessToken) {
        buildAttachmentImageRequest(context, attachment, driveAccessToken)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (hasPreview && !isVideo) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = attachment.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ElectricCobalt.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isVideo) Icons.Rounded.PlayCircle else Icons.Rounded.AddPhotoAlternate,
                            contentDescription = attachment.mediaType,
                            tint = ElectricCyan,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${attachment.parsedMediaType().label} · by ${attachment.uploadedByName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = syncStatus.label,
                        tint = syncColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = syncStatus.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = syncColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "View attachment",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
