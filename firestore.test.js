const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_1";
const BOB_UID = "bob_other_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated users cannot read or write any Four-Mind collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).collection("agents").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("deliverables").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("settings").doc("config").get());
});

test("Owner can create and partially update agents, tasks, deliverables, settings, connections, trends, and audit logs", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const now = new Date(Date.now() - 1000);

  const agentRef = db.collection("users").doc(ALICE_UID).collection("agents").doc("FACEBOOK");
  await assertSucceeds(
    agentRef.set({
      userId: ALICE_UID,
      agentId: "FACEBOOK",
      displayName: "Facebook Manager",
      wakeWord: "Hey Facebook",
      platform: "Facebook Page",
      voicePitch: 1.0,
      voiceRate: 1.0,
      language: "auto",
      enabled: true,
      state: "STANDBY",
      currentTask: "Ready",
      tasksCompleted: 0,
      tasksFailed: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(agentRef.update({ state: "LISTENING", currentTask: "Awaiting command", updatedAt: now }));
  await assertFails(agentRef.update({ agentId: "YOUTUBE", updatedAt: now }));
  await assertFails(agentRef.update({ createdAt: now, updatedAt: now }));

  const taskRef = db.collection("users").doc(ALICE_UID).collection("tasks").doc("task_01");
  await assertSucceeds(
    taskRef.set({
      userId: ALICE_UID,
      assignedAgent: "YOUTUBE",
      title: "Draft upload package",
      commandText: "Prepare a video upload plan",
      status: "RUNNING",
      platform: "YOUTUBE",
      retryCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(taskRef.update({ status: "COMPLETED", outputRef: "deliv_01", updatedAt: now }));
  await assertFails(taskRef.update({ status: "COMPLETED", ghostField: true, updatedAt: now }));

  const delivRef = db.collection("users").doc(ALICE_UID).collection("deliverables").doc("deliv_01");
  await assertSucceeds(
    delivRef.set({
      userId: ALICE_UID,
      title: "Tech Launch Breakdown",
      body: "Draft video description",
      platform: "YOUTUBE",
      sourceAgent: "YOUTUBE",
      mediaValidated: false,
      contentHash: "hash_abc123",
      qualityState: "PENDING_REVIEW",
      inspectionScore: 0,
      inspectionNotes: "Awaiting Chief inspection",
      revisionCount: 0,
      approvedByOwner: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(delivRef.update({ qualityState: "PUBLISHED", inspectionScore: 92, approvedByOwner: true, updatedAt: now }));
  // Terminal state lock: PUBLISHED deliverables cannot be mutated or deleted
  await assertFails(delivRef.update({ qualityState: "REJECTED", updatedAt: now }));
  await assertFails(delivRef.delete());

  const auditRef = db.collection("users").doc(ALICE_UID).collection("auditLogs").doc("log_01");
  await assertSucceeds(
    auditRef.set({
      userId: ALICE_UID,
      agentId: "CHIEF",
      eventType: "INSPECTION_PASSED",
      severity: "SUCCESS",
      summary: "Deliverable passed 12-point quality inspection.",
      createdAt: past,
    })
  );
  await assertFails(auditRef.update({ summary: "tampered" }));
  await assertFails(auditRef.delete());

  const settingsRef = db.collection("users").doc(ALICE_UID).collection("settings").doc("config");
  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      wakeWordContinuous: false,
      language: "auto",
      requireOwnerApproval: true,
      emergencyStopActive: false,
      autonomousMode: false,
      dailyTaskLimit: 25,
      quietHoursStart: "23:00",
      quietHoursEnd: "07:00",
      aiProvider: "Firebase AI Logic (Gemini)",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(settingsRef.update({ emergencyStopActive: true, updatedAt: now }));

  const connRef = db.collection("users").doc(ALICE_UID).collection("connections").doc("FACEBOOK");
  await assertSucceeds(
    connRef.set({
      userId: ALICE_UID,
      platform: "FACEBOOK",
      accountName: "",
      targetId: "",
      status: "DISCONNECTED",
      permissionScope: "pages_manage_posts,pages_read_engagement",
      createdAt: past,
      updatedAt: past,
    })
  );

  // List queries on empty & populated user-scoped subcollections succeed
  await assertSucceeds(db.collection("users").doc(ALICE_UID).collection("trends").get());
  await assertSucceeds(db.collection("users").doc(ALICE_UID).collection("agents").get());
});

test("Cross-user isolation and future timestamp/ID poisoning are rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("tasks").doc("bob_t1").set({
      userId: BOB_UID,
      assignedAgent: "FACEBOOK",
      title: "Private Bob task",
      commandText: "Secret plan",
      status: "QUEUED",
      platform: "FACEBOOK",
      retryCount: 0,
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tasks").doc("bob_t1").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tasks").get());

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("log_future").set({
      userId: ALICE_UID,
      agentId: "SYSTEM",
      eventType: "TEST",
      severity: "INFO",
      summary: "Future timestamp attempt",
      createdAt: new Date(Date.now() + 60000),
    })
  );
});
