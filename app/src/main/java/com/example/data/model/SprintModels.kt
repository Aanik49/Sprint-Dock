package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.random.Random

const val DEFAULT_ADMIN_EMAIL = "anik.nwu@gmail.com"

fun isDefaultAdminEmail(email: String?): Boolean =
    email?.trim()?.equals(DEFAULT_ADMIN_EMAIL, ignoreCase = true) == true

enum class MemberCategory(val label: String) {
    GAME_DEV("Game Dev"),
    ANDROID_DEV("Android Dev"),
    ARTIST("Artist"),
    QA("QA"),
    TEAM_LEAD("Team Lead"),
    CEO("CEO"),
    CTO("CTO");

    fun isExecutiveOrLead(): Boolean =
        this == TEAM_LEAD || this == CEO || this == CTO

    fun allowedStatuses(): List<TaskStatus> = when (this) {
        TEAM_LEAD, CEO, CTO -> listOf(
            TaskStatus.TODO,
            TaskStatus.IN_PROGRESS,
            TaskStatus.IN_REVIEW,
            TaskStatus.DONE
        )
        ANDROID_DEV, GAME_DEV, ARTIST -> listOf(
            TaskStatus.TODO,
            TaskStatus.IN_PROGRESS,
            TaskStatus.DONE
        )
        QA -> listOf(
            TaskStatus.IN_REVIEW,
            TaskStatus.DONE
        )
    }

    fun canSelectStatus(status: TaskStatus): Boolean = status in allowedStatuses()

    fun nextAllowedStatus(current: TaskStatus): TaskStatus {
        val allowed = allowedStatuses()
        val idx = allowed.indexOf(current)
        return if (idx == -1) allowed.first() else allowed[(idx + 1) % allowed.size]
    }

    fun statusPermissionSummary(): String = when (this) {
        TEAM_LEAD, CEO, CTO -> "Can select: To Do, In Progress, In Review, Done (Full Role Authority)"
        ANDROID_DEV, GAME_DEV, ARTIST -> "Can select: To Do, In Progress, Done"
        QA -> "Can select: In Review, Done"
    }

    companion object {
        fun fromRaw(raw: String?): MemberCategory {
            val cleaned = raw?.trim().orEmpty()
            entries.firstOrNull {
                it.label.equals(cleaned, ignoreCase = true) ||
                    it.name.equals(cleaned, ignoreCase = true)
            }?.let { return it }
            return when {
                cleaned.contains("qa", ignoreCase = true) -> QA
                cleaned.contains("artist", ignoreCase = true) ||
                    cleaned.contains("design", ignoreCase = true) -> ARTIST
                cleaned.contains("game", ignoreCase = true) -> GAME_DEV
                cleaned.contains("ceo", ignoreCase = true) -> CEO
                cleaned.contains("cto", ignoreCase = true) -> CTO
                cleaned.contains("lead", ignoreCase = true) -> TEAM_LEAD
                else -> ANDROID_DEV
            }
        }
    }
}

enum class AuthorityType(val label: String, val summary: String) {
    ADMIN("Admin", "Full control over list, sharing, tasks & deletions"),
    EDITOR("Editor", "Create, edit & assign tasks and update sprint details"),
    CONTRIBUTOR("Contributor", "Update task status, notes & upload Drive media"),
    VIEWER("Viewer", "Read-only access to tasks, calendar & Drive media");

    companion object {
        fun fromRaw(raw: String?): AuthorityType =
            entries.firstOrNull { it.name == raw } ?: VIEWER
    }
}

enum class TaskStatus(val label: String) {
    TODO("To Do"),
    IN_PROGRESS("In Progress"),
    IN_REVIEW("In Review"),
    DONE("Done");

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.name == raw } ?: TODO
    }
}

