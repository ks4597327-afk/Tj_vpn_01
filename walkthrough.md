# Security Summary

**Reviewed Files**: 58
**Issues Resolved**: 6

### Issues Resolved
| Area | File | Line | What Was Happening | Impact | Status | How It Was Fixed |
|---|---|---|---|---|---|---|
| Server Health Status Integrity | `backend/src/services/controlPlaneStore.ts`, `admin-web/src/App.tsx` | 576, 628 | Admin API routes and portal UI allowed marking an unprovisioned server database row as `HEALTHY` before Milestone 4 WireGuard service or tunnel probes existed. | High | Fixed | Added `verifyWireGuardServerOperational()` gate rejecting `HEALTHY` transitions with HTTP `409` (`WIREGUARD_VERIFICATION_REQUIRED`) until live WireGuard verification passes, and replaced the Admin UI "Activate" action with `OFFLINE` / `MAINTENANCE` toggles. |
| Revoked Admin Rule Check | `firestore.rules`, `backend/src/scripts/grant-admin.ts` | 30, 41 | `isAdmin()` in Firestore rules only checked `exists(admins/{uid})` rather than `active == true`, and `grant-admin.ts` lacked `--revoke`. | High | Fixed | Updated `isAdmin()` to require both document existence and `data.active == true`, and implemented `--revoke` in `grant-admin.ts` to strip claims, revoke refresh tokens, delete `admins/{uid}`, and record `ADMIN_ROLE_REVOKED`. |
| Key Material Git Hygiene | `.gitignore` | 20 | Root `.gitignore` did not explicitly exclude Firebase service account JSON keys (`*service-account*.json`, `*firebase-adminsdk*.json`, `serviceAccount*.json`) or `*.pem` / `*.p12` key files. | Medium | Fixed | Added explicit service-account JSON and PEM/PKCS12 ignore patterns to `.gitignore`. |
| CORS Rejection Handling | `backend/src/app.ts` | 23 | Disallowed CORS origins needed structured HTTP `403` JSON handling without exposing stack traces. | Medium | Fixed | Centralized Express error handling emits deterministic HTTP `403` (`CORS_FORBIDDEN`) JSON responses for untrusted origins. |
| Vulnerable Dependencies | `backend/package.json`, `admin-web/package.json` | — | Transitive npm packages carried known advisories flagged by `npm audit`. | High | Fixed | Upgraded dependencies and aligned `firebase@^12.19.0` with `@grpc/grpc-js@^1.14.7` override; verified 0 high vulnerabilities. |
| Secret & Env Hygiene | `.gitignore`, `.env.example`, `docs/FIREBASE_AND_ADMIN_SETUP.md` | — | Root `.gitignore` lacked recursive `.env` ignores and setup docs referenced mismatched env variable names. | Medium | Fixed | Ignored all `.env` files while keeping `.env.example`, and aligned documentation to `CORS_ALLOWED_ORIGINS` and `GOOGLE_APPLICATION_CREDENTIALS`. |

### Safeguards Verified
| Area | File | How It's Protected |
|---|---|---|
| Secrets & Key Custody | `.env.example`, `backend/.env.example`, `admin-web/.env.example`, `infra/wireguard/wg0-server-template.conf` | Zero hardcoded API keys, service account JSON files, admin passwords, or WireGuard private keys exist in the repository. |
| Android Key & Backup Hygiene | `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/example/authentication/FirebaseAuthRepository.kt` | `android:allowBackup="false"` prevents unencrypted backups; Google Sign-In uses Jetpack Credential Manager with `google-services.json` bound to `com.aistudio.tjvpn.kqmzxr`. |
| Firestore Rules & Isolation | `firestore.rules`, `firestore.test.js` | Unauthenticated deny-by-default; per-user ownership for `users/{uid}` and `devices`; admin-only writes to `countries`, `servers`, and `subscriptions`; immutable `audit_logs`. |
| Backend Token Verification | `backend/src/middleware/auth.ts`, `backend/src/services/controlPlaneStore.ts` | Protected routes verify Firebase ID tokens with revocation checking (`verifyIdToken(token, true)`) and enforce server-side admin verification plus Zod strict-schema validation. |
| API Hardening & Rate Limiting | `backend/src/app.ts`, `backend/src/config/env.ts` | Helmet headers enabled, `X-Powered-By` disabled, JSON payload capped at `64kb`, rate limiting enforced per minute, and allowlisted CORS configured. |
| Admin Access Boundary | `admin-web/src/App.tsx`, `backend/src/scripts/grant-admin.ts` | No public admin registration, no client-side admin role self-grant, and email verification required before CLI bootstrap grants admin privileges. |

