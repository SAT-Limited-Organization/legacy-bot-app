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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDeploymentPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "Legacy-MD Primary",
    platform: "RENDER",
    endpointUrl: "https://legacy-md.onrender.com",
    ownerNumber: "263770000000",
    prefix: ".",
    botMode: "public",
    sessionConnectorMode: "BOTH",
    sessionId: "Legacy-MD~eyJub2lzZUtleSI6InRlc3QifQ==",
    credentialsJson: "{\"noiseKey\":\"test\"}",
    autoRead: false,
    autoStatusView: true,
    alwaysOnline: true,
    antiDelete: false,
    databaseUrl: "",
    connectionStatus: "OFFLINE",
    lastLatencyMs: 0,
    lastPingMessage: "Not tested yet",
    notes: "Primary Render node",
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Unauthenticated user cannot list or write deployments", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("deployments").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("deployments").doc("dep_1").set(validDeploymentPayload(ALICE_UID))
  );
});

test("Owner can create, list, update config, bind session connectors, update telemetry, and delete deployment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("deployments");

  // List even when empty succeeds
  await assertSucceeds(colRef.get());

  // Create valid deployment
  await assertSucceeds(colRef.doc("dep_1").set(validDeploymentPayload(ALICE_UID)));

  // Action 1: Config edit
  await assertSucceeds(
    colRef.doc("dep_1").update({
      name: "Legacy-MD Koyeb",
      platform: "KOYEB",
      prefix: "!",
      sessionConnectorMode: "CREDS_FILE",
      updatedAt: new Date(Date.now() - 1200),
    })
  );

  // Action 2: Connector telemetry update
  await assertSucceeds(
    colRef.doc("dep_1").update({
      connectionStatus: "CONNECTED",
      lastLatencyMs: 142,
      lastPingMessage: "HTTP 200 OK",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Action 3: Session connector bind (defused Base64 + creds.json)
  await assertSucceeds(
    colRef.doc("dep_1").update({
      sessionConnectorMode: "BOTH",
      sessionId: "Legacy-MD~eyJtZSI6eyJpZCI6IjI2Mzc3MDAwMDAwMEBzLndoYXRzYXBwLm5ldCJ9fQ==",
      credentialsJson: "{\"me\":{\"id\":\"263770000000@s.whatsapp.net\"}}",
      connectionStatus: "PAIRING",
      lastPingMessage: "Dual session connectors armed",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertSucceeds(colRef.doc("dep_1").delete());
});

test("Cross-user access is denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("deployments").doc("bob_dep").set(validDeploymentPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("deployments").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("deployments").doc("bob_dep").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("deployments").doc("bob_dep").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Validation rejects ghost fields, invalid platform/connectorMode, future timestamps, and immutable createdAt changes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("deployments");

  // Extra @DocumentId 'id' field rejected
  await assertFails(colRef.doc("dep_bad_id").set(validDeploymentPayload(ALICE_UID, { id: "dep_bad_id" })));

  // Invalid platform rejected
  await assertFails(colRef.doc("dep_bad_plat").set(validDeploymentPayload(ALICE_UID, { platform: "INVALID" })));

  // Invalid sessionConnectorMode rejected
  await assertFails(colRef.doc("dep_bad_mode").set(validDeploymentPayload(ALICE_UID, { sessionConnectorMode: "UNKNOWN" })));

  // Future timestamp rejected
  await assertFails(
    colRef.doc("dep_future").set(validDeploymentPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Valid create, then try mutating createdAt
  await assertSucceeds(colRef.doc("dep_imm").set(validDeploymentPayload(ALICE_UID)));
  await assertFails(
    colRef.doc("dep_imm").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
