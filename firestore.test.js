const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user cannot read or write any HAI OS collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/missions`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/missions`).doc("m_1").set({
      userId: ALICE_UID,
      objective: "Hack system",
      approvalPolicy: "BALANCED",
      status: "PLANNING",
      idempotencyKey: "idem_1",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's mission and telemetry", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${ALICE_UID}/missions/m_alice`).set({
      userId: ALICE_UID,
      objective: "Analyze telemetry",
      approvalPolicy: "BALANCED",
      status: "RUNNING",
      idempotencyKey: "k1",
      createdAt: past,
      updatedAt: past,
    });
    await db.doc(`users/${ALICE_UID}/auditLogs/log_1`).set({
      userId: ALICE_UID,
      missionId: "m_alice",
      actor: "SYSTEM",
      action: "MISSION_CREATED",
      detail: "Created mission",
      severity: "INFO",
      createdAt: past,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/missions/m_alice`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/missions/m_alice`).update({
      status: "INTERRUPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/auditLogs`).get());
});

test("Backend-enforced approval gate blocks subtask completion without APPROVED ApprovalRequest", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1`).set({
      userId: ALICE_UID,
      objective: "Research market trends and draft brief",
      approvalPolicy: "BALANCED",
      status: "RUNNING",
      idempotencyKey: "idem_m1",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/subtasks/s_1`).set({
      userId: ALICE_UID,
      missionId: "m_1",
      title: "Run search grounding",
      instructions: "Gather verified references",
      assignedAgent: "RESEARCH",
      assignmentRationale: "Search grounding capability",
      intendedAction: "Execute Google Search tool",
      dependsOn: [],
      status: "AWAITING_APPROVAL",
      retryCount: 0,
      requiresApproval: true,
      approvalId: "a_1",
      executionDurationMs: 0,
      orderIndex: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/approvals/a_1`).set({
      userId: ALICE_UID,
      missionId: "m_1",
      subtaskId: "s_1",
      agentRole: "RESEARCH",
      toolName: "google_search",
      actionPreview: "Search grounded sources for market trends",
      riskLevel: "MEDIUM",
      status: "PENDING",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Attempt to bypass approval gate and mark subtask COMPLETED while approval is still PENDING
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/subtasks/s_1`).update({
      status: "COMPLETED",
      decisionSummary: "Bypassed gate",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Approve the request
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/approvals/a_1`).update({
      status: "APPROVED",
      reviewerNote: "Cleared by operator",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Approval cannot be mutated again once decided (terminal state locking)
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/approvals/a_1`).update({
      status: "REJECTED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Now subtask completion succeeds because approval a_1 is APPROVED
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_1/subtasks/s_1`).update({
      status: "COMPLETED",
      decisionSummary: "Completed with verified sources",
      sources: ["Example Source | https://example.com"],
      executionDurationMs: 1240,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Rejects ghost fields, @DocumentId 'id' leakage, tampered future timestamps, and immutable log edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const future = new Date(Date.now() + 60000);

  // Reject @DocumentId 'id' inside payload
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}`).set({
      id: ALICE_UID,
      userId: ALICE_UID,
      displayName: "Operator",
      approvalPolicy: "BALANCED",
      reducedMotion: false,
      crtScanlines: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}`).set({
      userId: ALICE_UID,
      displayName: "Operator",
      approvalPolicy: "BALANCED",
      reducedMotion: false,
      crtScanlines: true,
      createdAt: future,
      updatedAt: future,
    })
  );

  // Valid OperatorProfile creation
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}`).set({
      userId: ALICE_UID,
      displayName: "Operator",
      approvalPolicy: "BALANCED",
      reducedMotion: false,
      crtScanlines: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Immutable auditLogs & telemetryEvents & experimentRuns
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/auditLogs/log_1`).set({
      userId: ALICE_UID,
      actor: "OPERATOR",
      action: "SESSION_INIT",
      detail: "Operator authenticated",
      severity: "INFO",
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/auditLogs/log_1`).update({
      detail: "Tampered",
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/auditLogs/log_1`).delete()
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/experimentRuns/exp_1`).set({
      userId: ALICE_UID,
      taskPrompt: "Compare architecture options",
      condition: "HAI_PLATFORM",
      completionTimeMs: 8400,
      completed: true,
      interventionCount: 1,
      errorCount: 0,
      recoveryCount: 0,
      effectivenessScore: 6,
      effortScore: 2,
      trustScore: 7,
      transparencyScore: 7,
      controlScore: 7,
      recoveryScore: 6,
      collaborationScore: 7,
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/experimentRuns/exp_1`).delete()
  );
});

test("Collaborative artifacts and append-only revision snapshots enforce ownership and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_art`).set({
      userId: ALICE_UID,
      objective: "Draft design doc",
      approvalPolicy: "BALANCED",
      status: "RUNNING",
      idempotencyKey: "idem_art",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_art/artifacts/art_1`).set({
      userId: ALICE_UID,
      missionId: "m_art",
      title: "Execution Plan",
      artifactType: "PLAN",
      content: "Initial plan v1",
      lastEditedBy: "PLANNER",
      version: 1,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb
      .doc(`users/${ALICE_UID}/missions/m_art/artifacts/art_1/revisions/rev_1`)
      .set({
        userId: ALICE_UID,
        artifactId: "art_1",
        version: 1,
        previousContent: "Initial plan v1",
        editedBy: "OPERATOR",
        createdAt: new Date(Date.now() - 2000),
      })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/missions/m_art/artifacts/art_1`).update({
      content: "Human-edited plan v2",
      lastEditedBy: "OPERATOR",
      version: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Revisions are append-only
  await assertFails(
    aliceDb
      .doc(`users/${ALICE_UID}/missions/m_art/artifacts/art_1/revisions/rev_1`)
      .delete()
  );
});
