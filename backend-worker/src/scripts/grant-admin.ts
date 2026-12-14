import { readFileSync } from 'node:fs';
import { FirestoreRestClient, generateFirestoreAutoId } from '../services/firestoreRest.js';
import { GoogleServiceAccountAuth } from '../services/googleAuth.js';

/**
 * Operator-only local CLI for granting or revoking TJ VPN admin privileges.
 * Never exposed as a Cloudflare Worker HTTP endpoint.
 *
 * Usage:
 *   GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
 *   FIREBASE_PROJECT_ID=gen-lang-client-0750109919 \
 *   FIRESTORE_DATABASE_ID=ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8 \
 *   npm --prefix backend-worker run grant-admin -- --email admin@example.com
 */

interface ServiceAccountJson {
  project_id?: string;
  client_email?: string;
  private_key?: string;
}

interface IdentityToolkitUser {
  localId: string;
  email?: string;
  emailVerified?: boolean;
  customAttributes?: string;
}

async function lookupUser(
  projectId: string,
  accessToken: string,
  target: { uid?: string; email?: string },
): Promise<IdentityToolkitUser> {
  const url = `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/accounts:lookup`;
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(target.uid ? { localId: [target.uid] } : { email: [target.email] }),
  });
  if (!res.ok) {
    throw new Error(`Identity Toolkit accounts:lookup failed (${res.status}).`);
  }
  const json = (await res.json()) as { users?: IdentityToolkitUser[] };
  const user = json.users?.[0];
  if (!user) {
    throw new Error('Target Firebase user account was not found.');
  }
  return user;
}

async function updateCustomClaims(
  projectId: string,
  accessToken: string,
  uid: string,
  claims: Record<string, unknown>,
  revokeTokens: boolean,
): Promise<void> {
  const url = `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/accounts:update`;
  const body: Record<string, unknown> = {
    localId: uid,
    customAttributes: JSON.stringify(claims),
  };
  if (revokeTokens) {
    body.validSince = Math.floor(Date.now() / 1000);
  }
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    throw new Error(`Identity Toolkit accounts:update failed (${res.status}).`);
  }
}

async function main() {
  const args = process.argv.slice(2);
  const revoke = args.includes('--revoke');
  const emailIdx = args.indexOf('--email');
  const uidIdx = args.indexOf('--uid');
  const targetEmail = emailIdx >= 0 ? args[emailIdx + 1] : undefined;
  const targetUid = uidIdx >= 0 ? args[uidIdx + 1] : undefined;

  if (!targetEmail && !targetUid) {
    console.error('Usage: npm run grant-admin -- --email <user@domain> | --uid <firebase_uid> [--revoke]');
    process.exit(1);
  }

  const credPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!credPath) {
    console.error('GOOGLE_APPLICATION_CREDENTIALS must point to your local service-account JSON file.');
    process.exit(1);
  }

  const sa = JSON.parse(readFileSync(credPath, 'utf8')) as ServiceAccountJson;
  const projectId = process.env.FIREBASE_PROJECT_ID || sa.project_id || '';
  const databaseId =
    process.env.FIRESTORE_DATABASE_ID ||
    'ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8';

  if (!projectId || !sa.client_email || !sa.private_key) {
    console.error('Invalid service-account JSON or missing FIREBASE_PROJECT_ID.');
    process.exit(1);
  }

  const googleAuth = new GoogleServiceAccountAuth({
    clientEmail: sa.client_email,
    privateKeyPem: sa.private_key,
  });
  const accessToken = await googleAuth.getAccessToken();
  const db = new FirestoreRestClient({ projectId, databaseId, googleAuth });

  const user = await lookupUser(projectId, accessToken, { uid: targetUid, email: targetEmail });
  let existingClaims: Record<string, unknown> = {};
  if (user.customAttributes) {
    try {
      existingClaims = JSON.parse(user.customAttributes) as Record<string, unknown>;
    } catch {
      existingClaims = {};
    }
  }

  if (revoke) {
    const nextClaims = { ...existingClaims };
    delete nextClaims.admin;
    await updateCustomClaims(projectId, accessToken, user.localId, nextClaims, true);
    await db.deleteDocument(`admins/${user.localId}`);
    await db.commitWrite({
      docPath: `audit_logs/${generateFirestoreAutoId()}`,
      fields: {
        actorUid: 'CLI_BOOTSTRAP',
        action: 'ADMIN_ROLE_REVOKED',
        targetPath: `admins/${user.localId}`,
      },
      serverTimestampFields: ['createdAt'],
      mustNotExist: true,
    });
    console.log(`Revoked admin privileges for UID=${user.localId} (${user.email ?? 'no-email'}).`);
    return;
  }

  if (user.email && !user.emailVerified) {
    console.error(`Refusing admin grant for unverified email user ${user.localId}. Verify email first.`);
    process.exit(1);
  }

  await updateCustomClaims(projectId, accessToken, user.localId, { ...existingClaims, admin: true }, false);
  await db.commitWrite({
    docPath: `admins/${user.localId}`,
    fields: {
      uid: user.localId,
      active: true,
    },
    serverTimestampFields: ['grantedAt'],
  });
  await db.commitWrite({
    docPath: `audit_logs/${generateFirestoreAutoId()}`,
    fields: {
      actorUid: 'CLI_BOOTSTRAP',
      action: 'ADMIN_ROLE_GRANTED',
      targetPath: `admins/${user.localId}`,
    },
    serverTimestampFields: ['createdAt'],
    mustNotExist: true,
  });

  console.log(`Granted admin privileges to UID=${user.localId} (${user.email ?? 'no-email'}).`);
}

main().catch((err) => {
  console.error('Failed to update admin privileges:', err);
  process.exit(1);
});
