const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ANIK_UID = "anik_admin_uid";
const ANIK_EMAIL = "anik.nwu@gmail.com";
const DEV_UID = "dev_uid_002";
const QA_UID = "qa_uid_003";
const CEO_UID = "ceo_uid_004";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function makeUserProfile(uid, email, role, workspaceAdmin) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    displayName: role + " User",
    email,
    role,
    workspaceAdmin,
    activeTeamId: "team_alpha",
    emailNotificationsEnabled: true,
    deviceNotificationsEnabled: true,
    deadlineReminderHours: 24,
    notifyOnTaskUpdates: true,
    notifyOnDirectMessages: true,
    offlineModePreferred: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeTeamMember(uid, role, workspaceAdmin, defaultAdmin, memberUids) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    teamId: "team_alpha",
    displayName: role + " User",
    role,
    authorityLabel: workspaceAdmin ? "Admin" : "Member",
    workspaceAdmin,
    defaultAdmin,
    memberUids,
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// --- 1. DEFAULT ADMIN (anik.nwu@gmail.com) & ADMIN-ONLY PROMOTION ---

test("Default Admin anik.nwu@gmail.com & Admin-only promotion rules enforced", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const anikDb = testEnv
    .authenticatedContext(ANIK_UID, { email: ANIK_EMAIL })
    .firestore();
  const devDb = testEnv
    .authenticatedContext(DEV_UID, { email: "dev@team.com" })
    .firestore();
  const qaDb = testEnv
    .authenticatedContext(QA_UID, { email: "qa@team.com" })
    .firestore();

  // Unauthenticated denied
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ANIK_UID)
      .set(makeUserProfile(ANIK_UID, ANIK_EMAIL, "Team Lead", true))
  );

  // Default admin creates profile with workspaceAdmin = true
  await assertSucceeds(
    anikDb
      .collection("users")
      .doc(ANIK_UID)
      .set(makeUserProfile(ANIK_UID, ANIK_EMAIL, "Team Lead", true))
  );
  await assertSucceeds(
    anikDb
      .collection("team_members")
      .doc(`team_alpha_${ANIK_UID}`)
      .set(makeTeamMember(ANIK_UID, "Team Lead", true, true, [ANIK_UID]))
  );

  // Normal member CANNOT self-register as workspaceAdmin = true
  await assertFails(
    devDb
      .collection("users")
      .doc(DEV_UID)
      .set(makeUserProfile(DEV_UID, "dev@team.com", "Android Dev", true))
  );

  // Normal member registers with workspaceAdmin = false
  await assertSucceeds(
    devDb
      .collection("users")
      .doc(DEV_UID)
      .set(makeUserProfile(DEV_UID, "dev@team.com", "Android Dev", false))
  );
  await assertSucceeds(
    devDb
      .collection("team_members")
      .doc(`team_alpha_${DEV_UID}`)
      .set(makeTeamMember(DEV_UID, "Android Dev", false, false, [ANIK_UID, DEV_UID]))
  );

  await assertSucceeds(
    qaDb
      .collection("users")
      .doc(QA_UID)
      .set(makeUserProfile(QA_UID, "qa@team.com", "QA", false))
  );
  await assertSucceeds(
    qaDb
      .collection("team_members")
      .doc(`team_alpha_${QA_UID}`)
      .set(makeTeamMember(QA_UID, "QA", false, false, [ANIK_UID, DEV_UID, QA_UID]))
  );

  // Normal member CANNOT promote self or another member to Admin
  await assertFails(
    devDb.collection("users").doc(DEV_UID).update({
      workspaceAdmin: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    devDb.collection("users").doc(QA_UID).update({
      workspaceAdmin: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    devDb.collection("team_members").doc(`team_alpha_${QA_UID}`).update({
      workspaceAdmin: true,
      authorityLabel: "Admin",
      updatedAt: pastDate(1000),
    })
  );

  // Default admin CAN promote Dev to Admin
  await assertSucceeds(
    anikDb.collection("users").doc(DEV_UID).update({
      workspaceAdmin: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    anikDb.collection("team_members").doc(`team_alpha_${DEV_UID}`).update({
      workspaceAdmin: true,
      authorityLabel: "Admin",
      updatedAt: pastDate(1000),
    })
  );

  // Promoted Admin (Dev) CAN now promote QA to Admin, but CANNOT demote default admin Anik
  await assertSucceeds(
    devDb.collection("users").doc(QA_UID).update({
      workspaceAdmin: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    devDb.collection("users").doc(ANIK_UID).update({
      workspaceAdmin: false,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    devDb.collection("team_members").doc(`team_alpha_${ANIK_UID}`).update({
      workspaceAdmin: false,
      authorityLabel: "Member",
      updatedAt: pastDate(500),
    })
  );
});

// --- 2. ADMIN-ONLY ALL TASK LISTS & ASSIGNED-ONLY NORMAL MEMBER VISIBILITY ---

test("Task Lists & Tasks: Admin sees all lists/tasks; Normal member sees ONLY assigned tasks", async () => {
  const anikDb = testEnv
    .authenticatedContext(ANIK_UID, { email: ANIK_EMAIL })
    .firestore();
  const devDb = testEnv
    .authenticatedContext(DEV_UID, { email: "dev@team.com" })
    .firestore();
  const qaDb = testEnv
    .authenticatedContext(QA_UID, { email: "qa@team.com" })
    .firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    anikDb
      .collection("users")
      .doc(ANIK_UID)
      .set(makeUserProfile(ANIK_UID, ANIK_EMAIL, "Team Lead", true))
  );
  await assertSucceeds(
    devDb
      .collection("users")
      .doc(DEV_UID)
      .set(makeUserProfile(DEV_UID, "dev@team.com", "Android Dev", false))
  );
  await assertSucceeds(
    qaDb
      .collection("users")
      .doc(QA_UID)
      .set(makeUserProfile(QA_UID, "qa@team.com", "QA", false))
  );

  // Admin creates task list
  const listDoc = {
    teamId: "team_alpha",
    codeNumber: "SD-4821",
    title: "Sprint 14 Mobile",
    projectName: "SprintDock",
    sprintName: "Sprint 14",
    ownerId: ANIK_UID,
    ownerName: "Anik",
    authorityType: "CONTRIBUTOR",
    memberUids: [ANIK_UID, DEV_UID, QA_UID],
    sharedMemberNames: ["Anik", "Dev", "QA"],
    archived: false,
    dueDateMillis: Date.now() + 86400000 * 7,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(anikDb.collection("task_lists").doc("list_1").set(listDoc));

  // Admin can list ALL task lists; normal member CANNOT read task lists
  await assertSucceeds(anikDb.collection("task_lists").get());
  await assertFails(devDb.collection("task_lists").get());
  await assertFails(devDb.collection("task_lists").doc("list_1").get());

  // Admin creates two tasks: one assigned to DEV, one assigned to QA
  const devTask = {
    listId: "list_1",
    listCode: "SD-4821",
    projectName: "SprintDock",
    taskCode: "SD-4821-01",
    title: "Build login UI",
    description: "Compose screen",
    status: "TODO",
    priority: "HIGH",
    storyPoints: 5,
    creatorId: ANIK_UID,
    assigneeId: DEV_UID,
    assigneeName: "Android Dev User",
    dueDateMillis: Date.now() + 86400000 * 3,
    memberUids: [ANIK_UID, DEV_UID],
    listAuthorityType: "CONTRIBUTOR",
    listOwnerId: ANIK_UID,
    attachmentsCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
  const qaTask = {
    ...devTask,
    taskCode: "SD-4821-02",
    title: "Verify payment flow",
    assigneeId: QA_UID,
    assigneeName: "QA User",
    memberUids: [ANIK_UID, QA_UID],
  };

  await assertSucceeds(anikDb.collection("tasks").doc("task_dev").set(devTask));
  await assertSucceeds(anikDb.collection("tasks").doc("task_qa").set(qaTask));

  // Admin sees all tasks; normal member can ONLY query their assigned tasks
  await assertSucceeds(anikDb.collection("tasks").get());
  await assertSucceeds(
    devDb.collection("tasks").where("assigneeId", "==", DEV_UID).get()
  );
  await assertFails(devDb.collection("tasks").get());
  await assertFails(devDb.collection("tasks").doc("task_qa").get());
  await assertSucceeds(devDb.collection("tasks").doc("task_dev").get());
});

// --- 3. ROLE-BASED STATUS TRANSITIONS (Android Dev, Game Dev, Artist, QA, Team Lead, CEO, CTO) ---

test("Role status transitions: Dev/GameDev/Artist (Todo/InProgress/Done), QA (InReview/Done), Lead/CEO/CTO (All)", async () => {
  const anikDb = testEnv
    .authenticatedContext(ANIK_UID, { email: ANIK_EMAIL })
    .firestore();
  const devDb = testEnv
    .authenticatedContext(DEV_UID, { email: "dev@team.com" })
    .firestore();
  const qaDb = testEnv
    .authenticatedContext(QA_UID, { email: "qa@team.com" })
    .firestore();
  const ceoDb = testEnv
    .authenticatedContext(CEO_UID, { email: "ceo@team.com" })
    .firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    anikDb
      .collection("users")
      .doc(ANIK_UID)
      .set(makeUserProfile(ANIK_UID, ANIK_EMAIL, "Team Lead", true))
  );
  await assertSucceeds(
    devDb
      .collection("users")
      .doc(DEV_UID)
      .set(makeUserProfile(DEV_UID, "dev@team.com", "Game Dev", false))
  );
  await assertSucceeds(
    qaDb
      .collection("users")
      .doc(QA_UID)
      .set(makeUserProfile(QA_UID, "qa@team.com", "QA", false))
  );
  await assertSucceeds(
    ceoDb
      .collection("users")
      .doc(CEO_UID)
      .set(makeUserProfile(CEO_UID, "ceo@team.com", "CEO", false))
  );

  await assertSucceeds(
    anikDb.collection("task_lists").doc("list_1").set({
      teamId: "team_alpha",
      codeNumber: "GM-1001",
      title: "Gameplay Polish",
      projectName: "Arena",
      sprintName: "Sprint 2",
      ownerId: ANIK_UID,
      ownerName: "Anik",
      authorityType: "CONTRIBUTOR",
      memberUids: [ANIK_UID, DEV_UID, QA_UID, CEO_UID],
      sharedMemberNames: ["Anik", "Game Dev", "QA", "CEO"],
      archived: false,
      dueDateMillis: Date.now() + 86400000 * 7,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const baseTask = {
    listId: "list_1",
    listCode: "GM-1001",
    projectName: "Arena",
    taskCode: "GM-1001-01",
    title: "Physics tuning",
    description: "",
    status: "TODO",
    priority: "MEDIUM",
    storyPoints: 3,
    creatorId: ANIK_UID,
    dueDateMillis: Date.now() + 86400000 * 3,
    listAuthorityType: "CONTRIBUTOR",
    listOwnerId: ANIK_UID,
    attachmentsCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    anikDb.collection("tasks").doc("t_dev").set({
      ...baseTask,
      assigneeId: DEV_UID,
      assigneeName: "Game Dev User",
      memberUids: [ANIK_UID, DEV_UID],
    })
  );
  await assertSucceeds(
    anikDb.collection("tasks").doc("t_qa").set({
      ...baseTask,
      taskCode: "GM-1001-02",
      assigneeId: QA_UID,
      assigneeName: "QA User",
      memberUids: [ANIK_UID, QA_UID],
    })
  );
  await assertSucceeds(
    anikDb.collection("tasks").doc("t_ceo").set({
      ...baseTask,
      taskCode: "GM-1001-03",
      assigneeId: CEO_UID,
      assigneeName: "CEO User",
      memberUids: [ANIK_UID, CEO_UID],
    })
  );

  // Game Dev: IN_PROGRESS & DONE allowed; IN_REVIEW denied
  await assertSucceeds(
    devDb.collection("tasks").doc("t_dev").update({
      status: "IN_PROGRESS",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    devDb.collection("tasks").doc("t_dev").update({
      status: "IN_REVIEW",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    devDb.collection("tasks").doc("t_dev").update({
      status: "DONE",
      updatedAt: pastDate(1000),
    })
  );

  // QA: IN_REVIEW & DONE allowed; TODO & IN_PROGRESS denied
  await assertFails(
    qaDb.collection("tasks").doc("t_qa").update({
      status: "IN_PROGRESS",
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    qaDb.collection("tasks").doc("t_qa").update({
      status: "IN_REVIEW",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    qaDb.collection("tasks").doc("t_qa").update({
      status: "DONE",
      updatedAt: pastDate(1000),
    })
  );

  // CEO (same authorization as Team Lead & CTO): ALL 4 statuses allowed + full task edit
  await assertSucceeds(
    ceoDb.collection("tasks").doc("t_ceo").update({
      status: "IN_REVIEW",
      priority: "URGENT",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    ceoDb.collection("tasks").doc("t_ceo").update({
      status: "IN_PROGRESS",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    ceoDb.collection("tasks").doc("t_ceo").update({
      status: "DONE",
      updatedAt: pastDate(500),
    })
  );
});

// --- 4. DIRECT MESSAGING & SHARED CALENDAR ---

test("Direct Messaging & Calendar Events remain member-scoped", async () => {
  const anikDb = testEnv
    .authenticatedContext(ANIK_UID, { email: ANIK_EMAIL })
    .firestore();
  const devDb = testEnv
    .authenticatedContext(DEV_UID, { email: "dev@team.com" })
    .firestore();
  const qaDb = testEnv
    .authenticatedContext(QA_UID, { email: "qa@team.com" })
    .firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    anikDb.collection("dm_threads").doc("thread_1").set({
      teamId: "team_alpha",
      title: "Sprint 14 Standup",
      threadType: "GROUP",
      creatorId: ANIK_UID,
      memberUids: [ANIK_UID, DEV_UID],
      memberNames: ["Anik", "Dev"],
      lastMessageText: "Kickoff!",
      lastMessageSenderName: "Anik",
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    devDb.collection("dm_threads").doc("thread_1").collection("messages").doc("msg_1").set({
      threadId: "thread_1",
      senderId: DEV_UID,
      senderName: "Dev",
      senderRole: "Android Dev",
      text: "Hey @Anik check #SD-4821-01 ready for QA",
      relatedTaskCode: "SD-4821-01",
      mentionedUids: [ANIK_UID],
      linkedTaskCodes: ["SD-4821-01"],
      memberUids: [ANIK_UID, DEV_UID],
      createdAt: pastDate(1000),
    })
  );

  await assertFails(qaDb.collection("dm_threads").doc("thread_1").get());
  await assertFails(
    qaDb.collection("dm_threads").doc("thread_1").collection("messages").doc("msg_1").get()
  );
});

// --- 5. QA BUG-REPRO & REQUEST CHANGES FLOW ---

test("QA Bug-Repro: QA logs bug report & triggers Request Changes (IN_REVIEW -> IN_PROGRESS)", async () => {
  const anikDb = testEnv
    .authenticatedContext(ANIK_UID, { email: ANIK_EMAIL })
    .firestore();
  const qaDb = testEnv
    .authenticatedContext(QA_UID, { email: "qa@team.com" })
    .firestore();
  const devDb = testEnv
    .authenticatedContext(DEV_UID, { email: "dev@team.com" })
    .firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    anikDb.collection("users").doc(ANIK_UID).set(makeUserProfile(ANIK_UID, ANIK_EMAIL, "Team Lead", true))
  );
  await assertSucceeds(
    qaDb.collection("users").doc(QA_UID).set(makeUserProfile(QA_UID, "qa@team.com", "QA", false))
  );
  await assertSucceeds(
    devDb.collection("users").doc(DEV_UID).set(makeUserProfile(DEV_UID, "dev@team.com", "Android Dev", false))
  );

  await assertSucceeds(
    anikDb.collection("task_lists").doc("list_qa").set({
      teamId: "team_alpha",
      codeNumber: "QA-2025",
      title: "Release Candidate QA",
      projectName: "SprintDock",
      sprintName: "Sprint 15",
      ownerId: ANIK_UID,
      ownerName: "Anik",
      authorityType: "CONTRIBUTOR",
      memberUids: [ANIK_UID, QA_UID, DEV_UID],
      sharedMemberNames: ["Anik", "QA", "Dev"],
      archived: false,
      dueDateMillis: Date.now() + 86400000 * 5,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    anikDb.collection("tasks").doc("task_review").set({
      listId: "list_qa",
      listCode: "QA-2025",
      projectName: "SprintDock",
      taskCode: "QA-2025-01",
      title: "Shader crash on Mali GPU",
      description: "Repro on login screen",
      status: "IN_REVIEW",
      priority: "HIGH",
      storyPoints: 5,
      creatorId: ANIK_UID,
      assigneeId: QA_UID,
      assigneeName: "QA User",
      dueDateMillis: Date.now() + 86400000 * 2,
      memberUids: [ANIK_UID, QA_UID],
      listAuthorityType: "CONTRIBUTOR",
      listOwnerId: ANIK_UID,
      attachmentsCount: 0,
      openBugsCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // QA logs a HIGH bug report
  await assertSucceeds(
    qaDb.collection("tasks").doc("task_review").collection("bug_reports").doc("bug_1").set({
      taskId: "task_review",
      taskCode: "QA-2025-01",
      reporterUid: QA_UID,
      reporterName: "QA User",
      reporterRole: "QA",
      severity: "HIGH",
      summary: "Crash when opening inventory",
      reproSteps: "1. Tap Bag\n2. Scroll fast",
      requestedChanges: true,
      resolved: false,
      attachmentName: "annotated_bug_1.png",
      attachmentDriveLink: "https://drive.google.com/file/d/abc/view",
      memberUids: [ANIK_UID, QA_UID],
      createdAt: pastDate(1500),
    })
  );

  // QA triggers Request Changes (IN_REVIEW -> IN_PROGRESS with openBugsCount increment) -> ALLOWED
  await assertSucceeds(
    qaDb.collection("tasks").doc("task_review").update({
      status: "IN_PROGRESS",
      lastBugSeverity: "HIGH",
      lastQaNote: "Crash when opening inventory",
      openBugsCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Unassigned Dev cannot read QA bug report
  await assertFails(
    devDb.collection("tasks").doc("task_review").collection("bug_reports").doc("bug_1").get()
  );

  // Admin can resolve the bug report
  await assertSucceeds(
    anikDb.collection("tasks").doc("task_review").collection("bug_reports").doc("bug_1").update({
      resolved: true,
    })
  );
});
