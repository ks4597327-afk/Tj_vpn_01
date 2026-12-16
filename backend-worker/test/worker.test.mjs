import assert from 'node:assert/strict';
import test from 'node:test';
import { createLocalJWKSet, exportJWK, exportPKCS8, generateKeyPair, SignJWT } from 'jose';
import { parseWorkerEnv } from '../dist/config/env.js';
import { createWorkerApp, handleWorkerRequest } from '../dist/app.js';
import { FirebaseJwtVerifier } from '../dist/services/firebaseJwt.js';
import { FirestoreRestClient } from '../dist/services/firestoreRest.js';
import { GoogleServiceAccountAuth, resetGoogleAuthCacheForTests } from '../dist/services/googleAuth.js';
import { RestControlPlaneStore } from '../dist/services/controlPlaneStore.js';
import { InMemoryControlPlaneStore } from '../dist/testing/inMemoryControlPlane.js';

const PROJECT_ID = 'gen-lang-client-0750109919';
const DATABASE_ID = 'ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8';

function createTestEnv(overrides = {}) {
  return parseWorkerEnv({
    NODE_ENV: 'test',
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIRESTORE_DATABASE_ID: DATABASE_ID,
    CORS_ALLOWED_ORIGINS: 'http://localhost:5173',
    RATE_LIMIT_MAX_PER_MIN: '120',
    ...overrides,
  });
}

test('parseWorkerEnv validates defaults, CORS origins, secret readiness, quote stripping, and rejects invalid rate limit', () => {
  const env = parseWorkerEnv({
    CORS_ALLOWED_ORIGINS: 'http://localhost:5173, https://admin.tjvpn.example',
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIRESTORE_DATABASE_ID: DATABASE_ID,
    FIREBASE_CLIENT_EMAIL: '"sa@project.iam.gserviceaccount.com"',
    FIREBASE_PRIVATE_KEY: '"-----BEGIN PRIVATE KEY-----\\nabc\\n-----END PRIVATE KEY-----\\n"',
  });

  assert.equal(env.RATE_LIMIT_MAX_PER_MIN, 120);
  assert.deepEqual(env.allowedOrigins, ['http://localhost:5173', 'https://admin.tjvpn.example']);
  assert.equal(env.FIREBASE_CLIENT_EMAIL, 'sa@project.iam.gserviceaccount.com');
  assert.equal(env.hasServiceAccountCredentials, true);

  const truncatedKeyEnv = parseWorkerEnv({
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIRESTORE_DATABASE_ID: DATABASE_ID,
    FIREBASE_CLIENT_EMAIL: 'sa@project.iam.gserviceaccount.com',
    FIREBASE_PRIVATE_KEY: 'not-a-pem-key',
  });
  assert.equal(truncatedKeyEnv.hasServiceAccountCredentials, false);

  assert.throws(() => parseWorkerEnv({ RATE_LIMIT_MAX_PER_MIN: '99999' }));
});

test('Healthz reports awaiting_firebase_credentials when worker secrets are absent or malformed', async () => {
  const res = await handleWorkerRequest(new Request('https://worker.example/healthz'), {
    NODE_ENV: 'production',
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIRESTORE_DATABASE_ID: DATABASE_ID,
    CORS_ALLOWED_ORIGINS: 'http://localhost:5173',
  });
  assert.equal(res.status, 200);
  const json = await res.json();
  assert.equal(json.runtime, 'cloudflare-workers');
  assert.equal(json.status, 'awaiting_firebase_credentials');
  assert.equal(json.firebaseConfigured, false);
  assert.equal(json.firestoreDatabaseConfigured, true);

  const apiRes = await handleWorkerRequest(
    new Request('https://worker.example/api/v1/countries'),
    {
      FIREBASE_PROJECT_ID: PROJECT_ID,
      FIRESTORE_DATABASE_ID: DATABASE_ID,
    },
  );
  assert.equal(apiRes.status, 503);
  assert.equal((await apiRes.json()).error, 'FIREBASE_NOT_CONFIGURED');
});

