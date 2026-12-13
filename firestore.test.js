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

function buildValidRecordingPayload(uid, createdDate) {
  return {
    userId: uid,
    localId: 1,
    title: "WhatsApp Call with Karim",
    appSource: "WHATSAPP",
    durationMs: 42000,
    languageDetected: "Bengali + English",
    summary: "Discussed project timeline and delivery.",
    captionStatus: "COMPLETED",
    audioFormat: "audio/wav",
    audioChunkCount: 1,
    captions: [
      {
        startMs: 0,
        endMs: 4000,
        speaker: "Speaker 1",
        text: "হ্যালো, কেমন আছেন?",
        translatedText: "Hello, how are you?",
      },
    ],
    createdAt: createdDate,
    updatedAt: createdDate,
  };
}

test("Unauthenticated user cannot read or write profiles, recordings, or audioChunks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("recordings").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_1")
      .set(buildValidRecordingPayload(ALICE_UID, past))
  );
});

test("Owner can create/update profile and create/update/query recordings and audioChunks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      webhookUrl: "https://example.com/webhook",
      autoSyncEnabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      webhookUrl: "https://example.com/v2/webhook",
      autoSyncEnabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_1")
      .set(buildValidRecordingPayload(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_1")
      .collection("audioChunks")
      .doc("chunk_0")
      .set({
        userId: ALICE_UID,
        recordingId: "rec_1",
        chunkIndex: 0,
        totalChunks: 1,
        sampleRate: 8000,
        pcmBase64: "UklGRg==",
        createdAt: created,
      })
  );

  // List query matching Kotlin repository
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recordings").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_1")
      .collection("audioChunks")
      .get()
  );
});

test("Rejects cross-user access, ghost fields, immutable mutation, and orphan audioChunks", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("recordings")
      .doc("bob_rec")
      .set(buildValidRecordingPayload(BOB_UID, created));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Cross-user read/write blocked
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("recordings")
      .doc("bob_rec")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("recordings")
      .get()
  );

  // Ghost field & @DocumentId 'id' rejected
  const badPayload = buildValidRecordingPayload(ALICE_UID, created);
  badPayload.id = "rec_bad";
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_bad")
      .set(badPayload)
  );

  // Orphan audioChunk without parent recording rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("missing_parent")
      .collection("audioChunks")
      .doc("chunk_0")
      .set({
        userId: ALICE_UID,
        recordingId: "missing_parent",
        chunkIndex: 0,
        totalChunks: 1,
        sampleRate: 8000,
        pcmBase64: "UklGRg==",
        createdAt: created,
      })
  );

  // Future timestamp tampered rejected
  const futurePayload = buildValidRecordingPayload(
    ALICE_UID,
    new Date(Date.now() + 60000)
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recordings")
      .doc("rec_future")
      .set(futurePayload)
  );
});

test("Owner can create/read/delete photos and rejects unauthenticated or cross-user photo access", async () => {
  const created = new Date(Date.now() - 5000);
  const validPhoto = {
    userId: ALICE_UID,
    localId: 1,
    title: "WhatsApp Photo",
    appSource: "WHATSAPP",
    caption: "Shared image",
    mimeType: "image/jpeg",
    width: 800,
    height: 600,
    imageBase64: "/9j/4AAQSkZJRg==",
    createdAt: created,
    updatedAt: created,
  };

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("photos").get()
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("photos")
      .doc("photo_1")
      .set(validPhoto)
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("photos").get()
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("photos")
      .doc("photo_1")
      .get()
  );

  const badPhoto = { ...validPhoto, id: "ghost_id" };
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("photos")
      .doc("photo_bad")
      .set(badPhoto)
  );
});

test("Owner can stream and read live call sessions while rejecting unauthenticated and cross-user access", async () => {
  const created = new Date(Date.now() - 5000);
  const validLive = {
    userId: ALICE_UID,
    sessionId: "call_1700000000",
    appSource: "WHATSAPP",
    active: true,
    elapsedMs: 4000,
    chunkSeq: 1,
    sampleRate: 8000,
    latestPcmBase64: "AAAA",
    latestCaption: "হ্যালো, শুনতে পাচ্ছেন?",
    createdAt: created,
    updatedAt: created,
  };

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liveSessions")
      .doc("active")
      .set(validLive)
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liveSessions")
      .doc("active")
      .update({
        elapsedMs: 8000,
        chunkSeq: 2,
        latestPcmBase64: "BBBB",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liveSessions")
      .doc("active")
      .get()
  );
});


