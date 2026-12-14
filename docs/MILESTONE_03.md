# MILESTONE 03 — Real Firebase Authentication, Firestore, Backend API & Admin Integration

**Project:** TJ🪾VPN (`TJ VPN`)  
**Owner:** TOR JANAN  
**Package ID:** `com.aistudio.tjvpn.kqmzxr`  
**Firebase Project:** `gen-lang-client-0750109919`  
**Firestore Database:** `ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8`  

---

## 1. Architecture Delivered

1. **Firebase Project & Config:**
   - Provisioned Firebase project `gen-lang-client-0750109919`, `app/google-services.json`, and `app/src/main/res/values/firebase_applet_config.xml` bound to `com.aistudio.tjvpn.kqmzxr` and `debug.keystore` SHA-1/SHA-256 fingerprints.
   - Deployed strict zero-trust `firestore.rules` (backed by `firebase-blueprint.json` and `firestore.indexes.json`) verifying unauthenticated deny-by-default, user profile ownership, device subcollection isolation, admin-only countries/servers/subscriptions mutations, aligned `HEALTHY` server queries, and immutable audit logs.
2. **Android App Integration (`app/`):**
   - **Authentication (`authentication/`):** `GoogleSignInHelper` (Jetpack Credential Manager `GetSignInWithGoogleOption` + silent `GetGoogleIdOption`), `FirebaseAuthRepository` (real Google credential exchange, guest-to-Google `linkWithCredential`, password reset, verification status check, safe provider-setup guidance when Email/Password is not yet toggled in console, Credential Manager state clear on sign-out).
   - **Firestore & Backend Sync (`data/firestore/`, `data/remote/`, `data/Repositories.kt`):**
     - All Firestore calls explicitly target `FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))`.
     - Real-time snapshot flows for `users/{uid}`, `subscriptions/{uid}`, `users/{uid}/devices`, `countries (enabled == true)`, and `servers (status == HEALTHY)`.
     - Optional Retrofit client (`TjBackendApiService`) syncing sessions & devices when `BuildConfig.TJ_API_BASE_URL` is configured.
   - **ViewModels & Screens:**
     - Reactive `TjVpnMainViewModel.bindSession(userId)` ensures immediate listener teardown and state clearing on sign-out or account switching.
     - Honest empty states maintained when 0 `HEALTHY` WireGuard servers exist (no fake servers, pings, or speeds).
3. **Backend Control Plane (`/backend`):**
   - Express + TypeScript + Firebase Admin SDK (`auth()` + named Firestore database).
   - Endpoints: `POST /api/v1/auth/session`, `GET/PATCH /api/v1/users/me`, `GET /api/v1/countries`, `GET /api/v1/servers`, `GET /api/v1/servers/:serverId`, `GET/POST /api/v1/devices`, `DELETE /api/v1/devices/:deviceId`, and admin endpoints `/api/v1/admin/{overview,users,users/:uid,users/:uid/subscription,countries,countries/:countryId,servers,servers/:serverId,audit-logs}`.
   - CLI bootstrap (`src/scripts/grant-admin.ts`) sets `admins/{uid}` + custom claims without any UI/API bypass.
4. **Admin Website (`/admin-web`):**
   - React + TypeScript + Vite SPA gated behind Firebase Authentication and backend `requireAdmin` verification (`/api/v1/admin/overview`).
   - Supports overview metrics, user & subscription inspection/grants, country management, WireGuard server registration & status/tier toggles, and audit log viewing.
5. **Runtime & CI Hardening:**
   - Added `.nvmrc` (`22`), updated GitHub Actions CI (`android-ci.yml`) for Node 22 LTS, aligned `admin-web` Firebase client to `firebase@^12.19.0` with `@grpc/grpc-js@^1.14.7` override (0 high vulnerabilities in both `backend` and `admin-web`).

---

## 2. Verification Summary

- **Firestore Security Rules Emulator Tests (`firestore.test.js`):** 6/6 passed.
- **Firestore Rules Deployment (`DeployRules`):** Deployed to Firebase.
- **Backend (`backend`):** TypeScript typecheck passed, 5/5 tests passed, `npm audit --audit-level=high` = 0 vulnerabilities.
- **Admin Web (`admin-web`):** 2/2 tests passed, Vite production build succeeded, `npm audit --audit-level=high` = 0 vulnerabilities.
- **Android (`app`):** Unit & Robolectric tests + Debug APK build verified (see Milestone 3 report).

---

## 3. Manual Steps Needed Before Milestone 4

1. Enable **Email/Password** (and **Anonymous** if desired) in Firebase Console -> Authentication -> Sign-in method.
2. Provision at least one backend service account JSON to run `backend` and `npm run grant-admin -- --uid <YOUR_UID>` for Admin Website login.
3. Live Linux VPS provisioning, WireGuard peer leasing, and `VpnService` packet routing remain scoped to **Milestone 4 & Milestone 5**.
