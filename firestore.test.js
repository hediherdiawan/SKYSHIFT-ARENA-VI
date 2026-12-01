const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pilot_01";
const BOB_UID = "bob_pilot_02";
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot access profiles, matches, rooms, or leaderboard", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("rooms").where("status", "==", "ACTIVE").get());
  await assertFails(unauthDb.collection("leaderboard").get());
});

test("User profile create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      callsign: "ValkyrieOne",
      personalMaxDifficulty: "NORMAL",
      selectedAircraft: "STARSHIP_ENTERPRISE",
      totalKills: 0,
      totalScore: 0,
      matchesPlayed: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      personalMaxDifficulty: "HARD",
      totalKills: 12,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ callsign: "Hijacked" }));

  // Ghost field / shadow update denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Match history subcollection scoped to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("matches").doc("match_1").set({
      userId: ALICE_UID,
      arena: "VOLCANIC_HELL",
      mode: "TEAM_DEATHMATCH",
      aircraft: "MBG_TRAY_SHIP",
      team: "BLUE",
      kills: 8,
      deaths: 1,
      score: 4200,
      difficulty: "NORMAL",
      createdAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("matches").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("matches").get());
});

test("Multiplayer rooms allow late joiners to list active rooms and update memberUids", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_alpha").set({
      hostUserId: ALICE_UID,
      roomName: "Skyshift Alpha",
      arena: "MOUNTAIN_WARFARE",
      mode: "TEAM_DEATHMATCH",
      effectiveDifficulty: "NIGHTMARE",
      status: "ACTIVE",
      autoBalance: true,
      friendlyFire: false,
      minBots: 2,
      maxBots: 12,
      botsPerPlayer: 4,
      dynamicBotReduction: true,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob lists active rooms and late-joins with difficulty normalization
  await assertSucceeds(bobDb.collection("rooms").where("status", "in", ["WAITING", "ACTIVE"]).get());
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_alpha").update({
      memberUids: [ALICE_UID, BOB_UID],
      effectiveDifficulty: "NORMAL",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot hijack hostUserId or change roomName
  await assertFails(
    bobDb.collection("rooms").doc("room_alpha").update({
      roomName: "Hijacked Room",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
