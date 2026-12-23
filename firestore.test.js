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
const ADMIN_EMAIL = "yousefshaheen818@gmail.com";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("settings").doc("platform").get());
  await assertFails(db.collection("leaderboard").get());
});

test("User profile isolation and anti-privilege escalation", async () => {
  const now = new Date(Date.now() - 2000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();

  // Normal user can create own USER profile
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set({
    userId: ALICE_UID,
    email: "alice@example.com",
    displayName: "Alice",
    role: "USER",
    groupIds: [],
    chatCount: 0,
    lastSeenAt: now,
    createdAt: now,
    updatedAt: now,
  }));

  // Normal user CANNOT self-assign ADMIN role
  await assertFails(bobDb.collection("users").doc(BOB_UID).set({
    userId: BOB_UID,
    email: "bob@example.com",
    displayName: "Bob",
    role: "ADMIN",
    groupIds: [],
    chatCount: 0,
    lastSeenAt: now,
    createdAt: now,
    updatedAt: now,
  }));

  // Cross-user PII read & user listing denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  // Cannot escalate own role via update
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({
    role: "ADMIN",
    updatedAt: new Date(Date.now() - 1000),
  }));
});

test("Spoofed unverified admin email is rejected", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  await assertFails(spoofDb.collection("users").get());
});

test("Verified bootstrap admin can list users and update platform settings", async () => {
  const now = new Date(Date.now() - 2000);
  const adminDb = testEnv.authenticatedContext("admin_uid", { email: ADMIN_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collection("settings").doc("platform").set({
    enableSignUps: true,
    defaultUserRole: "USER",
    enableApiKeys: true,
    communityIntegration: true,
    bannerEnabled: true,
    bannerText: "Welcome to Glock Yousivar",
    bannerSeverity: "INFO",
    updatedAt: now,
  }));
});

test("Chat sessions and messages enforce owner isolation and reject @DocumentId field", async () => {
  const now = new Date(Date.now() - 2000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").set({
    userId: ALICE_UID,
    title: "Architecture Discussion",
    modelId: "gemini-4-hydrogen",
    pinned: false,
    archived: false,
    messageCount: 0,
    createdAt: now,
    updatedAt: now,
  }));

  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_2").set({
    id: "chat_2",
    userId: ALICE_UID,
    title: "Invalid ID key",
    modelId: "gemini-4-hydrogen",
    pinned: false,
    archived: false,
    messageCount: 0,
    createdAt: now,
    updatedAt: now,
  }));

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").collection("messages").doc("msg_1").set({
    userId: ALICE_UID,
    role: "user",
    content: "Hello Glock Yousivar",
    modelId: "gemini-4-hydrogen",
    hasImage: false,
    rating: 0,
    latencyMs: 0,
    createdAt: now,
  }));
});
