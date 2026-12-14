import { getApps, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { FieldValue, getFirestore } from 'firebase-admin/firestore';
import { loadEnv } from '../config/env.js';

/**
 * Secure one-time initial administrator bootstrap script.
 * Usage:
 *   GOOGLE_APPLICATION_CREDENTIALS=/path/to/sa.json \
 *   FIREBASE_PROJECT_ID=gen-lang-client-0750109919 \
 *   FIRESTORE_DATABASE_ID=ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8 \
 *   npm --prefix backend run grant-admin -- --email admin@example.com
 */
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

  const env = loadEnv();
  if (!env.FIREBASE_PROJECT_ID) {
    console.error('FIREBASE_PROJECT_ID must be set.');
    process.exit(1);
  }

  const app = getApps()[0] ?? initializeApp({ projectId: env.FIREBASE_PROJECT_ID });
  const auth = getAuth(app);
  const db = env.FIRESTORE_DATABASE_ID
    ? getFirestore(app, env.FIRESTORE_DATABASE_ID)
    : getFirestore(app);

  const user = targetUid
    ? await auth.getUser(targetUid)
    : await auth.getUserByEmail(targetEmail!);

  if (revoke) {
    const nextClaims = { ...(user.customClaims ?? {}) };
    delete nextClaims.admin;
    await auth.setCustomUserClaims(user.uid, nextClaims);
    await auth.revokeRefreshTokens(user.uid);
    await db.collection('admins').doc(user.uid).delete();
    await db.collection('audit_logs').doc().set({
      actorUid: 'CLI_BOOTSTRAP',
      action: 'ADMIN_ROLE_REVOKED',
      targetPath: `admins/${user.uid}`,
      createdAt: FieldValue.serverTimestamp(),
    });
    console.log(`Revoked admin privileges for UID=${user.uid} (${user.email ?? 'no-email'}).`);
    return;
  }

  if (user.email && !user.emailVerified) {
    console.error(`Refusing admin grant for unverified email user ${user.uid}. Verify email first.`);
    process.exit(1);
  }

  await auth.setCustomUserClaims(user.uid, { ...(user.customClaims ?? {}), admin: true });
  await db.collection('admins').doc(user.uid).set({
    uid: user.uid,
    active: true,
    grantedAt: FieldValue.serverTimestamp(),
  });
  await db.collection('audit_logs').doc().set({
    actorUid: 'CLI_BOOTSTRAP',
    action: 'ADMIN_ROLE_GRANTED',
    targetPath: `admins/${user.uid}`,
    createdAt: FieldValue.serverTimestamp(),
  });

  console.log(`Granted admin privileges to UID=${user.uid} (${user.email ?? 'no-email'}).`);
}

main().catch((err) => {
  console.error('Failed to grant admin privileges:', err);
  process.exit(1);
});