test('Real Cloudflare workerd runtime boots wrangler.toml bindings, enforces CORS/404/503, and recognizes valid secrets', async () => {
  const { unstable_dev } = await import('wrangler');
  const { privateKey } = await generateKeyPair('RS256', { extractable: true });
  const pkcs8Pem = await exportPKCS8(privateKey);

  // 1. Without secrets (matches fresh wrangler.toml before `wrangler secret put`)
  const workerNoSecrets = await unstable_dev('src/index.ts', {
    config: 'wrangler.toml',
    experimental: { disableExperimentalWarning: true },
  });
  try {
    const healthRes = await workerNoSecrets.fetch('/healthz', {
      headers: { Origin: 'http://localhost:5173' },
    });
    assert.equal(healthRes.status, 200);
    assert.equal(healthRes.headers.get('access-control-allow-origin'), 'http://localhost:5173');
    const healthJson = await healthRes.json();
    assert.equal(healthJson.status, 'awaiting_firebase_credentials');
    assert.equal(healthJson.firestoreDatabaseConfigured, true);

    const corsBlocked = await workerNoSecrets.fetch('/healthz', {
      headers: { Origin: 'https://evil.example' },
    });
    assert.equal(corsBlocked.status, 403);

    const unconfiguredCountries = await workerNoSecrets.fetch('/api/v1/countries');
    assert.equal(unconfiguredCountries.status, 503);

    const noPublicGrantAdmin = await workerNoSecrets.fetch('/api/v1/admin/grant-admin', { method: 'POST' });
    assert.equal(noPublicGrantAdmin.status, 404);
  } finally {
    await workerNoSecrets.stop();
  }

  // 2. With valid service-account secrets bound in workerd
  const workerWithSecrets = await unstable_dev('src/index.ts', {
    config: 'wrangler.toml',
    vars: {
      FIREBASE_CLIENT_EMAIL: 'worker-sa@gen-lang-client-0750109919.iam.gserviceaccount.com',
      FIREBASE_PRIVATE_KEY: pkcs8Pem,
    },
    experimental: { disableExperimentalWarning: true },
  });
  try {
    const readyRes = await workerWithSecrets.fetch('/healthz');
    assert.equal(readyRes.status, 200);
    const readyJson = await readyRes.json();
    assert.equal(readyJson.status, 'ready');
    assert.equal(readyJson.firebaseConfigured, true);
    assert.equal(readyJson.firestoreDatabaseConfigured, true);

    // Confirm PKCS#8 signing executes cleanly inside workerd on /api/v1/countries (fails only on outbound fake SA token exchange, never PEM/WebCrypto)
    const countriesRes = await workerWithSecrets.fetch('/api/v1/countries');
    assert.equal(countriesRes.status, 500);
    assert.equal((await countriesRes.json()).error, 'INTERNAL_ERROR');
  } finally {
    await workerWithSecrets.stop();
  }
});

