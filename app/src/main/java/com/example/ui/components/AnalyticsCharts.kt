package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MemberCategory
import com.example.data.model.SprintTask
import com.example.data.model.TaskList
import com.example.data.model.TaskStatus
import com.example.data.model.TeamMember
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralUrgent
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.VioletReview
import kotlin.math.max
import kotlin.math.roundToInt

private enum class DisciplineFilter(val label: String) {
    ALL("All Roles"),
    ANDROID_DEV("Android Dev"),
    GAME_DEV("Game Dev"),
    ARTIST("Artist"),
    QA("QA"),
    LEADERSHIP("Lead / Exec")
}

private data class MemberWorkloadRow(
    val member: TeamMember,
    val todoPoints: Int,
    val inProgressPoints: Int,
    val inReviewPoints: Int,
    val donePoints: Int,
    val openBugs: Int
) {
    val openPoints: Int get() = todoPoints + inProgressPoints + inReviewPoints
    val isBottleneck: Boolean get() = openPoints >= BOTTLENECK_THRESHOLD_PTS
}

private const val BOTTLENECK_THRESHOLD_PTS = 13

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAnalyticsSection(
    teamMembers: List<TeamMember>,
    tasks: List<SprintTask>,
    taskLists: List<TaskList>,
    onSelectMember: (TeamMember) -> Unit
) {
    var disciplineFilter by remember { mutableStateOf(DisciplineFilter.ALL) }

    val now = remember { System.currentTimeMillis() }
    val totalPoints = remember(tasks) { tasks.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() } }
    val donePoints = remember(tasks) {
        tasks.filter { it.parsedStatus() == TaskStatus.DONE }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() }
    }
    val openPoints = (totalPoints - donePoints).coerceAtLeast(0)
    val openQaBugs = remember(tasks) { tasks.sumOf { it.openBugsCount.toInt() } }
    val overdueCount = remember(tasks, now) {
        tasks.count { it.parsedStatus() != TaskStatus.DONE && it.dueDateMillis in 1L until now }
    }

    val allWorkloadRows = remember(teamMembers, tasks) {
        teamMembers.map { member ->
            val assigned = tasks.filter { it.assigneeId == member.userId }
            MemberWorkloadRow(
                member = member,
                todoPoints = assigned.filter { it.parsedStatus() == TaskStatus.TODO }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() },
                inProgressPoints = assigned.filter { it.parsedStatus() == TaskStatus.IN_PROGRESS }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() },
                inReviewPoints = assigned.filter { it.parsedStatus() == TaskStatus.IN_REVIEW }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() },
                donePoints = assigned.filter { it.parsedStatus() == TaskStatus.DONE }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() },
                openBugs = assigned.sumOf { it.openBugsCount.toInt() }
            )
        }.sortedByDescending { it.openPoints }
    }

    val filteredRows = remember(allWorkloadRows, disciplineFilter) {
        allWorkloadRows.filter { row ->
            val cat = row.member.parsedCategory()
            when (disciplineFilter) {
                DisciplineFilter.ALL -> true
                DisciplineFilter.ANDROID_DEV -> cat == MemberCategory.ANDROID_DEV
                DisciplineFilter.GAME_DEV -> cat == MemberCategory.GAME_DEV
                DisciplineFilter.ARTIST -> cat == MemberCategory.ARTIST
                DisciplineFilter.QA -> cat == MemberCategory.QA
                DisciplineFilter.LEADERSHIP -> cat.isExecutiveOrLead()
            }
        }
    }

    val unassignedOpenPts = remember(tasks) {
        tasks.filter { it.assigneeId.isNullOrBlank() && it.parsedStatus() != TaskStatus.DONE }
            .sumOf { it.storyPoints.coerceAtLeast(1L).toInt() }
    }

    val disciplineRollup = remember(allWorkloadRows) {
        listOf(
            "Android Dev" to allWorkloadRows.filter { it.member.parsedCategory() == MemberCategory.ANDROID_DEV }.sumOf { it.openPoints },
            "Game Dev" to allWorkloadRows.filter { it.member.parsedCategory() == MemberCategory.GAME_DEV }.sumOf { it.openPoints },
            "Artist" to allWorkloadRows.filter { it.member.parsedCategory() == MemberCategory.ARTIST }.sumOf { it.openPoints },
            "QA" to allWorkloadRows.filter { it.member.parsedCategory() == MemberCategory.QA }.sumOf { it.openPoints }
        )
    }

    val bottleneckCount = remember(allWorkloadRows) { allWorkloadRows.count { it.isBottleneck } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_analytics_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // KPI Summary Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnalyticsKpiCard(
                label = "Open Pts",
                value = openPoints.toString(),
                icon = Icons.Rounded.Speed,
                tint = ElectricCyan,
                modifier = Modifier.weight(1f)
            )
            AnalyticsKpiCard(
                label = "Delivered",
                value = donePoints.toString(),
                icon = Icons.Rounded.CheckCircle,
                tint = EmeraldSync,
                modifier = Modifier.weight(1f)
            )
            AnalyticsKpiCard(
                label = "Open Bugs",
                value = openQaBugs.toString(),
                icon = Icons.Rounded.BugReport,
                tint = if (openQaBugs > 0) CoralUrgent else EmeraldSync,
                modifier = Modifier.weight(1f)
            )
            AnalyticsKpiCard(
                label = "Overdue",
                value = overdueCount.toString(),
                icon = Icons.Rounded.Schedule,
                tint = if (overdueCount > 0) AmberWarn else ElectricCobalt,
                modifier = Modifier.weight(1f)
            )
        }

        // Card 1: Member Workload Stacked Bar Chart
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("workload_chart_card"),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Analytics,
                                contentDescription = "Team workload analytics",
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Open Story Points by Member",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Tap any member to inspect or rebalance assignments",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (bottleneckCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CoralUrgent.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = "Bottleneck alert",
                                    tint = CoralUrgent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "$bottleneckCount Bottleneck",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralUrgent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Discipline Rollup Strip (Android Dev, Game Dev, Artist, QA)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    disciplineRollup.forEachIndexed { idx, (roleLabel, pts) ->
                        val tint = when (idx) {
                            0 -> ElectricCobalt
                            1 -> ElectricCyan
                            2 -> VioletReview
                            else -> AmberWarn
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = tint.copy(alpha = 0.11f),
                            border = BorderStroke(1.dp, tint.copy(alpha = 0.28f))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "${pts}p",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tint,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = roleLabel.replace(" Dev", ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Filter Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(DisciplineFilter.entries) { filter ->
                        FilterChip(
                            selected = disciplineFilter == filter,
                            onClick = { disciplineFilter = filter },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("workload_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                // Stacked Horizontal Bars
                val maxScalePts = remember(filteredRows) {
                    max(
                        BOTTLENECK_THRESHOLD_PTS + 4,
                        filteredRows.maxOfOrNull { it.openPoints + 2 } ?: 16
                    )
                }

                if (filteredRows.isEmpty()) {
                    Text(
                        text = "No team members in this category yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        filteredRows.forEach { row ->
                            MemberWorkloadBarItem(
                                row = row,
                                maxScalePts = maxScalePts,
                                onClick = { onSelectMember(row.member) }
                            )
                        }
                    }
                }

                if (unassignedOpenPts > 0) {
                    Text(
                        text = "+ $unassignedOpenPts open story pts currently unassigned across ${taskLists.size} sprint list(s).",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Legend
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChartLegendDot(label = "To Do", color = ElectricCobalt)
                    ChartLegendDot(label = "In Progress", color = ElectricCyan)
                    ChartLegendDot(label = "In Review", color = VioletReview)
                    ChartLegendDot(label = "Bottleneck ≥${BOTTLENECK_THRESHOLD_PTS}p", color = CoralUrgent)
                }
            }
        }

        // Card 2: Sprint Burndown Dual-Line Chart
        SprintBurndownCard(
            tasks = tasks,
            totalPoints = totalPoints,
            remainingPoints = openPoints
        )
    }
}

@Composable
private fun AnalyticsKpiCard(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MemberWorkloadBarItem(
    row: MemberWorkloadRow,
    maxScalePts: Int,
    onClick: () -> Unit
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val thresholdFraction = (BOTTLENECK_THRESHOLD_PTS.toFloat() / maxScalePts.toFloat()).coerceIn(0.2f, 0.95f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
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
                MemberAvatar(
                    name = row.member.displayName,
                    photoUrl = row.member.photoUrl,
                    size = 26.dp
                )
                Text(
                    text = row.member.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = row.member.parsedCategory().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (row.openBugs > 0) {
                    Text(
                        text = "${row.openBugs} bug${if (row.openBugs == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralUrgent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "${row.openPoints} open · ${row.donePoints} done",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.isBottleneck) CoralUrgent else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (row.isBottleneck) FontWeight.Bold else FontWeight.Medium
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val h = size.height
            val w = size.width
            val corner = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = corner
            )

            var cursorX = 0f
            val segments = listOf(
                row.todoPoints to ElectricCobalt,
                row.inProgressPoints to ElectricCyan,
                row.inReviewPoints to VioletReview
            )
            segments.forEach { (pts, segColor) ->
                if (pts > 0) {
                    val segWidth = (pts.toFloat() / maxScalePts.toFloat()) * w
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(cursorX, 0f),
                        size = Size(segWidth.coerceAtMost(w - cursorX), h),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    cursorX += segWidth
                }
            }

            // Bottleneck dashed threshold guide line
            val limitX = w * thresholdFraction
            drawLine(
                color = CoralUrgent.copy(alpha = 0.75f),
                start = Offset(limitX, 0f),
                end = Offset(limitX, h),
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))
            )
        }
    }
}

@Composable
private fun SprintBurndownCard(
    tasks: List<SprintTask>,
    totalPoints: Int,
    remainingPoints: Int
) {
    val sprintDays = 14
    val dayMs = 86_400_000L
    val now = remember { System.currentTimeMillis() }

    val burndownSeries = remember(tasks, totalPoints, remainingPoints, now) {
        val safeTotal = max(totalPoints, 1)
        val earliestCreated = tasks.mapNotNull { it.createdAt?.toDate()?.time }
            .minOrNull()
            ?: (now - 6L * dayMs)
        val startMs = minOf(earliestCreated, now - 4L * dayMs)
        val elapsedDays = (((now - startMs) / dayMs).toInt() + 1).coerceIn(1, sprintDays)

        val actualPoints = (0 until elapsedDays).map { dayIdx ->
            val dayEndMs = startMs + (dayIdx + 1) * dayMs
            val completedByDay = tasks.filter { task ->
                if (task.parsedStatus() != TaskStatus.DONE) return@filter false
                val doneAt = task.updatedAt?.toDate()?.time
                    ?: task.createdAt?.toDate()?.time
                    ?: now
                doneAt <= dayEndMs
            }.sumOf { it.storyPoints.coerceAtLeast(1L).toInt() }

            if (dayIdx == elapsedDays - 1) {
                remainingPoints.toFloat()
            } else {
                (safeTotal - completedByDay).coerceIn(remainingPoints, safeTotal).toFloat()
            }
        }

        val idealToday = safeTotal * (1f - (elapsedDays - 1).toFloat() / (sprintDays - 1).toFloat())
        val paceLabel = when {
            totalPoints == 0 -> "Awaiting Tasks"
            remainingPoints <= idealToday - 2f -> "Ahead of Pace"
            remainingPoints >= idealToday + 3f -> "Behind Pace"
            else -> "On Track"
        }
        val paceColor = when (paceLabel) {
            "Ahead of Pace" -> EmeraldSync
            "Behind Pace" -> CoralUrgent
            "On Track" -> ElectricCyan
            else -> AmberWarn
        }
        Triple(actualPoints, paceLabel to paceColor, safeTotal)
    }

    val actualSeries = burndownSeries.first
    val (paceLabel, paceColor) = burndownSeries.second
    val chartMaxY = burndownSeries.third.toFloat()

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val idealColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sprint_burndown_card"),
        shape = RoundedCornerShape(20.dp),
        color = surfaceColor,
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
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrendingDown,
                            contentDescription = "Sprint burndown chart",
                            tint = ElectricCobalt,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Sprint Burndown (14-Day)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "$remainingPoints of $totalPoints story points remaining",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = paceColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = paceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = paceColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Canvas Plot + Y-axis labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .width(30.dp)
                        .height(150.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "${chartMaxY.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(chartMaxY / 2f).roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(150.dp)
                        .testTag("sprint_burndown_canvas")
                ) {
                    val padTop = 10f
                    val padBottom = 10f
                    val padRight = 8f
                    val plotW = (size.width - padRight).coerceAtLeast(1f)
                    val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                    // Horizontal Gridlines
                    for (step in 0..2) {
                        val y = padTop + plotH * (step / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(plotW, y),
                            strokeWidth = 1.5f
                        )
                    }

                    // Ideal Burndown Dashed Diagonal
                    drawLine(
                        color = idealColor,
                        start = Offset(0f, padTop),
                        end = Offset(plotW, padTop + plotH),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )

                    // Actual Remaining Curve + Gradient Area Fill
                    if (actualSeries.isNotEmpty()) {
                        val points = actualSeries.mapIndexed { idx, value ->
                            val x = (idx.toFloat() / (sprintDays - 1).toFloat()) * plotW
                            val ratio = (value / chartMaxY).coerceIn(0f, 1f)
                            val y = padTop + plotH * (1f - ratio)
                            Offset(x, y)
                        }

                        if (points.size > 1) {
                            val linePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    lineTo(points[i].x, points[i].y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(linePath)
                                lineTo(points.last().x, padTop + plotH)
                                lineTo(points.first().x, padTop + plotH)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        ElectricCyan.copy(alpha = 0.28f),
                                        Color.Transparent
                                    ),
                                    startY = padTop,
                                    endY = padTop + plotH
                                )
                            )
                            drawPath(
                                path = linePath,
                                color = ElectricCyan,
                                style = Stroke(
                                    width = 4.5f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // Highlight latest actual point
                        val latest = points.last()
                        drawCircle(
                            color = ElectricCyan.copy(alpha = 0.25f),
                            radius = 11f,
                            center = latest
                        )
                        drawCircle(
                            color = ElectricCyan,
                            radius = 5.5f,
                            center = latest
                        )
                    }
                }
            }

            // X-axis Day Markers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 38.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("Day 1", "Day 5", "Day 10", "Day 14").forEach { dayLabel ->
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendDot(label = "Actual Remaining", color = ElectricCyan)
                ChartLegendDot(label = "Ideal Burndown", color = idealColor)
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
