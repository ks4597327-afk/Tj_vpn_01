import assert from 'node:assert/strict';
import test from 'node:test';
import { createApp } from '../dist/app.js';
import { loadEnv } from '../dist/config/env.js';
import { InMemoryControlPlaneStore } from '../dist/testing/inMemoryControlPlane.js';

function createTestEnv(overrides = {}) {
  const base = loadEnv();
  return {
    ...base,
    FIREBASE_PROJECT_ID: 'gen-lang-client-0750109919',
    FIRESTORE_DATABASE_ID: 'ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8',
    allowedOrigins: ['http://localhost:5173'],
    ...overrides,
  };
}

async function withTestServer(env, store, fn) {
  const app = createApp(env, store);
  const server = await new Promise((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  try {
    const address = server.address();
    await fn(`http://127.0.0.1:${address.port}`);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

test('loadEnv validates defaults, CORS origins, and rejects invalid PORT', () => {
  const prevPort = process.env.PORT;
  const prevOrigins = process.env.CORS_ALLOWED_ORIGINS;
  delete process.env.PORT;
  process.env.CORS_ALLOWED_ORIGINS = 'http://localhost:5173, https://admin.tjvpn.example';

  const env = loadEnv();
  assert.equal(env.PORT, 8080);
  assert.deepEqual(env.allowedOrigins, ['http://localhost:5173', 'https://admin.tjvpn.example']);

  process.env.PORT = '99999';
  assert.throws(() => loadEnv());

  if (prevPort !== undefined) process.env.PORT = prevPort;
  else delete process.env.PORT;
  if (prevOrigins !== undefined) process.env.CORS_ALLOWED_ORIGINS = prevOrigins;
  else delete process.env.CORS_ALLOWED_ORIGINS;
});

test('Healthz, CORS rejection, and honest empty catalogue behavior', async () => {
  const store = new InMemoryControlPlaneStore();
  await withTestServer(createTestEnv(), store, async (baseUrl) => {
    const healthRes = await fetch(`${baseUrl}/healthz`, {
      headers: { Origin: 'http://localhost:5173' },
    });
    assert.equal(healthRes.status, 200);
    assert.equal(healthRes.headers.get('access-control-allow-origin'), 'http://localhost:5173');
    assert.equal(healthRes.headers.get('x-content-type-options'), 'nosniff');
    assert.ok(healthRes.headers.get('ratelimit-limit'));
    const healthJson = await healthRes.json();
    assert.equal(healthJson.milestone, 3);
    assert.equal(healthJson.firebaseConfigured, true);

    const corsRes = await fetch(`${baseUrl}/healthz`, {
      headers: { Origin: 'https://evil.example' },
    });
    assert.equal(corsRes.status, 403);

    // Honest empty server & country catalogue when no infrastructure is registered
    const countriesRes = await fetch(`${baseUrl}/api/v1/countries`);
    assert.equal(countriesRes.status, 200);
    const countriesJson = await countriesRes.json();
    assert.deepEqual(countriesJson.items, []);

    const serversRes = await fetch(`${baseUrl}/api/v1/servers`);
    assert.equal(serversRes.status, 200);
    const serversJson = await serversRes.json();
    assert.deepEqual(serversJson.items, []);
  });
});

test('Token verification rejects missing, invalid, expired, and revoked Firebase ID tokens', async () => {
  const store = new InMemoryControlPlaneStore();
  store.registerToken('expired-tok', 'EXPIRED');
  store.registerToken('revoked-tok', 'REVOKED');

  await withTestServer(createTestEnv(), store, async (baseUrl) => {
    const unauth = await fetch(`${baseUrl}/api/v1/users/me`);
    assert.equal(unauth.status, 401);

    const invalid = await fetch(`${baseUrl}/api/v1/users/me`, {
      headers: { Authorization: 'Bearer unknown-token' },
    });
    assert.equal(invalid.status, 401);
    assert.equal((await invalid.json()).error, 'TOKEN_INVALID');

    const expired = await fetch(`${baseUrl}/api/v1/users/me`, {
      headers: { Authorization: 'Bearer expired-tok' },
    });
    assert.equal(expired.status, 401);
    assert.equal((await expired.json()).error, 'TOKEN_EXPIRED');

    const revoked = await fetch(`${baseUrl}/api/v1/users/me`, {
      headers: { Authorization: 'Bearer revoked-tok' },
    });
    assert.equal(revoked.status, 401);
    assert.equal((await revoked.json()).error, 'TOKEN_REVOKED');
  });
});

test('Session sync, guest->permanent UID conversion, input validation, and user data/device isolation', async () => {
  const store = new InMemoryControlPlaneStore();
  store.registerToken('guest-alice', {
    uid: 'uid_alice',
    email: null,
    emailVerified: false,
    name: null,
    picture: null,
    signInProvider: 'anonymous',
    isAnonymous: true,
    isAdminClaim: false,
  });
  store.registerToken('google-alice', {
    uid: 'uid_alice',
    email: 'alice@example.com',
    emailVerified: true,
    name: 'Alice',
    picture: 'https://example.com/alice.png',
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: false,
  });
  store.registerToken('bob-tok', {
    uid: 'uid_bob',
    email: 'bob@example.com',
    emailVerified: true,
    name: 'Bob',
    picture: null,
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: false,
  });

  await withTestServer(createTestEnv(), store, async (baseUrl) => {
    // 1. Guest session creation
    const guestRes = await fetch(`${baseUrl}/api/v1/auth/session`, {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({}),
    });
    assert.equal(guestRes.status, 200);
    const guestJson = await guestRes.json();
    assert.equal(guestJson.profile.accountType, 'guest');

    // Guest device limit = 1
    const d1 = await fetch(`${baseUrl}/api/v1/devices`, {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'dev_1', deviceName: 'Pixel 8', platform: 'android' }),
    });
    assert.equal(d1.status, 201);

    const d2 = await fetch(`${baseUrl}/api/v1/devices`, {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'dev_2', deviceName: 'Pixel 9', platform: 'android' }),
    });
    assert.equal(d2.status, 403);
    assert.equal((await d2.json()).error, 'DEVICE_LIMIT_REACHED');

    // 2. Guest converts to Google preserving UID & existing device!
    const upgradeRes = await fetch(`${baseUrl}/api/v1/auth/session`, {
      method: 'POST',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'AliceSecure' }),
    });
    assert.equal(upgradeRes.status, 200);
    const upgradeJson = await upgradeRes.json();
    assert.equal(upgradeJson.upgradedFromGuest, true);
    assert.equal(upgradeJson.profile.uid, 'uid_alice');
    assert.equal(upgradeJson.profile.accountType, 'free');

    // Reject privilege escalation or XSS javascript: photoURL via strict Zod schema
    const tamperRes = await fetch(`${baseUrl}/api/v1/users/me`, {
      method: 'PATCH',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ accountType: 'premium' }),
    });
    assert.equal(tamperRes.status, 400);

    const xssRes = await fetch(`${baseUrl}/api/v1/users/me`, {
      method: 'PATCH',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ photoURL: 'javascript:alert(1)' }),
    });
    assert.equal(xssRes.status, 400);

    // 3. Bob cannot delete Alice's device
    const crossDelete = await fetch(`${baseUrl}/api/v1/devices/dev_1`, {
      method: 'DELETE',
      headers: { Authorization: 'Bearer bob-tok' },
    });
    assert.equal(crossDelete.status, 404);

    // Alice still owns dev_1 after guest->free upgrade
    const aliceDevices = await fetch(`${baseUrl}/api/v1/devices`, {
      headers: { Authorization: 'Bearer google-alice' },
    });
    assert.equal((await aliceDevices.json()).items.length, 1);
  });
});

