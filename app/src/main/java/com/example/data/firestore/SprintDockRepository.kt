package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.AuthorityType
import com.example.data.model.BugSeverity
import com.example.data.model.CalendarEvent
import com.example.data.model.CalendarEventType
import com.example.data.model.CodeNumberGenerator
import com.example.data.model.DEFAULT_ADMIN_EMAIL
import com.example.data.model.DirectMessage
import com.example.data.model.DirectThread
import com.example.data.model.MemberCategory
import com.example.data.model.QaBugReport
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
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class SyncedCollection<T>(
    val items: List<T>,
    val syncMetadata: SyncMetadata
)

class SprintDockRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // --- OFFLINE SYNC MODE CONTROL ---

    suspend fun setOfflineMode(offline: Boolean): Result<Unit> = try {
        if (offline) {
            db.disableNetwork().await()
        } else {
            db.enableNetwork().await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Failed toggling Firestore network state: ${e.message}")
        Result.failure(e)
    }

    // --- WORKSPACE BOOTSTRAP ---

    suspend fun ensureUserAndTeamWorkspace(): Result<UserProfile> {
        val firebaseUser = auth.currentUser
        val uid = firebaseUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val defaultAdmin = isDefaultAdminEmail(firebaseUser.email)
        val userRef = db.collection("users").document(uid)
        return try {
            val snap = userRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (existing != null) {
                    val normalizedCategory = MemberCategory.fromRaw(existing.role).label
                    val targetAdmin = if (defaultAdmin) true else existing.workspaceAdmin
                    val needsProfileMigration = !snap.contains("workspaceAdmin") ||
                        existing.role != normalizedCategory ||
                        existing.workspaceAdmin != targetAdmin

                    if (needsProfileMigration) {
                        userRef.update(
                            mapOf(
                                "role" to normalizedCategory,
                                "workspaceAdmin" to targetAdmin,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }

                    if (existing.activeTeamId.isNotBlank()) {
                        val memberDocId = "${existing.activeTeamId}_${uid}".take(128)
                        val memberRef = db.collection("team_members").document(memberDocId)
                        runCatching {
                            val memberSnap = memberRef.get().await()
                            if (memberSnap.exists()) {
                                val needsMemberMigration = !memberSnap.contains("workspaceAdmin") ||
                                    !memberSnap.contains("defaultAdmin") ||
                                    memberSnap.getString("role") != normalizedCategory ||
                                    (defaultAdmin && memberSnap.getBoolean("workspaceAdmin") != true)
                                if (needsMemberMigration) {
                                    memberRef.update(
                                        mapOf(
                                            "role" to normalizedCategory,
                                            "workspaceAdmin" to targetAdmin,
                                            "defaultAdmin" to defaultAdmin,
                                            "authorityLabel" to if (targetAdmin) "Admin" else "Member",
                                            "updatedAt" to FieldValue.serverTimestamp()
                                        )
                                    ).await()
                                }
                            }
                        }
                    }

                    return Result.success(
                        existing.copy(
                            role = normalizedCategory,
                            workspaceAdmin = targetAdmin
                        )
                    )
                }
            }

            val displayName = (firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: "Team Member").take(60)
            val email = (firebaseUser.email?.takeIf { it.isNotBlank() } ?: "member@sprintdock.dev").take(120)
            val photoUrl = firebaseUser.photoUrl?.toString()?.take(500)
            val defaultRole = if (defaultAdmin) {
                MemberCategory.TEAM_LEAD.label
            } else {
                MemberCategory.ANDROID_DEV.label
            }

            val teamId = "team_${uid.take(24)}"
            val joinCode = CodeNumberGenerator.generateTeamJoinCode()
            val teamName = "${displayName.substringBefore(" ")}'s Dev Team".take(80)

            val teamPayload = mapOf(
                "name" to teamName,
                "joinCode" to joinCode,
                "ownerId" to uid,
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("teams").document(teamId).set(teamPayload).await()

            val invitePayload = mapOf(
                "teamId" to teamId,
                "teamName" to teamName,
                "ownerId" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("team_invites").document(joinCode).set(invitePayload).await()

            val memberDocId = "${teamId}_${uid}".take(128)
            val memberPayload = mapOf(
                "userId" to uid,
                "teamId" to teamId,
                "displayName" to displayName,
                "photoUrl" to photoUrl,
                "role" to defaultRole,
                "authorityLabel" to if (defaultAdmin) "Admin" else "Member",
                "workspaceAdmin" to defaultAdmin,
                "defaultAdmin" to defaultAdmin,
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("team_members").document(memberDocId).set(memberPayload).await()

            val profilePayload = mapOf(
                "userId" to uid,
                "displayName" to displayName,
                "email" to email,
                "photoUrl" to photoUrl,
                "role" to defaultRole,
                "workspaceAdmin" to defaultAdmin,
                "activeTeamId" to teamId,
                "emailNotificationsEnabled" to true,
                "deviceNotificationsEnabled" to true,
                "deadlineReminderHours" to 24L,
                "notifyOnTaskUpdates" to true,
                "notifyOnDirectMessages" to true,
                "offlineModePreferred" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            userRef.set(profilePayload).await()

            // Create an initial general team channel so messaging works immediately
            val channelRef = db.collection("dm_threads").document()
            val channelPayload = mapOf(
                "teamId" to teamId,
                "title" to "#general-sprint",
                "threadType" to ThreadType.GROUP.name,
                "creatorId" to uid,
                "memberUids" to listOf(uid),
                "memberNames" to listOf(displayName),
                "lastMessageText" to "Workspace ready for real-time team updates.",
                "lastMessageSenderName" to displayName,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            channelRef.set(channelPayload).await()

            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = displayName,
                    email = email,
                    photoUrl = photoUrl,
                    role = defaultRole,
                    workspaceAdmin = defaultAdmin,
                    activeTeamId = teamId
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userRef.path)
            Result.failure(e)
        }
    }

    // --- REAL-TIME STREAMS ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.GET, path); throw error }
        )
    }

    fun observeTeams(userId: String): Flow<List<Team>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "teams"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(Team::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeTeamMembers(userId: String, isAdmin: Boolean): Flow<List<TeamMember>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "team_members"
        val query = if (isAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereArrayContains("memberUids", uid)
        }
        emitAll(
            query
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(TeamMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .distinctBy { it.userId }
                        .sortedWith(
                            compareByDescending<TeamMember> { it.defaultAdmin }
                                .thenByDescending { it.workspaceAdmin }
                                .thenBy { it.displayName.lowercase() }
                        )
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeTaskLists(userId: String, isAdmin: Boolean): Flow<SyncedCollection<TaskList>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        if (!isAdmin) {
            emit(SyncedCollection(emptyList(), SyncMetadata()))
            return@flow
        }
        val path = "task_lists"
        emitAll(
            db.collection(path)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    val lists = snap.toObjects(
                        TaskList::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    SyncedCollection(
                        items = lists,
                        syncMetadata = SyncMetadata(
                            fromCache = snap.metadata.isFromCache,
                            hasPendingWrites = snap.metadata.hasPendingWrites()
                        )
                    )
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeTasks(userId: String, isAdmin: Boolean): Flow<SyncedCollection<SprintTask>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "tasks"
        val query = if (isAdmin) {
            db.collection(path)
        } else {
            db.collection(path).whereEqualTo("assigneeId", uid)
        }
        emitAll(
            query
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    val tasks = snap.toObjects(
                        SprintTask::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    SyncedCollection(
                        items = tasks,
                        syncMetadata = SyncMetadata(
                            fromCache = snap.metadata.isFromCache,
                            hasPendingWrites = snap.metadata.hasPendingWrites()
                        )
                    )
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeTaskAttachments(taskId: String, userId: String, isAdmin: Boolean): Flow<List<TaskAttachment>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "tasks/$taskId/attachments"
        val base = db.collection("tasks").document(taskId).collection("attachments")
        val query = if (isAdmin) {
            base
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        emitAll(
            query
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(
                        TaskAttachment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeTaskBugReports(taskId: String, userId: String, isAdmin: Boolean): Flow<List<QaBugReport>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "tasks/$taskId/bug_reports"
        val base = db.collection("tasks").document(taskId).collection("bug_reports")
        val query = if (isAdmin) {
            base
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        emitAll(
            query
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(
                        QaBugReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeDirectThreads(userId: String): Flow<List<DirectThread>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "dm_threads"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(
                        DirectThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeMessages(threadId: String, userId: String): Flow<List<DirectMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "dm_threads/$threadId/messages"
        emitAll(
            db.collection("dm_threads").document(threadId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(
                        DirectMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    fun observeCalendarEvents(userId: String): Flow<List<CalendarEvent>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "calendar_events"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(
                        CalendarEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.startTimeMillis }
                }
                .catch { error -> logFlowErrorIfSignedIn(error, uid, OperationType.LIST, path); throw error }
        )
    }

    // --- PROFILE & TEAM MUTATIONS ---

    suspend fun updateUserProfile(
        role: String,
        displayName: String,
        emailNotificationsEnabled: Boolean,
        deviceNotificationsEnabled: Boolean,
        deadlineReminderHours: Long,
        notifyOnTaskUpdates: Boolean,
        notifyOnDirectMessages: Boolean,
        offlineModePreferred: Boolean,
        activeTeamId: String,
        driveRootFolderId: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val cleanRole = MemberCategory.fromRaw(role).label
            val cleanName = displayName.trim().take(60).ifEmpty { "Team Member" }
            val clampedHours = deadlineReminderHours.coerceIn(1L, 168L)

            val updates = mutableMapOf<String, Any>(
                "role" to cleanRole,
                "displayName" to cleanName,
                "emailNotificationsEnabled" to emailNotificationsEnabled,
                "deviceNotificationsEnabled" to deviceNotificationsEnabled,
                "deadlineReminderHours" to clampedHours,
                "notifyOnTaskUpdates" to notifyOnTaskUpdates,
                "notifyOnDirectMessages" to notifyOnDirectMessages,
                "offlineModePreferred" to offlineModePreferred,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!driveRootFolderId.isNullOrBlank()) {
                updates["driveRootFolderId"] = driveRootFolderId.take(128)
            }
            db.collection("users").document(uid).update(updates).await()

            if (activeTeamId.isNotBlank()) {
                val memberDocId = "${activeTeamId}_${uid}".take(128)
                db.collection("team_members").document(memberDocId)
                    .update(
                        mapOf(
                            "displayName" to cleanName,
                            "role" to cleanRole,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setMemberAdminAuthority(
        member: TeamMember,
        makeAdmin: Boolean
    ): Result<Unit> {
        val path = "team_members/${member.id}"
        return try {
            requireUserId()
            if (member.defaultAdmin && !makeAdmin) {
                return Result.failure(IllegalArgumentException("Default admin ($DEFAULT_ADMIN_EMAIL) cannot be demoted."))
            }
            val label = if (makeAdmin) "Admin" else "Member"
            db.collection("team_members").document(member.id)
                .update(
                    mapOf(
                        "workspaceAdmin" to makeAdmin,
                        "authorityLabel" to label,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            db.collection("users").document(member.userId)
                .update(
                    mapOf(
                        "workspaceAdmin" to makeAdmin,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemberCategory(
        member: TeamMember,
        category: MemberCategory
    ): Result<Unit> {
        val path = "team_members/${member.id}"
        return try {
            requireUserId()
            db.collection("team_members").document(member.id)
                .update(
                    mapOf(
                        "role" to category.label,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            db.collection("users").document(member.userId)
                .update(
                    mapOf(
                        "role" to category.label,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinTeamByCode(
        rawJoinCode: String,
        profile: UserProfile
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val code = rawJoinCode.trim().uppercase()
        if (code.length < 4 || code.length > 16 || !code.matches(Regex("^[A-Z0-9_\\-]+$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid team code (e.g. SD-7K4M)"))
        }
        val invitePath = "team_invites/$code"
        return try {
            val inviteSnap = db.collection("team_invites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("No team found for code $code"))
            }
            val teamId = inviteSnap.getString("teamId")
                ?: return Result.failure(IllegalStateException("Invalid invite record"))
            val teamName = inviteSnap.getString("teamName") ?: "Team Workspace"

            // Join the team using arrayUnion so rules verify self-addition
            db.collection("teams").document(teamId)
                .update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            val updatedTeam = db.collection("teams").document(teamId).get().await()
                .toObject(Team::class.java)
            val allMembers = (updatedTeam?.memberUids ?: listOf(uid)).distinct().take(15)

            val defaultAdmin = isDefaultAdminEmail(profile.email)
            val memberDocId = "${teamId}_${uid}".take(128)
            val memberPayload = mapOf(
                "userId" to uid,
                "teamId" to teamId,
                "displayName" to profile.displayName.take(60).ifEmpty { "Team Member" },
                "photoUrl" to profile.photoUrl,
                "role" to MemberCategory.fromRaw(profile.role).label,
                "authorityLabel" to if (defaultAdmin) "Admin" else "Member",
                "workspaceAdmin" to defaultAdmin,
                "defaultAdmin" to defaultAdmin,
                "memberUids" to allMembers,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("team_members").document(memberDocId).set(memberPayload).await()

            // Switch active team in user profile
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "activeTeamId" to teamId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(teamName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, invitePath)
            Result.failure(e)
        }
    }

    // --- TASK LISTS (UNIQUE CODE, SHARING & AUTHORITY) ---

    suspend fun createTaskList(
        teamId: String,
        title: String,
        projectName: String,
        sprintName: String,
        sprintGoal: String,
        ownerName: String,
        authorityType: AuthorityType,
        selectedMembers: List<TeamMember>,
        dueDateMillis: Long
    ): Result<TaskList> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(100)
        val cleanProject = projectName.trim().take(80)
        val cleanSprint = sprintName.trim().take(60).ifEmpty { "Sprint 1" }
        if (cleanTitle.isEmpty() || cleanProject.isEmpty()) {
            return Result.failure(IllegalArgumentException("List title and project name are required"))
        }

        val docRef = db.collection("task_lists").document()
        val codeNumber = CodeNumberGenerator.generateListCode(cleanProject)
        val memberUids = (listOf(uid) + selectedMembers.map { it.userId }).distinct().take(15)
        val memberNames = (listOf(ownerName.take(60)) + selectedMembers.map { it.displayName.take(60) })
            .distinct()
            .take(15)

        return try {
            val payload = mapOf(
                "teamId" to teamId.take(128),
                "codeNumber" to codeNumber,
                "title" to cleanTitle,
                "projectName" to cleanProject,
                "sprintName" to cleanSprint,
                "sprintGoal" to sprintGoal.trim().take(300).ifEmpty { null },
                "ownerId" to uid,
                "ownerName" to ownerName.take(60).ifEmpty { "Lead" },
                "authorityType" to authorityType.name,
                "memberUids" to memberUids,
                "sharedMemberNames" to memberNames,
                "archived" to false,
                "dueDateMillis" to dueDateMillis.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(
                TaskList(
                    id = docRef.id,
                    teamId = teamId,
                    codeNumber = codeNumber,
                    title = cleanTitle,
                    projectName = cleanProject,
                    sprintName = cleanSprint,
                    sprintGoal = sprintGoal.trim().take(300).ifEmpty { null },
                    ownerId = uid,
                    ownerName = ownerName,
                    authorityType = authorityType.name,
                    memberUids = memberUids,
                    sharedMemberNames = memberNames,
                    dueDateMillis = dueDateMillis
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskListSharing(
        list: TaskList,
        newAuthority: AuthorityType,
        selectedMembers: List<TeamMember>
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "task_lists/${list.id}"
        return try {
            val memberUids = (listOf(list.ownerId, uid) + selectedMembers.map { it.userId })
                .distinct()
                .take(15)
            val memberNames = (listOf(list.ownerName) + selectedMembers.map { it.displayName })
                .distinct()
                .take(15)
            db.collection("task_lists").document(list.id)
                .update(
                    mapOf(
                        "authorityType" to newAuthority.name,
                        "memberUids" to memberUids,
                        "sharedMemberNames" to memberNames,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SPRINT TASKS ---

    suspend fun createTask(
        list: TaskList,
        existingTasksInList: Int,
        title: String,
        description: String,
        priority: TaskPriority,
        storyPoints: Long,
        assignee: TeamMember?,
        dueDateMillis: Long,
        driveFolderId: String? = null,
        driveFolderUrl: String? = null
    ): Result<SprintTask> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(140)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Task title cannot be empty"))
        }
        val docRef = db.collection("tasks").document()
        val taskCode = CodeNumberGenerator.generateTaskCode(list.codeNumber, existingTasksInList)
        val taskMemberUids = (listOfNotNull(uid, list.ownerId, assignee?.userId) + list.memberUids)
            .distinct()
            .take(15)
        return try {
            val payload = mapOf(
                "listId" to list.id,
                "listCode" to list.codeNumber,
                "projectName" to list.projectName.take(80),
                "taskCode" to taskCode,
                "title" to cleanTitle,
                "description" to description.trim().take(2000),
                "status" to TaskStatus.TODO.name,
                "priority" to priority.name,
                "storyPoints" to storyPoints.coerceIn(0L, 100L),
                "creatorId" to uid,
                "assigneeId" to assignee?.userId,
                "assigneeName" to assignee?.displayName?.take(60),
                "dueDateMillis" to dueDateMillis.coerceAtLeast(0L),
                "memberUids" to taskMemberUids,
                "listAuthorityType" to list.authorityType,
                "listOwnerId" to list.ownerId,
                "driveFolderId" to driveFolderId?.take(128),
                "driveFolderUrl" to driveFolderUrl?.take(500),
                "attachmentsCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(
                SprintTask(
                    id = docRef.id,
                    listId = list.id,
                    listCode = list.codeNumber,
                    projectName = list.projectName,
                    taskCode = taskCode,
                    title = cleanTitle,
                    description = description.trim().take(2000),
                    status = TaskStatus.TODO.name,
                    priority = priority.name,
                    storyPoints = storyPoints,
                    creatorId = uid,
                    assigneeId = assignee?.userId,
                    assigneeName = assignee?.displayName,
                    dueDateMillis = dueDateMillis,
                    memberUids = list.memberUids,
                    listAuthorityType = list.authorityType,
                    listOwnerId = list.ownerId,
                    driveFolderId = driveFolderId,
                    driveFolderUrl = driveFolderUrl
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskStatus(taskId: String, newStatus: TaskStatus): Result<Unit> {
        val path = "tasks/$taskId"
        return try {
            requireUserId()
            db.collection("tasks").document(taskId)
                .update(
                    mapOf(
                        "status" to newStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskDetails(
        taskId: String,
        description: String,
        driveFolderId: String? = null,
        driveFolderUrl: String? = null
    ): Result<Unit> {
        val path = "tasks/$taskId"
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "description" to description.trim().take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!driveFolderId.isNullOrBlank()) {
                updates["driveFolderId"] = driveFolderId.take(128)
            }
            if (!driveFolderUrl.isNullOrBlank()) {
                updates["driveFolderUrl"] = driveFolderUrl.take(500)
            }
            db.collection("tasks").document(taskId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun attachMediaRecord(
        task: SprintTask,
        attachment: TaskAttachment,
        driveFolderId: String?,
        driveFolderUrl: String?
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val attRef = db.collection("tasks").document(task.id).collection("attachments").document()
        val attachmentMemberUids = (listOfNotNull(uid, task.assigneeId) + task.memberUids)
            .distinct()
            .take(15)
        return try {
            val payload = mapOf(
                "taskId" to task.id,
                "uploadedByUid" to uid,
                "uploadedByName" to attachment.uploadedByName.take(60).ifEmpty { "Member" },
                "fileName" to attachment.fileName.take(200).ifEmpty { "attachment" },
                "mediaType" to attachment.mediaType,
                "mimeType" to attachment.mimeType.take(100),
                "driveFileId" to attachment.driveFileId.take(128),
                "driveFolderId" to attachment.driveFolderId.take(128),
                "driveWebViewLink" to attachment.driveWebViewLink.take(500),
                "driveThumbnailUrl" to attachment.driveThumbnailUrl.take(500),
                "localUriString" to attachment.localUriString?.take(500),
                "syncStatus" to attachment.syncStatus,
                "fileSizeBytes" to attachment.fileSizeBytes.coerceIn(0L, 500_000_000L),
                "memberUids" to attachmentMemberUids,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            attRef.set(payload).await()

            val taskUpdates = mutableMapOf<String, Any>(
                "attachmentsCount" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!driveFolderId.isNullOrBlank()) {
                taskUpdates["driveFolderId"] = driveFolderId.take(128)
            }
            if (!driveFolderUrl.isNullOrBlank()) {
                taskUpdates["driveFolderUrl"] = driveFolderUrl.take(500)
            }
            db.collection("tasks").document(task.id).update(taskUpdates).await()

            Result.success(attRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, attRef.path)
            Result.failure(e)
        }
    }

    suspend fun markAttachmentSyncedToDrive(
        taskId: String,
        attachmentId: String,
        driveFileId: String,
        driveFolderId: String,
        driveWebViewLink: String,
        driveThumbnailUrl: String
    ): Result<Unit> {
        val path = "tasks/$taskId/attachments/$attachmentId"
        return try {
            requireUserId()
            db.collection("tasks").document(taskId)
                .collection("attachments").document(attachmentId)
                .update(
                    mapOf(
                        "driveFileId" to driveFileId.take(128),
                        "driveFolderId" to driveFolderId.take(128),
                        "driveWebViewLink" to driveWebViewLink.take(500),
                        "driveThumbnailUrl" to driveThumbnailUrl.take(500),
                        "syncStatus" to "SYNCED"
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitQaBugReport(
        task: SprintTask,
        reporterName: String,
        reporterRole: String,
        severity: BugSeverity,
        summary: String,
        reproSteps: String,
        requestChanges: Boolean,
        attachmentName: String? = null,
        attachmentDriveLink: String? = null
    ): Result<QaBugReport> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanSummary = summary.trim().take(200)
        if (cleanSummary.isEmpty()) {
            return Result.failure(IllegalArgumentException("Bug summary cannot be empty"))
        }
        val cleanSteps = reproSteps.trim().take(1500)
        val reportRef = db.collection("tasks").document(task.id).collection("bug_reports").document()
        val reportMembers = (listOfNotNull(uid, task.assigneeId, task.listOwnerId) + task.memberUids)
            .distinct()
            .take(15)
        return try {
            val payload = mapOf(
                "taskId" to task.id,
                "taskCode" to task.taskCode.take(32),
                "reporterUid" to uid,
                "reporterName" to reporterName.take(60).ifEmpty { "QA" },
                "reporterRole" to reporterRole.take(50).ifEmpty { MemberCategory.QA.label },
                "severity" to severity.name,
                "summary" to cleanSummary,
                "reproSteps" to cleanSteps,
                "requestedChanges" to requestChanges,
                "resolved" to false,
                "attachmentName" to attachmentName?.trim()?.take(200)?.ifEmpty { null },
                "attachmentDriveLink" to attachmentDriveLink?.trim()?.take(500)?.ifEmpty { null },
                "memberUids" to reportMembers,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            reportRef.set(payload).await()

            val nextOpenCount = (task.openBugsCount + 1L).coerceIn(1L, 100L)
            val taskUpdates = mutableMapOf<String, Any>(
                "lastBugSeverity" to severity.name,
                "lastQaNote" to cleanSummary.take(500),
                "openBugsCount" to nextOpenCount,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (requestChanges) {
                taskUpdates["status"] = TaskStatus.IN_PROGRESS.name
            }
            db.collection("tasks").document(task.id).update(taskUpdates).await()

            Result.success(
                QaBugReport(
                    id = reportRef.id,
                    taskId = task.id,
                    taskCode = task.taskCode,
                    reporterUid = uid,
                    reporterName = reporterName,
                    reporterRole = reporterRole,
                    severity = severity.name,
                    summary = cleanSummary,
                    reproSteps = cleanSteps,
                    requestedChanges = requestChanges,
                    resolved = false,
                    attachmentName = attachmentName,
                    attachmentDriveLink = attachmentDriveLink,
                    memberUids = reportMembers
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reportRef.path)
            Result.failure(e)
        }
    }

    suspend fun setBugReportResolved(
        task: SprintTask,
        reportId: String,
        resolved: Boolean
    ): Result<Unit> {
        val path = "tasks/${task.id}/bug_reports/$reportId"
        return try {
            requireUserId()
            db.collection("tasks").document(task.id)
                .collection("bug_reports").document(reportId)
                .update("resolved", resolved)
                .await()
            val delta = if (resolved) -1L else 1L
            val nextCount = (task.openBugsCount + delta).coerceIn(0L, 100L)
            db.collection("tasks").document(task.id)
                .update(
                    mapOf(
                        "openBugsCount" to nextCount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        val path = "tasks/$taskId"
        return try {
            requireUserId()
            db.collection("tasks").document(taskId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- DIRECT MESSAGING ---

    suspend fun createDirectThread(
        teamId: String,
        title: String,
        threadType: ThreadType,
        creatorName: String,
        selectedMembers: List<TeamMember>
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Channel or conversation title is required"))
        }
        val docRef = db.collection("dm_threads").document()
        val memberUids = (listOf(uid) + selectedMembers.map { it.userId }).distinct().take(15)
        val memberNames = (listOf(creatorName.take(60)) + selectedMembers.map { it.displayName.take(60) })
            .distinct()
            .take(15)
        return try {
            val payload = mapOf(
                "teamId" to teamId.take(128),
                "title" to cleanTitle,
                "threadType" to threadType.name,
                "creatorId" to uid,
                "memberUids" to memberUids,
                "memberNames" to memberNames,
                "lastMessageText" to "Conversation started",
                "lastMessageSenderName" to creatorName.take(60).ifEmpty { "Member" },
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendDirectMessage(
        thread: DirectThread,
        senderName: String,
        senderRole: String,
        text: String,
        relatedTaskCode: String? = null,
        mentionedUids: List<String> = emptyList(),
        linkedTaskCodes: List<String> = emptyList()
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanText = text.trim().take(2000)
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message cannot be empty"))
        }
        val cleanMentions = mentionedUids.filter { it.isNotBlank() }.distinct().take(15)
        val cleanLinkedCodes = linkedTaskCodes.map { it.trim().uppercase().take(32) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)
        val primaryTaskCode = relatedTaskCode?.trim()?.uppercase()?.take(32)?.ifEmpty { null }
            ?: cleanLinkedCodes.firstOrNull()
        val msgRef = db.collection("dm_threads").document(thread.id).collection("messages").document()
        return try {
            val payload = mapOf(
                "threadId" to thread.id,
                "senderId" to uid,
                "senderName" to senderName.take(60).ifEmpty { "Member" },
                "senderRole" to senderRole.take(50),
                "text" to cleanText,
                "relatedTaskCode" to primaryTaskCode,
                "mentionedUids" to cleanMentions,
                "linkedTaskCodes" to cleanLinkedCodes,
                "memberUids" to thread.memberUids.take(15),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            msgRef.set(payload).await()

            db.collection("dm_threads").document(thread.id)
                .update(
                    mapOf(
                        "lastMessageText" to cleanText.take(300),
                        "lastMessageSenderName" to senderName.take(60).ifEmpty { "Member" },
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    // --- SHARED PROJECT CALENDAR ---

    suspend fun createCalendarEvent(
        teamId: String,
        title: String,
        description: String,
        projectName: String,
        eventType: CalendarEventType,
        startTimeMillis: Long,
        endTimeMillis: Long,
        relatedListCode: String?,
        creatorName: String,
        memberUids: List<String>
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(120)
        val cleanProject = projectName.trim().take(80).ifEmpty { "General" }
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Event title is required"))
        }
        val safeStart = startTimeMillis.coerceAtLeast(1L)
        val safeEnd = endTimeMillis.coerceAtLeast(safeStart)
        val allMembers = (listOf(uid) + memberUids).distinct().take(15)
        val docRef = db.collection("calendar_events").document()

        return try {
            val payload = mapOf(
                "teamId" to teamId.take(128),
                "title" to cleanTitle,
                "description" to description.trim().take(500),
                "projectName" to cleanProject,
                "eventType" to eventType.name,
                "startTimeMillis" to safeStart,
                "endTimeMillis" to safeEnd,
                "relatedListCode" to relatedListCode?.trim()?.take(24)?.ifEmpty { null },
                "creatorId" to uid,
                "creatorName" to creatorName.take(60).ifEmpty { "Member" },
                "memberUids" to allMembers,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCalendarEvent(eventId: String): Result<Unit> {
        val path = "calendar_events/$eventId"
        return try {
            requireUserId()
            db.collection("calendar_events").document(eventId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logFlowErrorIfSignedIn(
        error: Throwable,
        uid: String,
        op: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    companion object {
        private const val TAG = "SprintDockRepo"

        fun createConfiguredFirestore(databaseId: String): FirebaseFirestore {
            val firestore = FirebaseFirestore.getInstance(databaseId)
            try {
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                            .build()
                    )
                    .build()
                firestore.firestoreSettings = settings
            } catch (e: IllegalStateException) {
                // Settings already applied on this Firestore instance
                Log.d(TAG, "Firestore persistent cache settings already configured")
            }
            return firestore
        }
    }
}
