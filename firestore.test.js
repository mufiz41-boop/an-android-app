const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_runner_1";
const BOB_UID = "bob_runner_2";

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

function buildValidProfile(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    displayName: "Andi Runner",
    dailyStepGoal: 8000,
    weightKg: 65.5,
    batterySaverDefault: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildValidRun(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    title: "Lari Pagi Senayan",
    distanceMeters: 5240.5,
    durationSeconds: 1860,
    steps: 6420,
    calories: 342,
    avgPaceSecPerKm: 355,
    elevationGainMeters: 42.0,
    trackingMode: "BATTERY_SAVER",
    batteryUsedPercent: 3,
    routePoints: [
      { lat: -6.218, lng: 106.802, altitude: 12.0, speedMps: 2.8, elapsedSec: 0 },
      { lat: -6.219, lng: 106.804, altitude: 14.5, speedMps: 2.9, elapsedSec: 120 },
    ],
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildValidDailyStat(uid, dateKey = "2026-12-04", ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    dateKey,
    totalSteps: 8450,
    totalDistanceMeters: 6200.0,
    totalDurationSeconds: 2400,
    totalCalories: 410,
    runCount: 2,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated access is denied across all StepSix collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(buildValidProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("runs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("daily_stats").get());
});

test("UserProfile: owner can create and update allowed fields; shadow fields and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(buildValidProfile(ALICE_UID))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyStepGoal: 10000,
      batterySaverDefault: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject cross-user read/write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));
});

test("RunSession: owner create, list, title rename, and delete succeed; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Empty list query succeeds on user-scoped subcollection
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").orderBy("createdAt", "desc").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_1").set(buildValidRun(ALICE_UID))
  );

  // Partial title update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_1").update({
      title: "Lari Sore Santai",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId `id` field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_2").set({
      ...buildValidRun(ALICE_UID),
      id: "run_2",
    })
  );

  // Reject invalid trackingMode enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_3").set({
      ...buildValidRun(ALICE_UID),
      trackingMode: "TURBO",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_4").set(
      buildValidRun(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Reject cross-user list/get/delete
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("runs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_1").delete());

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("runs").doc("run_1").delete()
  );
});

test("DailyStat: owner create, update, and list succeed; invalid dateKey or cross-user fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("daily_stats").doc("2026-12-04")
      .set(buildValidDailyStat(ALICE_UID, "2026-12-04"))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("daily_stats").doc("2026-12-04")
      .update({
        totalSteps: 9200,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("daily_stats").get()
  );

  // Reject mismatched dateKey
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("daily_stats").doc("2026-12-05")
      .set(buildValidDailyStat(ALICE_UID, "2026-12-04"))
  );

  // Reject cross-user access
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("daily_stats").get()
  );
});
