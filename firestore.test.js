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
const ADMIN_UID = "admin_789";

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

async function seedAdmin() {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("admins").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      active: true,
    });
  });
}

test("Unauthenticated requests are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("countries").where("enabled", "==", true).get());
  await assertFails(unauthDb.collection("servers").where("status", "==", "HEALTHY").get());
  await assertFails(unauthDb.collection("subscriptions").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("audit_logs").get());
});

test("User profile isolation: create free profile, update allowed fields only, deny privilege escalation & cross-user access", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true })
    .firestore();
  const now = new Date(Date.now() - 1000);

  // Valid owner create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      username: "AliceVPN",
      accountType: "free",
      emailVerified: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject self-assignment of premium on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      username: "BobVPN",
      accountType: "premium",
      emailVerified: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject ghost field / role escalation
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      username: "BobVPN",
      accountType: "free",
      emailVerified: true,
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject cross-user read, list, or update
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      username: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner allowed partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "AliceUpdated",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner cannot elevate accountType or mutate createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountType: "premium",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Devices subcollection enforces per-user ownership and blocks cross-user tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc("dev_pixel_9")
      .set({
        deviceId: "dev_pixel_9",
        deviceName: "Pixel 9",
        platform: "android",
        active: true,
        registeredAt: now,
        lastSeenAt: now,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc("dev_pixel_9")
      .delete()
  );
});

test("Subscriptions and admins collections block user self-modification", async () => {
  await seedAdmin();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // User cannot grant themselves admin or premium subscription
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({ uid: ALICE_UID, active: true })
  );
  await assertFails(
    aliceDb.collection("subscriptions").doc(ALICE_UID).set({
      plan: "PREMIUM",
      status: "ACTIVE",
      provider: "ADMIN_GRANT",
      updatedAt: now,
    })
  );

  // Admin can manage subscriptions; owner can read own subscription
  await assertSucceeds(
    adminDb.collection("subscriptions").doc(ALICE_UID).set({
      plan: "FREE",
      status: "ACTIVE",
      provider: "SYSTEM_FREE",
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("subscriptions").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("subscriptions").get());

  // Revoked/inactive admin record is denied admin privileges
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("admins").doc("revoked_admin").set({
      uid: "revoked_admin",
      active: false,
    });
  });
  const revokedAdminDb = testEnv.authenticatedContext("revoked_admin").firestore();
  await assertFails(
    revokedAdminDb.collection("subscriptions").doc(ALICE_UID).set({
      plan: "PREMIUM",
      status: "ACTIVE",
      provider: "ADMIN_GRANT",
      updatedAt: now,
    })
  );
});

test("Countries and servers enforce admin-only writes and aligned filtered reads", async () => {
  await seedAdmin();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Non-admin cannot create countries or servers
  await assertFails(
    aliceDb.collection("countries").doc("de").set({
      name: "Germany",
      code: "DE",
      continent: "Europe",
      flag: "DE",
      enabled: true,
    })
  );

  // Admin creates country and healthy + offline servers
  await assertSucceeds(
    adminDb.collection("countries").doc("de").set({
      name: "Germany",
      code: "DE",
      continent: "Europe",
      flag: "DE",
      enabled: true,
    })
  );
  await assertSucceeds(
    adminDb.collection("servers").doc("de-fra-01").set({
      serverId: "de-fra-01",
      countryId: "de",
      countryName: "Germany",
      city: "Frankfurt",
      publicEndpoint: "vpn-fra.example.net:51820",
      protocol: "WIREGUARD",
      status: "HEALTHY",
      accessTier: "FREE",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("servers").doc("de-ber-02").set({
      serverId: "de-ber-02",
      countryId: "de",
      countryName: "Germany",
      city: "Berlin",
      publicEndpoint: "vpn-ber.example.net:51820",
      protocol: "WIREGUARD",
      status: "OFFLINE",
      accessTier: "PREMIUM",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Client aligned queries succeed; unfiltered queries fail for non-admin
  await assertSucceeds(
    aliceDb.collection("countries").where("enabled", "==", true).get()
  );
  await assertFails(aliceDb.collection("countries").get());

  await assertSucceeds(
    aliceDb.collection("servers").where("status", "==", "HEALTHY").get()
  );
  await assertFails(aliceDb.collection("servers").get());
  await assertFails(aliceDb.collection("servers").doc("de-ber-02").get());
});

test("Guest profile can upgrade to free when non-anonymous token is present, and audit_logs are admin-read only", async () => {
  await seedAdmin();
  const now = new Date(Date.now() - 2000);

  // Anonymous guest creates guest profile
  const anonDb = testEnv
    .authenticatedContext("guest_1", { firebase: { sign_in_provider: "anonymous" } })
    .firestore();

  await assertSucceeds(
    anonDb.collection("users").doc("guest_1").set({
      uid: "guest_1",
      username: "Guest_1",
      accountType: "guest",
      emailVerified: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Anonymous token cannot upgrade guest -> free
  await assertFails(
    anonDb.collection("users").doc("guest_1").update({
      accountType: "free",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Upgraded non-anonymous token (e.g. Google linked) can transition guest -> free (never premium)
  const linkedDb = testEnv
    .authenticatedContext("guest_1", {
      email: "upgraded@example.com",
      email_verified: true,
      firebase: { sign_in_provider: "google.com" },
    })
    .firestore();

  await assertSucceeds(
    linkedDb.collection("users").doc("guest_1").update({
      accountType: "free",
      email: "upgraded@example.com",
      emailVerified: true,
      username: "UpgradedUser",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    linkedDb.collection("users").doc("guest_1").update({
      accountType: "premium",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // audit_logs: admin can read/list, nobody can write via client rules
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  await assertFails(
    adminDb.collection("audit_logs").doc("log_1").set({ action: "spoof" })
  );
  await assertSucceeds(adminDb.collection("audit_logs").get());
  await assertFails(linkedDb.collection("audit_logs").get());
});