enum class TaskPriority(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    URGENT("Urgent");

    companion object {
        fun fromRaw(raw: String?): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class BugSeverity(val label: String) {
    CRITICAL("Critical"),
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low");

    companion object {
        fun fromRaw(raw: String?): BugSeverity =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class MediaType(val label: String) {
    IMAGE("Image"),
    VIDEO("Video");

    companion object {
        fun fromRaw(raw: String?): MediaType =
            entries.firstOrNull { it.name == raw } ?: IMAGE
    }
}

enum class AttachmentSyncStatus(val label: String) {
    SYNCED("Synced to Drive"),
    PENDING_UPLOAD("Queued Offline"),
    LOCAL_ONLY("Local Preview");

    companion object {
        fun fromRaw(raw: String?): AttachmentSyncStatus =
            entries.firstOrNull { it.name == raw } ?: LOCAL_ONLY
    }
}

enum class ThreadType(val label: String) {
    DIRECT("Direct Message"),
    GROUP("Team Channel");

    companion object {
        fun fromRaw(raw: String?): ThreadType =
            entries.firstOrNull { it.name == raw } ?: GROUP
    }
}

enum class CalendarEventType(val label: String) {
    SPRINT_DEADLINE("Sprint Deadline"),
    STANDUP("Standup"),
    RELEASE("Release"),
    REVIEW("Sprint Review"),
    MILESTONE("Milestone");

    companion object {
        fun fromRaw(raw: String?): CalendarEventType =
            entries.firstOrNull { it.name == raw } ?: MILESTONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = MemberCategory.ANDROID_DEV.label,
    val workspaceAdmin: Boolean = false,
    val activeTeamId: String = "",
    val emailNotificationsEnabled: Boolean = true,
    val deviceNotificationsEnabled: Boolean = true,
    val deadlineReminderHours: Long = 24L,
    val notifyOnTaskUpdates: Boolean = true,
    val notifyOnDirectMessages: Boolean = true,
    val offlineModePreferred: Boolean = false,
    val driveRootFolderId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCategory(): MemberCategory = MemberCategory.fromRaw(role)
    fun hasAdminAuthority(): Boolean = workspaceAdmin || isDefaultAdminEmail(email)
}

@Keep
@IgnoreExtraProperties
data class Team(
    @DocumentId val id: String = "",
    val name: String = "",
    val joinCode: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TeamInvite(
    @DocumentId val id: String = "",
    val teamId: String = "",
    val teamName: String = "",
    val ownerId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TeamMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val teamId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val role: String = MemberCategory.ANDROID_DEV.label,
    val authorityLabel: String = "Member",
    val workspaceAdmin: Boolean = false,
    val defaultAdmin: Boolean = false,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCategory(): MemberCategory = MemberCategory.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class TaskList(
    @DocumentId val id: String = "",
    val teamId: String = "",
    val codeNumber: String = "",
    val title: String = "",
    val projectName: String = "",
    val sprintName: String = "",
    val sprintGoal: String? = null,
    val ownerId: String = "",
    val ownerName: String = "",
    val authorityType: String = AuthorityType.CONTRIBUTOR.name,
    val memberUids: List<String> = emptyList(),
    val sharedMemberNames: List<String> = emptyList(),
    val driveFolderId: String? = null,
    val driveFolderUrl: String? = null,
    val archived: Boolean = false,
    val dueDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedAuthority(): AuthorityType = AuthorityType.fromRaw(authorityType)

    fun effectiveAuthorityFor(uid: String): String =
        if (ownerId == uid) "OWNER" else parsedAuthority().name
}

@Keep
@IgnoreExtraProperties
data class SprintTask(
    @DocumentId val id: String = "",
    val listId: String = "",
    val listCode: String = "",
    val projectName: String = "",
    val taskCode: String = "",
    val title: String = "",
    val description: String = "",
    val status: String = TaskStatus.TODO.name,
    val priority: String = TaskPriority.MEDIUM.name,
    val storyPoints: Long = 3L,
    val creatorId: String = "",
    val assigneeId: String? = null,
    val assigneeName: String? = null,
    val dueDateMillis: Long = 0L,
    val memberUids: List<String> = emptyList(),
    val listAuthorityType: String = AuthorityType.CONTRIBUTOR.name,
    val listOwnerId: String = "",
    val driveFolderId: String? = null,
    val driveFolderUrl: String? = null,
    val attachmentsCount: Long = 0L,
    val lastBugSeverity: String? = null,
    val lastQaNote: String? = null,
    val openBugsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedStatus(): TaskStatus = TaskStatus.fromRaw(status)
    fun parsedPriority(): TaskPriority = TaskPriority.fromRaw(priority)
    fun parsedListAuthority(): AuthorityType = AuthorityType.fromRaw(listAuthorityType)
    fun parsedLastBugSeverity(): BugSeverity? = lastBugSeverity?.let { BugSeverity.fromRaw(it) }

    fun canFullEdit(uid: String, isAdmin: Boolean, category: MemberCategory): Boolean =
        isAdmin || (assigneeId == uid && category.isExecutiveOrLead())

    fun canContribute(uid: String, isAdmin: Boolean): Boolean =
        isAdmin || assigneeId == uid

    fun canDelete(uid: String, isAdmin: Boolean, category: MemberCategory): Boolean =
        isAdmin || (assigneeId == uid && category.isExecutiveOrLead())

    fun canRunQaReview(uid: String, isAdmin: Boolean, category: MemberCategory): Boolean =
        canContribute(uid, isAdmin) && (isAdmin || category == MemberCategory.QA || category.isExecutiveOrLead())
}

@Keep
@IgnoreExtraProperties
data class QaBugReport(
    @DocumentId val id: String = "",
    val taskId: String = "",
    val taskCode: String = "",
    val reporterUid: String = "",
    val reporterName: String = "",
    val reporterRole: String = "",
    val severity: String = BugSeverity.MEDIUM.name,
    val summary: String = "",
    val reproSteps: String = "",
    val requestedChanges: Boolean = true,
    val resolved: Boolean = false,
    val attachmentName: String? = null,
    val attachmentDriveLink: String? = null,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedSeverity(): BugSeverity = BugSeverity.fromRaw(severity)
}

@Keep
@IgnoreExtraProperties
data class TaskAttachment(
    @DocumentId val id: String = "",
    val taskId: String = "",
    val uploadedByUid: String = "",
    val uploadedByName: String = "",
    val fileName: String = "",
    val mediaType: String = MediaType.IMAGE.name,
    val mimeType: String = "image/jpeg",
    val driveFileId: String = "",
    val driveFolderId: String = "",
    val driveWebViewLink: String = "",
    val driveThumbnailUrl: String = "",
    val localUriString: String? = null,
    val syncStatus: String = AttachmentSyncStatus.SYNCED.name,
    val fileSizeBytes: Long = 0L,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedMediaType(): MediaType = MediaType.fromRaw(mediaType)
    fun parsedSyncStatus(): AttachmentSyncStatus = AttachmentSyncStatus.fromRaw(syncStatus)
}

@Keep
@IgnoreExtraProperties
data class DirectThread(
    @DocumentId val id: String = "",
    val teamId: String = "",
    val title: String = "",
    val threadType: String = ThreadType.GROUP.name,
    val creatorId: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastMessageSenderName: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedThreadType(): ThreadType = ThreadType.fromRaw(threadType)
}

@Keep
@IgnoreExtraProperties
data class DirectMessage(
    @DocumentId val id: String = "",
    val threadId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: String = "",
    val text: String = "",
    val relatedTaskCode: String? = null,
    val mentionedUids: List<String> = emptyList(),
    val linkedTaskCodes: List<String> = emptyList(),
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun allLinkedTaskCodes(): List<String> =
        (listOfNotNull(relatedTaskCode?.takeIf { it.isNotBlank() }) + linkedTaskCodes)
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .distinct()
}

data class ParsedChatReferences(
    val mentionedMembers: List<TeamMember>,
    val linkedTaskCodes: List<String>
)

object SmartMentionParser {
    private val TASK_CODE_REGEX = Regex("#([A-Za-z]{2,4}-[0-9A-Za-z]{3,6}(?:-[0-9]{1,3})?)")
    private val MENTION_REGEX = Regex("@([A-Za-z0-9_.-]+(?:\\s+[A-Za-z0-9_.-]+)?)")

    fun parse(
        text: String,
        explicitTaskCode: String?,
        teamMembers: List<TeamMember>,
        tasks: List<SprintTask>
    ): ParsedChatReferences {
        val knownTaskCodes = tasks.map { it.taskCode.uppercase() }.toSet()
        val extractedCodes = TASK_CODE_REGEX.findAll(text)
            .map { it.groupValues[1].uppercase() }
            .filter { code -> knownTaskCodes.isEmpty() || code in knownTaskCodes || code.contains("-") }
            .toMutableList()
        if (!explicitTaskCode.isNullOrBlank()) {
            extractedCodes.add(0, explicitTaskCode.trim().uppercase())
        }
        val uniqueCodes = extractedCodes.distinct().take(10)

        val lowerText = text.lowercase()
        val matchedMembers = teamMembers.filter { member ->
            val fullName = member.displayName.trim()
            val firstName = fullName.substringBefore(" ").trim()
            val handle = fullName.replace(" ", "").lowercase()
            (fullName.isNotBlank() && lowerText.contains("@${fullName.lowercase()}")) ||
                (firstName.length >= 2 && Regex("@${Regex.escape(firstName.lowercase())}\\b").containsMatchIn(lowerText)) ||
                (handle.length >= 2 && lowerText.contains("@$handle"))
        }.distinctBy { it.userId }.take(15)

        return ParsedChatReferences(
            mentionedMembers = matchedMembers,
            linkedTaskCodes = uniqueCodes
        )
    }

    fun activeTriggerToken(draft: String): Pair<Char, String>? {
        if (draft.isEmpty()) return null
        val lastToken = draft.substringAfterLast(' ', draft).substringAfterLast('\n')
        return when {
            lastToken.startsWith("@") -> '@' to lastToken.drop(1)
            lastToken.startsWith("#") -> '#' to lastToken.drop(1)
            else -> null
        }
    }

    fun replaceActiveTriggerToken(draft: String, replacement: String): String {
        val lastSep = maxOf(draft.lastIndexOf(' '), draft.lastIndexOf('\n'))
        val prefix = if (lastSep >= 0) draft.substring(0, lastSep + 1) else ""
        return "$prefix$replacement "
    }
}

@Keep
@IgnoreExtraProperties
data class CalendarEvent(
    @DocumentId val id: String = "",
    val teamId: String = "",
    val title: String = "",
    val description: String = "",
    val projectName: String = "",
    val eventType: String = CalendarEventType.MILESTONE.name,
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long = 0L,
    val relatedListCode: String? = null,
    val creatorId: String = "",
    val creatorName: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedEventType(): CalendarEventType = CalendarEventType.fromRaw(eventType)
}

data class SyncMetadata(
    val fromCache: Boolean = false,
    val hasPendingWrites: Boolean = false
)

object CodeNumberGenerator {
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generateListCode(projectName: String): String {
        val letters = projectName
            .uppercase()
            .filter { it in 'A'..'Z' }
            .take(3)
            .ifEmpty { "SD" }
        val number = Random.nextInt(1000, 9999)
        return "$letters-$number"
    }

    fun generateTaskCode(listCode: String, existingCount: Int): String {
        val nextNum = (existingCount + 1).toString().padStart(2, '0')
        return "$listCode-$nextNum"
    }

    fun generateTeamJoinCode(): String {
        val suffix = (1..4).map { ALPHANUM[Random.nextInt(ALPHANUM.length)] }.joinToString("")
        return "SD-$suffix"
    }
}
