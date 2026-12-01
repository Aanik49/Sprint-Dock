package com.example.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.CalendarEvent
import com.example.data.model.CalendarEventType
import com.example.data.model.SprintTask
import com.example.data.model.TaskList
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.TaskCodeBadge
import com.example.ui.components.TaskStatusChip
import com.example.ui.components.formatFullDateTime
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralUrgent
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.VioletReview
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun CalendarScreen(
    currentUserId: String,
    events: List<CalendarEvent>,
    tasks: List<SprintTask>,
    taskLists: List<TaskList>,
    onCreateEvent: (String, String, String, CalendarEventType, Long, Long, String?) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onOpenTaskDetail: (SprintTask) -> Unit
) {
    val todayCal = remember { Calendar.getInstance() }
    var displayedYear by remember { mutableIntStateOf(todayCal.get(Calendar.YEAR)) }
    var displayedMonth by remember { mutableIntStateOf(todayCal.get(Calendar.MONTH)) }
    var selectedDayOfMonth by remember { mutableIntStateOf(todayCal.get(Calendar.DAY_OF_MONTH)) }
    var showCreateEventDialog by remember { mutableStateOf(false) }

    val monthCal = remember(displayedYear, displayedMonth) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, displayedYear)
            set(Calendar.MONTH, displayedMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }
    val monthTitle = remember(displayedYear, displayedMonth) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(monthCal.time)
    }
    val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOffset = (monthCal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceAtLeast(0)

    val dayEventMap = remember(events, tasks, displayedYear, displayedMonth) {
        val map = mutableMapOf<Int, MutableList<Color>>()
        val cal = Calendar.getInstance()
        events.forEach { evt ->
            cal.timeInMillis = evt.startTimeMillis
            if (cal.get(Calendar.YEAR) == displayedYear && cal.get(Calendar.MONTH) == displayedMonth) {
                val d = cal.get(Calendar.DAY_OF_MONTH)
                map.getOrPut(d) { mutableListOf() }.add(eventTypeColor(evt.parsedEventType()))
            }
        }
        tasks.filter { it.dueDateMillis > 0L }.forEach { task ->
            cal.timeInMillis = task.dueDateMillis
            if (cal.get(Calendar.YEAR) == displayedYear && cal.get(Calendar.MONTH) == displayedMonth) {
                val d = cal.get(Calendar.DAY_OF_MONTH)
                map.getOrPut(d) { mutableListOf() }.add(AmberWarn)
            }
        }
        map
    }

    val selectedDayStart = remember(displayedYear, displayedMonth, selectedDayOfMonth) {
        Calendar.getInstance().apply {
            set(displayedYear, displayedMonth, selectedDayOfMonth, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val selectedDayEnd = selectedDayStart + 86_400_000L

    val selectedEvents = remember(events, selectedDayStart) {
        events.filter { it.startTimeMillis in selectedDayStart until selectedDayEnd }
    }
    val selectedDayTasks = remember(tasks, selectedDayStart) {
        tasks.filter { it.dueDateMillis in selectedDayStart until selectedDayEnd }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateEventDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_calendar_event_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add shared project calendar event"
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .testTag("calendar_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Shared Project Calendar",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Sprint deadlines, releases, standups & task due dates",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Monthly Grid Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (displayedMonth == 0) {
                                    displayedMonth = 11
                                    displayedYear--
                                } else {
                                    displayedMonth--
                                }
                                selectedDayOfMonth = 1
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Previous month"
                                )
                            }
                            Text(
                                text = monthTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = {
                                if (displayedMonth == 11) {
                                    displayedMonth = 0
                                    displayedYear++
                                } else {
                                    displayedMonth++
                                }
                                selectedDayOfMonth = 1
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Next month"
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
                                Text(
                                    text = d,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        val totalCells = firstDayOffset + daysInMonth
                        val rows = (totalCells + 6) / 7
                        for (row in 0 until rows) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (col in 0 until 7) {
                                    val cellIdx = row * 7 + col
                                    val dayNum = cellIdx - firstDayOffset + 1
                                    if (dayNum in 1..daysInMonth) {
                                        val isSelected = dayNum == selectedDayOfMonth
                                        val dots = dayEventMap[dayNum].orEmpty().take(3)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .padding(2.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isSelected) MaterialTheme.colorScheme.primary
                                                    else Color.Transparent
                                                )
                                                .clickable { selectedDayOfMonth = dayNum },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(
                                                    text = dayNum.toString(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                    else MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                                if (dots.isNotEmpty()) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        dots.forEach { dotColor ->
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(5.dp)
                                                                    .clip(CircleShape)
                                                                    .background(
                                                                        if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                                        else dotColor
                                                                    )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                val formattedSelected = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
                    .format(
                        Calendar.getInstance().apply {
                            set(displayedYear, displayedMonth, selectedDayOfMonth)
                        }.time
                    )
                Text(
                    text = "Schedule · $formattedSelected",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (selectedEvents.isEmpty() && selectedDayTasks.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.CalendarMonth,
                        title = "Open Schedule",
                        subtitle = "No sprint milestones or task deadlines on this date. Tap + to schedule a standup, demo, or release."
                    )
                }
            } else {
                items(selectedEvents, key = { it.id }) { evt ->
                    val tint = eventTypeColor(evt.parsedEventType())
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(tint)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = evt.parsedEventType().label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (!evt.relatedListCode.isNullOrBlank()) {
                                        TaskCodeBadge(code = evt.relatedListCode)
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = evt.title,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${evt.projectName} · ${formatFullDateTime(evt.startTimeMillis)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (evt.description.isNotBlank()) {
                                    Text(
                                        text = evt.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (evt.creatorId == currentUserId) {
                                IconButton(onClick = { onDeleteEvent(evt.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete event",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                items(selectedDayTasks, key = { "due_${it.id}" }) { task ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenTaskDetail(task) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Event,
                                    contentDescription = "Task deadline",
                                    tint = AmberWarn,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Task Due · ${task.taskCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarn
                                    )
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${task.projectName} · ${task.assigneeName ?: "Unassigned"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TaskStatusChip(status = task.parsedStatus())
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showCreateEventDialog) {
        CreateCalendarEventDialog(
            selectedDayStartMillis = selectedDayStart,
            taskLists = taskLists,
            onDismiss = { showCreateEventDialog = false },
            onConfirm = { title, desc, project, type, startMillis, endMillis, listCode ->
                onCreateEvent(title, desc, project, type, startMillis, endMillis, listCode)
                showCreateEventDialog = false
            }
        )
    }
}

private fun eventTypeColor(type: CalendarEventType): Color = when (type) {
    CalendarEventType.SPRINT_DEADLINE -> CoralUrgent
    CalendarEventType.STANDUP -> ElectricCyan
    CalendarEventType.RELEASE -> EmeraldSync
    CalendarEventType.REVIEW -> VioletReview
    CalendarEventType.MILESTONE -> ElectricCobalt
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateCalendarEventDialog(
    selectedDayStartMillis: Long,
    taskLists: List<TaskList>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, CalendarEventType, Long, Long, String?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf(taskLists.firstOrNull()?.projectName ?: "Core Sprint") }
    var description by remember { mutableStateOf("") }
    var eventType by remember { mutableStateOf(CalendarEventType.SPRINT_DEADLINE) }
    var selectedListCode by remember { mutableStateOf(taskLists.firstOrNull()?.codeNumber) }
    var hourOfDay by remember { mutableIntStateOf(10) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule Shared Event") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Event Title *") },
                    placeholder = { Text("e.g. Sprint 14 Release Demo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Event Category", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CalendarEventType.entries.forEach { t ->
                        FilterChip(
                            selected = eventType == t,
                            onClick = { eventType = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                Text("Start Time", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(9 to "9:00 AM", 10 to "10:00 AM", 14 to "2:00 PM", 16 to "4:00 PM").forEach { (h, label) ->
                        FilterChip(
                            selected = hourOfDay == h,
                            onClick = { hourOfDay = h },
                            label = { Text(label) }
                        )
                    }
                }
                if (taskLists.isNotEmpty()) {
                    Text("Link Sprint List (optional)", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        taskLists.take(5).forEach { list ->
                            FilterChip(
                                selected = selectedListCode == list.codeNumber,
                                onClick = {
                                    selectedListCode = if (selectedListCode == list.codeNumber) null else list.codeNumber
                                },
                                label = { Text(list.codeNumber) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Agenda / Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val startMillis = selectedDayStartMillis + hourOfDay * 3_600_000L
                    val endMillis = startMillis + 3_600_000L
                    onConfirm(title, description, projectName, eventType, startMillis, endMillis, selectedListCode)
                },
                enabled = title.isNotBlank() && projectName.isNotBlank()
            ) {
                Text("Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