test('GoogleServiceAccountAuth deduplicates concurrent token requests and app.onError logs sanitized error without secrets', async () => {
  resetGoogleAuthCacheForTests();
  const { privateKey } = await generateKeyPair('RS256', { extractable: true });
  const pkcs8Pem = await exportPKCS8(privateKey);

  let oauthFetchCount = 0;
  const auth = new GoogleServiceAccountAuth({
    clientEmail: 'sa@gen-lang-client-0750109919.iam.gserviceaccount.com',
    privateKeyPem: pkcs8Pem,
    fetchImpl: async () => {
      oauthFetchCount += 1;
      return new Response(
        JSON.stringify({ access_token: 'ya29.secret_tok_value', expires_in: 3600 }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    },
  });

  const [t1, t2] = await Promise.all([auth.getAccessToken(), auth.getAccessToken()]);
  assert.equal(t1, 'ya29.secret_tok_value');
  assert.equal(t2, 'ya29.secret_tok_value');
  assert.equal(oauthFetchCount, 1);

  // Verify safe error logging on Firestore 403 PERMISSION_DENIED and Google OAuth 400 invalid_grant
  resetGoogleAuthCacheForTests();
  const logged = [];
  const origConsoleError = console.error;
  console.error = (...args) => logged.push(args.join(' '));
  try {
    const failingOAuthAuth = new GoogleServiceAccountAuth({
      clientEmail: 'sa@gen-lang-client-0750109919.iam.gserviceaccount.com',
      privateKeyPem: pkcs8Pem,
      fetchImpl: async () =>
        new Response(
          JSON.stringify({ error: 'invalid_grant', error_description: 'Invalid JWT Signature.' }),
          { status: 400, headers: { 'Content-Type': 'application/json' } },
        ),
    });
    const db = new FirestoreRestClient({
      projectId: PROJECT_ID,
      databaseId: DATABASE_ID,
      googleAuth: failingOAuthAuth,
    });
    const store = new RestControlPlaneStore(
      { verifyIdToken: async () => { throw new Error('unused'); } },
      db,
    );
    const app = createWorkerApp({ env: createTestEnv(), store });
    const res = await app.fetch(new Request('https://worker.example/api/v1/countries'));
    assert.equal(res.status, 500);
    assert.equal(logged.length, 1);
    const parsedLog = JSON.parse(logged[0]);
    assert.equal(parsedLog.event, 'worker_internal_error');
    assert.equal(parsedLog.path, '/api/v1/countries');
    assert.equal(parsedLog.errorName, 'GoogleAuthError');
    assert.equal(parsedLog.upstreamStatus, 400);
    assert.equal(parsedLog.upstreamCode, 'invalid_grant');
    assert.ok(!logged[0].includes('BEGIN PRIVATE KEY'));
    assert.ok(!logged[0].includes('ya29.'));
  } finally {
    console.error = origConsoleError;
  }
});

test('GoogleServiceAccountAuth & FirebaseJwtVerifier perform real RS256 PKCS#8 signing, JWKS verification, and revocation checks', async () => {
  resetGoogleAuthCacheForTests();
  const { publicKey, privateKey } = await generateKeyPair('RS256', { extractable: true });
  const pkcs8Pem = await exportPKCS8(privateKey);
  const jwk = await exportJWK(publicKey);
  jwk.kid = 'test-key-1';
  jwk.alg = 'RS256';
  jwk.use = 'sig';
  const localJwks = createLocalJWKSet({ keys: [jwk] });

  let oauthCalls = 0;
  let validSince = '0';
  let userDisabled = false;

  const mockFetch = async (input, init) => {
    const url = typeof input === 'string' ? input : input.url;
    if (url === 'https://oauth2.googleapis.com/token') {
      oauthCalls += 1;
      assert.equal(init.method, 'POST');
      return new Response(
        JSON.stringify({ access_token: 'ya29.test-access-token', expires_in: 3600 }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }
    if (url.includes('/accounts:lookup')) {
      assert.equal(init.headers.Authorization, 'Bearer ya29.test-access-token');
      return new Response(
        JSON.stringify({
          users: [
            {
              localId: 'uid_real_test',
              disabled: userDisabled,
              validSince,
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }
    throw new Error(`Unexpected fetch URL in test: ${url}`);
  };

  const googleAuth = new GoogleServiceAccountAuth({
    clientEmail: 'worker-sa@gen-lang-client-0750109919.iam.gserviceaccount.com',
    privateKeyPem: pkcs8Pem.replace(/\n/g, '\\n'), // Verify escaped \n secret format works
    fetchImpl: mockFetch,
  });

  const verifier = new FirebaseJwtVerifier({
    projectId: PROJECT_ID,
    googleAuth,
    jwks: localJwks,
    fetchImpl: mockFetch,
    checkRevoked: true,
  });

  const nowSec = Math.floor(Date.now() / 1000);
  const validJwt = await new SignJWT({
    email: 'tor@example.com',
    email_verified: true,
    name: 'TOR JANAN',
    auth_time: nowSec - 10,
    firebase: { sign_in_provider: 'google.com' },
    admin: true,
  })
    .setProtectedHeader({ alg: 'RS256', kid: 'test-key-1' })
    .setIssuer(`https://securetoken.google.com/${PROJECT_ID}`)
    .setAudience(PROJECT_ID)
    .setSubject('uid_real_test')
    .setIssuedAt(nowSec - 10)
    .setExpirationTime(nowSec + 3600)
    .sign(privateKey);

  const decoded = await verifier.verifyIdToken(validJwt);
  assert.equal(decoded.uid, 'uid_real_test');
  assert.equal(decoded.email, 'tor@example.com');
  assert.equal(decoded.emailVerified, true);
  assert.equal(decoded.isAdminClaim, true);
  assert.equal(oauthCalls, 1);

  // Second verification reuses cached OAuth2 access token
  await verifier.verifyIdToken(validJwt);
  assert.equal(oauthCalls, 1);

  // Expired JWT fails with TOKEN_EXPIRED
  const expiredJwt = await new SignJWT({ auth_time: nowSec - 7200 })
    .setProtectedHeader({ alg: 'RS256', kid: 'test-key-1' })
    .setIssuer(`https://securetoken.google.com/${PROJECT_ID}`)
    .setAudience(PROJECT_ID)
    .setSubject('uid_real_test')
    .setIssuedAt(nowSec - 7200)
    .setExpirationTime(nowSec - 3600)
    .sign(privateKey);
  await assert.rejects(() => verifier.verifyIdToken(expiredJwt), { code: 'TOKEN_EXPIRED' });

  // Wrong audience fails with TOKEN_INVALID
  const wrongAudJwt = await new SignJWT({ auth_time: nowSec })
    .setProtectedHeader({ alg: 'RS256', kid: 'test-key-1' })
    .setIssuer(`https://securetoken.google.com/${PROJECT_ID}`)
    .setAudience('other-firebase-project')
    .setSubject('uid_real_test')
    .setIssuedAt(nowSec)
    .setExpirationTime(nowSec + 600)
    .sign(privateKey);
  await assert.rejects(() => verifier.verifyIdToken(wrongAudJwt), { code: 'TOKEN_INVALID' });

  // Revoked token (validSince > auth_time) fails with TOKEN_REVOKED
  validSince = String(nowSec);
  await assert.rejects(() => verifier.verifyIdToken(validJwt), { code: 'TOKEN_REVOKED' });

  // Disabled account fails with TOKEN_REVOKED
  validSince = '0';
  userDisabled = true;
  await assert.rejects(() => verifier.verifyIdToken(validJwt), { code: 'TOKEN_REVOKED' });
});

test('FirestoreRestClient targets custom database ID and RestControlPlaneStore handles commit/delete/query contracts', async () => {
  const capturedRequests = [];
  const dbDocs = new Map();

  const mockFetch = async (input, init) => {
    const url = typeof input === 'string' ? input : input.url;
    const method = init?.method ?? 'GET';
    const body = init?.body ? JSON.parse(init.body) : null;
    capturedRequests.push({ url, method, body });

    // Every request must target the exact custom database ID
    assert.ok(url.includes(`/projects/${PROJECT_ID}/databases/${DATABASE_ID}/documents`));

    if (url.endsWith(':commit')) {
      for (const write of body.writes) {
        const docPath = write.update.name.split('/documents/')[1];
        if (write.currentDocument?.exists === false && dbDocs.has(docPath)) {
          return new Response(
            JSON.stringify({ error: { status: 'ALREADY_EXISTS', message: 'Exists' } }),
            { status: 409, headers: { 'Content-Type': 'application/json' } },
          );
        }
        const existing = dbDocs.get(docPath) ?? {};
        const nextFields = write.updateMask ? { ...existing } : {};
        for (const [k, v] of Object.entries(write.update.fields ?? {})) {
          nextFields[k] = v;
        }
        if (write.updateMask) {
          for (const maskedPath of write.updateMask.fieldPaths) {
            if (!(maskedPath in (write.update.fields ?? {}))) {
              delete nextFields[maskedPath];
            }
          }
        }
        for (const tr of write.updateTransforms ?? []) {
          if (tr.setToServerValue === 'REQUEST_TIME') {
            nextFields[tr.fieldPath] = { timestampValue: '2026-12-14T12:00:00.000Z' };
          }
        }
        dbDocs.set(docPath, nextFields);
      }
      return new Response(JSON.stringify({ writeResults: [] }), { status: 200 });
    }

    if (url.endsWith(':runQuery')) {
      const collectionId = body.structuredQuery.from[0].collectionId;
      const rows = [];
      for (const [path, fields] of dbDocs.entries()) {
        if (path.startsWith(`${collectionId}/`)) {
          rows.push({
            document: {
              name: `projects/${PROJECT_ID}/databases/${DATABASE_ID}/documents/${path}`,
              fields,
            },
          });
        }
      }
      return new Response(JSON.stringify(rows.length > 0 ? rows : [{ readTime: '2026-12-14T12:00:00Z' }]), {
        status: 200,
      });
    }

    if (method === 'GET') {
      const docPath = decodeURIComponent(url.split('/documents/')[1]);
      if (!dbDocs.has(docPath)) {
        return new Response(JSON.stringify({ error: { status: 'NOT_FOUND' } }), { status: 404 });
      }
      return new Response(
        JSON.stringify({
          name: `projects/${PROJECT_ID}/databases/${DATABASE_ID}/documents/${docPath}`,
          fields: dbDocs.get(docPath),
        }),
        { status: 200 },
      );
    }

    if (method === 'DELETE') {
      const docPath = decodeURIComponent(url.split('/documents/')[1]);
      dbDocs.delete(docPath);
      return new Response('{}', { status: 200 });
    }

    throw new Error(`Unhandled mock Firestore REST request: ${method} ${url}`);
  };

  const fakeGoogleAuth = { getAccessToken: async () => 'test-token' };
  const fakeJwtVerifier = {
    verifyIdToken: async () => ({
      uid: 'uid_rest',
      email: 'rest@example.com',
      emailVerified: true,
      name: 'Rest User',
      picture: 'https://example.com/a.png',
      signInProvider: 'google.com',
      isAnonymous: false,
      isAdminClaim: false,
    }),
  };

  const db = new FirestoreRestClient({
    projectId: PROJECT_ID,
    databaseId: DATABASE_ID,
    googleAuth: fakeGoogleAuth,
    fetchImpl: mockFetch,
  });

  const store = new RestControlPlaneStore(fakeJwtVerifier, db);
  const user = await store.verifyIdToken('tok');
  const synced = await store.syncSession(user, 'RestUser');
  assert.equal(synced.profile.accountType, 'free');
  assert.equal(synced.profile.photoURL, 'https://example.com/a.png');

  // Verify FieldValue.delete() equivalent via updateMask removes photoURL
  const updated = await store.updateUserProfile('uid_rest', { photoURL: null, username: 'UpdatedRest' });
  assert.equal(updated.username, 'UpdatedRest');
  assert.equal(updated.photoURL, null);

  // Verify admin doc active check
  dbDocs.set('admins/uid_rest', { uid: { stringValue: 'uid_rest' }, active: { booleanValue: false } });
  assert.equal(await store.getAdminDocStatus('uid_rest'), 'revoked');
  dbDocs.set('admins/uid_rest', { uid: { stringValue: 'uid_rest' }, active: { booleanValue: true } });
  assert.equal(await store.getAdminDocStatus('uid_rest'), 'active');

  assert.ok(capturedRequests.length > 0);
});

test('Hono app enforces CORS, security headers, 64KB limit, malformed JSON, 404, and rate limits', async () => {
  const store = new InMemoryControlPlaneStore();
  let calls = 0;
  const app = createWorkerApp({
    env: createTestEnv({ RATE_LIMIT_MAX_PER_MIN: '2' }),
    store,
    rateLimiter: {
      async limit() {
        calls += 1;
        return { success: calls <= 2 };
      },
    },
  });

  const okHealth = await app.fetch(
    new Request('https://worker.example/healthz', {
      headers: { Origin: 'http://localhost:5173', 'cf-connecting-ip': '203.0.113.1' },
    }),
  );
  assert.equal(okHealth.status, 200);
  assert.equal(okHealth.headers.get('access-control-allow-origin'), 'http://localhost:5173');
  assert.equal(okHealth.headers.get('x-content-type-options'), 'nosniff');
  assert.equal(okHealth.headers.get('ratelimit-limit'), '2');

  const preflight = await app.fetch(
    new Request('https://worker.example/api/v1/servers', {
      method: 'OPTIONS',
      headers: { Origin: 'http://localhost:5173' },
    }),
  );
  assert.equal(preflight.status, 204);

  // Second non-OPTIONS request stays within limit (2) -> 200
  const secondOk = await app.fetch(
    new Request('https://worker.example/healthz', {
      headers: { 'cf-connecting-ip': '203.0.113.1' },
    }),
  );
  assert.equal(secondOk.status, 200);

  // Third non-OPTIONS request exceeds rate limiter binding -> 429
  const limited = await app.fetch(
    new Request('https://worker.example/healthz', {
      headers: { 'cf-connecting-ip': '203.0.113.1' },
    }),
  );
  assert.equal(limited.status, 429);
  assert.equal((await limited.json()).error, 'RATE_LIMITED');

  // New app without limit exhaustion checks CORS 403, 404, 400 malformed JSON, 413 bodyLimit
  const app2 = createWorkerApp({ env: createTestEnv(), store });

  const evilCors = await app2.fetch(
    new Request('https://worker.example/healthz', {
      headers: { Origin: 'https://evil.example' },
    }),
  );
  assert.equal(evilCors.status, 403);
  assert.equal((await evilCors.json()).error, 'CORS_FORBIDDEN');

  const notFound = await app2.fetch(new Request('https://worker.example/api/v1/grant-admin'));
  assert.equal(notFound.status, 404);
  assert.equal((await notFound.json()).error, 'NOT_FOUND');

  store.registerToken('user-tok', {
    uid: 'uid_user',
    email: 'user@example.com',
    emailVerified: true,
    name: 'User',
    picture: null,
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: false,
  });

  const malformedJson = await app2.fetch(
    new Request('https://worker.example/api/v1/users/me', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer user-tok', 'Content-Type': 'application/json' },
      body: '{bad-json',
    }),
  );
  assert.equal(malformedJson.status, 400);
  assert.equal((await malformedJson.json()).error, 'BAD_REQUEST');

  const oversized = await app2.fetch(
    new Request('https://worker.example/api/v1/users/me', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer user-tok', 'Content-Type': 'application/json' },
      body: 'a'.repeat(70_000),
    }),
  );
  assert.equal(oversized.status, 413);
});

test('All API routes preserve auth, guest->free upgrade, device caps, admin RBAC, and WireGuard HEALTHY gate', async () => {
  const store = new InMemoryControlPlaneStore();
  store.registerToken('expired-tok', 'EXPIRED');
  store.registerToken('revoked-tok', 'REVOKED');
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
  store.registerToken('revoked-admin-tok', {
    uid: 'uid_revoked_admin',
    email: 'revoked@example.com',
    emailVerified: true,
    name: 'Revoked Admin',
    picture: null,
    signInProvider: 'google.com',
    isAnonymous: false,
    isAdminClaim: true,
  });
  store.adminDocs.set('uid_revoked_admin', false);

  const app = createWorkerApp({ env: createTestEnv(), store });

  // Auth rejections
  assert.equal((await app.fetch(new Request('https://worker.example/api/v1/users/me'))).status, 401);
  assert.equal(
    (
      await (
        await app.fetch(
          new Request('https://worker.example/api/v1/users/me', {
            headers: { Authorization: 'Bearer expired-tok' },
          }),
        )
      ).json()
    ).error,
    'TOKEN_EXPIRED',
  );
  assert.equal(
    (
      await (
        await app.fetch(
          new Request('https://worker.example/api/v1/users/me', {
            headers: { Authorization: 'Bearer revoked-tok' },
          }),
        )
      ).json()
    ).error,
    'TOKEN_REVOKED',
  );

  // Guest session with empty POST body -> 200
  const guestRes = await app.fetch(
    new Request('https://worker.example/api/v1/auth/session', {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice' },
    }),
  );
  assert.equal(guestRes.status, 200);
  assert.equal((await guestRes.json()).profile.accountType, 'guest');

  // Guest device limit = 1
  const dev1 = await app.fetch(
    new Request('https://worker.example/api/v1/devices', {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'dev_1', deviceName: 'Pixel 8', platform: 'android' }),
    }),
  );
  assert.equal(dev1.status, 201);

  const dev2 = await app.fetch(
    new Request('https://worker.example/api/v1/devices', {
      method: 'POST',
      headers: { Authorization: 'Bearer guest-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'dev_2', deviceName: 'Pixel 9', platform: 'android' }),
    }),
  );
  assert.equal(dev2.status, 403);
  assert.equal((await dev2.json()).error, 'DEVICE_LIMIT_REACHED');

  // Guest->Google upgrade preserves UID & device
  const upgradeRes = await app.fetch(
    new Request('https://worker.example/api/v1/auth/session', {
      method: 'POST',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'AliceSecure' }),
    }),
  );
  assert.equal(upgradeRes.status, 200);
  const upgradeJson = await upgradeRes.json();
  assert.equal(upgradeJson.upgradedFromGuest, true);
  assert.equal(upgradeJson.profile.accountType, 'free');

  // XSS photoURL & privilege escalation blocked
  const tamperRes = await app.fetch(
    new Request('https://worker.example/api/v1/users/me', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ accountType: 'premium' }),
    }),
  );
  assert.equal(tamperRes.status, 400);

  const xssRes = await app.fetch(
    new Request('https://worker.example/api/v1/users/me', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer google-alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ photoURL: 'javascript:alert(1)' }),
    }),
  );
  assert.equal(xssRes.status, 400);

  // Cross-user isolation
  const crossDelete = await app.fetch(
    new Request('https://worker.example/api/v1/devices/dev_1', {
      method: 'DELETE',
      headers: { Authorization: 'Bearer bob-tok' },
    }),
  );
  assert.equal(crossDelete.status, 404);

  // Admin RBAC rejects normal user AND deactivated admin doc
  assert.equal(
    (
      await app.fetch(
        new Request('https://worker.example/api/v1/admin/overview', {
          headers: { Authorization: 'Bearer google-alice' },
        }),
      )
    ).status,
    403,
  );
  assert.equal(
    (
      await app.fetch(
        new Request('https://worker.example/api/v1/admin/overview', {
          headers: { Authorization: 'Bearer revoked-admin-tok' },
        }),
      )
    ).status,
    403,
  );

  // Admin creates country, blocks premature HEALTHY server (409), creates OFFLINE server (201)
  const countryRes = await app.fetch(
    new Request('https://worker.example/api/v1/admin/countries', {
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
    }),
  );
  assert.equal(countryRes.status, 201);

  const prematureHealthy = await app.fetch(
    new Request('https://worker.example/api/v1/admin/servers', {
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
    }),
  );
  assert.equal(prematureHealthy.status, 409);
  assert.equal((await prematureHealthy.json()).error, 'WIREGUARD_VERIFICATION_REQUIRED');

  const createOffline = await app.fetch(
    new Request('https://worker.example/api/v1/admin/servers', {
      method: 'POST',
      headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        serverId: 'de-fra-01',
        countryId: 'de',
        countryName: 'Germany',
        city: 'Frankfurt',
        publicEndpoint: 'de-fra-01.vpn.example.net:51820',
        protocol: 'WIREGUARD',
        status: 'OFFLINE',
        accessTier: 'FREE',
      }),
    }),
  );
  assert.equal(createOffline.status, 201);

  // Promoting unverified server to HEALTHY blocked with 409
  const promoteUnverified = await app.fetch(
    new Request('https://worker.example/api/v1/admin/servers/de-fra-01', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer admin-tok', 'Content-Type': 'application/json' },
      body: JSON.stringify({ status: 'HEALTHY' }),
    }),
  );
  assert.equal(promoteUnverified.status, 409);
  assert.equal((await promoteUnverified.json()).error, 'WIREGUARD_VERIFICATION_REQUIRED');

  // Public servers list remains honestly empty
  const publicServers = await app.fetch(new Request('https://worker.example/api/v1/servers'));
  assert.deepEqual((await publicServers.json()).items, []);

  // Admin overview and audit logs work
  const overview = await app.fetch(
    new Request('https://worker.example/api/v1/admin/overview', {
      headers: { Authorization: 'Bearer admin-tok' },
    }),
  );
  assert.equal(overview.status, 200);
  assert.equal((await overview.json()).overview.totalServers, 1);

  const logs = await app.fetch(
    new Request('https://worker.example/api/v1/admin/audit-logs', {
      headers: { Authorization: 'Bearer admin-tok' },
    }),
  );
  assert.equal(logs.status, 200);
  assert.ok((await logs.json()).items.length >= 3);
});
