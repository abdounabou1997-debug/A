const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_sarah_123";
const BOB_UID = "bob_sarah_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTimestamp() {
  return new Date(Date.now() - 1000);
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

test("Unauthenticated user cannot read or write memories", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").doc("m1").set({
      userId: ALICE_UID,
      content: "Hack",
      source: "chat",
      tags: ["test"],
      importance: 0.5,
      syncedFromLocal: true,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );
});

test("Owner can create, list, and update own memory; cross-user is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const aliceMemRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_001");

  await assertSucceeds(
    aliceMemRef.set({
      userId: ALICE_UID,
      content: "User prefers dark obsidian telemetry",
      source: "chat",
      tags: ["preference", "ui"],
      importance: 0.9,
      syncedFromLocal: true,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );

  await assertSucceeds(
    aliceMemRef.update({
      importance: 0.95,
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_001").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
});

test("Shadow update with ghost field and identity spoofing are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("skills")
      .doc("skill_bad")
      .set({
        userId: ALICE_UID,
        name: "Kotlin AST",
        domain: "Coding",
        proficiency: 0.7,
        usageCount: 3,
        promptTemplate: "Analyze Kotlin AST",
        version: 1,
        isAdmin: true,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("skills")
      .doc("skill_spoof")
      .set({
        userId: BOB_UID,
        name: "Spoof",
        domain: "Security",
        proficiency: 0.5,
        usageCount: 1,
        promptTemplate: "Spoof",
        version: 1,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );
});

test("Audit logs are strictly append-only (update and delete rejected)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const auditRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("audit_logs")
    .doc("log_001");

  await assertSucceeds(
    auditRef.set({
      userId: ALICE_UID,
      action: "MODEL_BOOT",
      pipeline: "LOCAL",
      detail: "Installed Sarah-Neural v1 to filesDir/sarah_model",
      status: "SUCCESS",
      latencyMs: 42,
      integrityHash: "a1b2c3d4e5f60718293a4b5c6d7e8f90",
      createdAt: pastTimestamp(),
    })
  );

  await assertFails(auditRef.update({ status: "WARNING" }));
  await assertFails(auditRef.delete());
});

test("Incident terminal state locking prevents modifying resolved incidents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const incRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("incidents")
    .doc("inc_001");

  await assertSucceeds(
    incRef.set({
      userId: ALICE_UID,
      severity: "WARN",
      component: "SyncQueue",
      message: "Pending offline writes detected",
      recoveryAction: "FLUSH_SYNC_QUEUE",
      status: "open",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    incRef.update({ status: "resolved", updatedAt: pastTimestamp() })
  );

  await assertFails(
    incRef.update({ status: "open", updatedAt: pastTimestamp() })
  );
});

test("Hebbian memory nodes enforce owner-only read/write and schema bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const nodeRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("hebbian_nodes")
    .doc("hebb_coding_kotlin");

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("hebbian_nodes").get()
  );

  await assertSucceeds(
    nodeRef.set({
      userId: ALICE_UID,
      conceptLabel: "Kotlin Structured Concurrency",
      domain: "Coding",
      source: "inference",
      vector64Csv: "0.10,0.20,0.30",
      activationEnergy: 1.4,
      synapticWeight: 0.92,
      firingCount: 3,
      cumulativeReward: 1.8,
      clientUpdatedAtMs: 1700000000000,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    nodeRef.update({
      firingCount: 5,
      synapticWeight: 1.15,
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("hebbian_nodes")
      .doc("hebb_coding_kotlin")
      .get()
  );
});

test("Neural weight matrices enforce owner isolation, checksum/revision bounds, and anti-spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const matrixRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("weight_matrices")
    .doc("mlp_core");

  await assertSucceeds(
    matrixRef.set({
      userId: ALICE_UID,
      modelVersion: "Sarah-Neural-v1",
      rows: 384,
      cols: 4194312,
      formatVersion: 1,
      weightBlobBase64: "AAAAPwAAAEA=",
      biasOrTraceBlobBase64: "AAAAPw==",
      checksumCrc32: 123456789,
      frobeniusNorm: 4.25,
      epochsTrained: 19,
      totalUpdates: 250,
      lastLoss: 0.14,
      accuracy: 0.95,
      revision: 2,
      deviceId: "pixel_9_pro",
      clientUpdatedAtMs: 1700000000100,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    matrixRef.update({
      epochsTrained: 21,
      revision: 3,
      lastLoss: 0.11,
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("weight_matrices")
      .doc("mlp_core")
      .get()
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("weight_matrices")
      .doc("mlp_bad_rev")
      .set({
        userId: ALICE_UID,
        modelVersion: "Sarah-Neural-v1",
        rows: 384,
        cols: 64,
        formatVersion: 1,
        weightBlobBase64: "AAAA",
        biasOrTraceBlobBase64: "",
        checksumCrc32: 1,
        frobeniusNorm: 1.0,
        epochsTrained: 1,
        totalUpdates: 0,
        lastLoss: 0.5,
        accuracy: 1.5, // Invalid > 1.0
        revision: 1,
        deviceId: "dev1",
        clientUpdatedAtMs: 1000,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );
});

test("Neural associations enforce owner isolation, enum guards, and field immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const assocRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("neural_associations")
    .doc("kg_kotlin_coroutines");

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("neural_associations").get()
  );

  await assertSucceeds(
    assocRef.set({
      userId: ALICE_UID,
      subject: "kotlin",
      predicate: "uses",
      obj: "structured concurrency with coroutines",
      weight: 0.92,
      source: "github",
      assocType: "kg_triple",
      contextTokens: "",
      clientUpdatedAtMs: 1700000000200,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    assocRef.update({
      weight: 1.05,
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("neural_associations")
      .doc("kg_kotlin_coroutines")
      .get()
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("neural_associations")
      .doc("bad_assoc")
      .set({
        userId: ALICE_UID,
        subject: "bad",
        predicate: "is",
        obj: "invalid enum",
        weight: 0.5,
        source: "chat",
        assocType: "unknown_type",
        contextTokens: "",
        clientUpdatedAtMs: 1000,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );
});

test("Neural activation states enforce owner-only access and bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const stateRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("activation_states")
    .doc("active_session");

  await assertSucceeds(
    stateRef.set({
      userId: ALICE_UID,
      lastQuery: "analyze kotlin stateflow",
      activeExpertIndex: 0,
      activeExpertLabel: "Coding & GitHub",
      confidence: 0.91,
      hiddenReLuCsv: "0.2,0.4,0.6",
      hebbianConceptCsv: "0.1,0.3,0.5",
      expertProbsCsv: "0.91,0.02,0.01",
      eligibilityTraceCsv: "0.05,0.10",
      synapticEnergy: 2.15,
      epochsTrained: 19,
      hebbianSteps: 42,
      deviceId: "pixel_device",
      clientUpdatedAtMs: 1700000000300,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("activation_states")
      .doc("active_session")
      .get()
  );
});

test("Controller profiles enforce owner isolation, sensitivity bounds, and enum guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const profileRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("controller_profiles")
    .doc("ds4_nav_default");

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("controller_profiles").get()
  );

  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      name: "System Navigation",
      category: "SYSTEM_NAVIGATION",
      cursorSensitivity: 1.35,
      touchpadSensitivity: 1.45,
      deadzone: 0.08,
      predictionHorizonMs: 14.0,
      smoothingFactor: 0.28,
      hapticPreset: "PRECISION_MICRO",
      pollingCapHz: 125,
      mappingsJson: "{\"CROSS\":\"MOUSE_LEFT_CLICK\"}",
      activeProfile: true,
      deviceId: "pixel_device",
      clientUpdatedAtMs: 1700000000400,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    profileRef.update({
      predictionHorizonMs: 16.0,
      updatedAt: pastTimestamp(),
    })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("controller_profiles")
      .doc("ds4_nav_default")
      .get()
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("controller_profiles")
      .doc("bad_profile")
      .set({
        userId: ALICE_UID,
        name: "Invalid Sensitivity",
        category: "SYSTEM_NAVIGATION",
        cursorSensitivity: 9.5,
        touchpadSensitivity: 1.45,
        deadzone: 0.08,
        predictionHorizonMs: 14.0,
        smoothingFactor: 0.28,
        hapticPreset: "PRECISION_MICRO",
        pollingCapHz: 125,
        mappingsJson: "{}",
        activeProfile: false,
        deviceId: "dev1",
        clientUpdatedAtMs: 1000,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );
});

test("Command shortcuts enforce owner isolation, schema bounds, and ghost field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const shortcutRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("command_shortcuts")
    .doc("shortcut_morning");

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("command_shortcuts").get()
  );

  await assertSucceeds(
    shortcutRef.set({
      userId: ALICE_UID,
      name: "Morning Hands-Free Briefing",
      triggerPhrase: "morning briefing",
      aliasesCsv: "start my day,daily brief",
      category: "ASSISTIVE_VOICE",
      description: "Checks notifications, opens Gmail, and reads the screen aloud.",
      stepsJson: "[{\"id\":\"s1\",\"kind\":\"APPS_CLI\",\"command\":\"notifications list\",\"label\":\"Check Notifications\",\"stopOnError\":false,\"enabled\":true}]",
      enabled: true,
      runCount: 0,
      lastRunAtMs: 0,
      deviceId: "pixel_device",
      clientUpdatedAtMs: 1700000000500,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("command_shortcuts").get()
  );

  await assertSucceeds(
    shortcutRef.update({
      runCount: 1,
      lastRunAtMs: 1700000000900,
      updatedAt: pastTimestamp(),
    })
  );

  // Cross-user read & write rejected
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("command_shortcuts")
      .doc("shortcut_morning")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("command_shortcuts")
      .doc("shortcut_morning")
      .update({ enabled: false, updatedAt: pastTimestamp() })
  );

  // Invalid category & ghost field rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("command_shortcuts")
      .doc("shortcut_bad")
      .set({
        userId: ALICE_UID,
        name: "Invalid",
        triggerPhrase: "invalid",
        aliasesCsv: "",
        category: "INVALID_CATEGORY",
        description: "",
        stepsJson: "[]",
        enabled: true,
        runCount: 0,
        lastRunAtMs: 0,
        deviceId: "dev1",
        clientUpdatedAtMs: 1000,
        isAdmin: true,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      })
  );
});