test('Admin RBAC, audit logging, server catalogue filtering & pagination, and rate limiting', async () => {
  const store = new InMemoryControlPlaneStore();
  store.registerToken('user-tok', {
    uid: 'uid_user',
    email: 'user@example.com',
    emailVerified: true,
    name: 'Normal User',
    picture: null,
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: false,
  });
  store.registerToken('admin-tok', {
    uid: 'uid_admin',
    email: 'admin@example.com',
    emailVerified: true,
    name: 'TOR JANAN',
    picture: null,
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: true,
  });

  await withTestServer(createTestEnv({ RATE_LIMIT_MAX_PER_MIN: 50 }), store, async (baseUrl) => {
    // Ordinary user blocked from admin routes
    const denied = await fetch(`${baseUrl}/api/v1/admin/overview`, {
      headers: { Authorization: 'Bearer user-tok' },
    });
    assert.equal(denied.status, 403);
    assert.equal((await denied.json()).error, 'ADMIN_REQUIRED');

    // Admin adds country + healthy/offline servers
    const cRes = await fetch(`${baseUrl}/api/v1/admin/countries`, {
      method: 'POST',
      headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        countryId: 'de',
        name: 'Germany',
        code: 'DE',
        continent: 'Europe',
        flag: 'DE',
        enabled: true,
      }),
    });
    assert.equal(cRes.status, 201);

    // Unprovisioned servers cannot be registered or marked HEALTHY without WireGuard probe verification
    const prematureCreate = await fetch(`${baseUrl}/api/v1/admin/servers`, {
      method: 'POST',
      headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        serverId: 'de-fra-01',
        countryId: 'de',
        countryName: 'Germany',
        city: 'Frankfurt',
        publicEndpoint: 'de-fra-01.vpn.example.net:51820',
        protocol: 'WIREGUARD',
        status: 'HEALTHY',
        accessTier: 'FREE',
      }),
    });
    assert.equal(prematureCreate.status, 409);
    assert.equal((await prematureCreate.json()).error, 'WIREGUARD_VERIFICATION_REQUIRED');

    for (const [id, city, status, tier] of [
      ['de-fra-01', 'Frankfurt', 'OFFLINE', 'FREE'],
      ['de-muc-02', 'Munich', 'MAINTENANCE', 'PREMIUM'],
      ['de-ber-03', 'Berlin', 'OFFLINE', 'FREE'],
    ]) {
      const sRes = await fetch(`${baseUrl}/api/v1/admin/servers`, {
        method: 'POST',
        headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
        body: JSON.stringify({
          serverId: id,
          countryId: 'de',
          countryName: 'Germany',
          city,
          publicEndpoint: `${id}.vpn.example.net:51820`,
          protocol: 'WIREGUARD',
          status,
          accessTier: tier,
        }),
      });
      assert.equal(sRes.status, 201);
    }

    // Attempting to flip an unverified OFFLINE server to HEALTHY is blocked
    const prematurePatch = await fetch(`${baseUrl}/api/v1/admin/servers/de-fra-01`, {
      method: 'PATCH',
      headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
      body: JSON.stringify({ status: 'HEALTHY' }),
    });
    assert.equal(prematurePatch.status, 409);
    assert.equal((await prematurePatch.json()).error, 'WIREGUARD_VERIFICATION_REQUIRED');

    // Public catalogue exposes 0 servers while none are probe-verified HEALTHY
    const unverifiedPublic = await fetch(`${baseUrl}/api/v1/servers?continent=Europe`);
    assert.deepEqual((await unverifiedPublic.json()).items, []);

    // Once WireGuard reachability & tunnel checks pass, HEALTHY promotion succeeds
    store.verifiedWireGuardServers.add('de-fra-01');
    store.verifiedWireGuardServers.add('de-muc-02');
    for (const id of ['de-fra-01', 'de-muc-02']) {
      const promoteRes = await fetch(`${baseUrl}/api/v1/admin/servers/${id}`, {
        method: 'PATCH',
        headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
        body: JSON.stringify({ status: 'HEALTHY' }),
      });
      assert.equal(promoteRes.status, 200);
    }

    // Public catalogue only exposes HEALTHY servers and supports pagination
    const page1 = await fetch(`${baseUrl}/api/v1/servers?continent=Europe&page=1&limit=1`);
    const page1Json = await page1.json();
    assert.equal(page1Json.items.length, 1);
    assert.equal(page1Json.pagination.total, 2);
    assert.equal(page1Json.pagination.totalPages, 2);

    // Offline server detail returns 404 publicly
    const offlineDetail = await fetch(`${baseUrl}/api/v1/servers/de-ber-03`);
    assert.equal(offlineDetail.status, 404);

    // Audit log captured admin mutations (1 country + 3 servers + 2 verified promotions = 6)
    const logsRes = await fetch(`${baseUrl}/api/v1/admin/audit-logs`, {
      headers: { Authorization: 'Bearer admin-tok' },
    });
    const logsJson = await logsRes.json();
    assert.equal(logsJson.items.length, 6);
  });

  // Rate limiting enforcement test
  await withTestServer(createTestEnv({ RATE_LIMIT_MAX_PER_MIN: 2 }), store, async (baseUrl) => {
    assert.equal((await fetch(`${baseUrl}/healthz`)).status, 200);
    assert.equal((await fetch(`${baseUrl}/healthz`)).status, 200);
    assert.equal((await fetch(`${baseUrl}/healthz`)).status, 429);
  });
});