## PoC Verification

### Premature HEALTHY Classification of Unprovisioned VPN Servers

#### Summary
| Field | Value |
|---|---|
| Issue Type | Improper Operational State Transition |
| Impact | High |
| Affected File | `backend/src/services/controlPlaneStore.ts:576`, `admin-web/src/App.tsx:628` |
| Test Scenario | `POST /api/v1/admin/servers` and `PATCH /api/v1/admin/servers/de-fra-01` requesting `status: "HEALTHY"` when no WireGuard node verification exists |

#### How It Was Fixed
Added an explicit `verifyWireGuardServerOperational()` gate in `ControlPlaneStore` that returns `false` in Milestone 3 (before Milestone 4 WireGuard probes exist) and blocks any creation or status transition to `HEALTHY` with HTTP `409` (`WIREGUARD_VERIFICATION_REQUIRED`), while restricting the Admin Portal controls to `OFFLINE` and `MAINTENANCE`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Admin submits `PATCH /api/v1/admin/servers/de-fra-01` with `{"status": "HEALTHY"}` | Request passes Zod validation in `backend/src/routes/apiV1.ts:492` |
| 2 | Handler invokes `store.adminUpdateServer()` at `backend/src/services/controlPlaneStore.ts:606` | `patch.status === 'HEALTHY'` triggers `verifyWireGuardServerOperational()` |
| 3 | `verifyWireGuardServerOperational()` returns `false` and throws `ControlPlaneHttpError(409, 'WIREGUARD_VERIFICATION_REQUIRED', ...)` | **Handled Safely (HTTP 409 JSON returned; public catalogue remains empty)** |

#### Conclusion
**Fix Verified** — Unprovisioned server database entries cannot be marked `HEALTHY` or exposed to Android VPN clients until Milestone 4 WireGuard reachability and live tunnel probes verify them.

---

### Revoked Administrator Access in Firestore Rules

#### Summary
| Field | Value |
|---|---|
| Issue Type | Incomplete Authorization Revocation Check |
| Impact | High |
| Affected File | `firestore.rules:30` |
| Test Scenario | User with an `admins/{uid}` document having `active: false` attempts to write `subscriptions/alice_123` |

#### How It Was Fixed
Updated `isAdmin()` in `firestore.rules` to verify both document existence and `get(...).data.active == true`, and updated `grant-admin.ts --revoke` to delete `admins/{uid}`, strip custom claims, and revoke Firebase refresh tokens.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Signed-in user `revoked_admin` with `{ uid: "revoked_admin", active: false }` attempts Firestore write to `subscriptions/alice_123` | Rule evaluates `allow create, update` at `firestore.rules:195` |
| 2 | `isAdmin()` at `firestore.rules:30` evaluates `get(/databases/$(database)/documents/admins/revoked_admin).data.active == true` | Evaluates to `false` |
| 3 | Firestore security engine denies operation | **Handled Safely (`PERMISSION_DENIED` verified in `firestore.test.js`)** |

#### Conclusion
**Fix Verified** — Revoked or inactive administrator records cannot bypass Firestore security rules.
