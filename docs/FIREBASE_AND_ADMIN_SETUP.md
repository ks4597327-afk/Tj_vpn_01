# TJ🪾VPN — Firebase, Backend & Admin Portal Setup Guide (Milestone 3)

**Product:** TJ🪾VPN (`TJ VPN`)  
**Owner:** TOR JANAN  
**Package ID:** `com.aistudio.tjvpn.kqmzxr`  
**Firebase Project:** `gen-lang-client-0750109919` (Project Number `188560946685`)  
**Firestore Database ID:** `ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8`  

---

## 1. Provisioned Automatically in AI Studio

The following items are already provisioned and verified in this repository:
1. **`app/google-services.json`**: Registered for package `com.aistudio.tjvpn.kqmzxr` with Web Client ID `188560946685-qvfpgi750kvvdlr6qc99iif21h6lmi0o.apps.googleusercontent.com` and `debug.keystore` SHA-1 certificate hash `136adbf58627b751ee629393e4ee9655a570de70`.
2. **`app/src/main/res/values/firebase_applet_config.xml`**: Targets the named Enterprise Firestore database `ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8`.
3. **Google Sign-In Provider**: Active for Android via Jetpack Credential Manager (`GetSignInWithGoogleOption` / `GetGoogleIdOption`).
4. **Firestore Security Rules (`firestore.rules`) & Schema (`firebase-blueprint.json`)**: Tested against the Firestore Emulator (6/6 passing) and deployed to Firebase.

---

## 2. Manual Owner Actions Required in Firebase Console

Because AI Studio provisioning enables **Firestore Enterprise** and **Google Sign-In** automatically, complete these free console steps if you want Email/Password, Guest Anonymous Auth, or Play/Release signing:

1. **Enable Additional Auth Providers (Optional, Free):**
   - Open Firebase Console -> Project `gen-lang-client-0750109919` -> **Authentication -> Sign-in method**.
   - Enable **Email/Password** (to activate live `createUserWithEmailAndPassword`, password sign-in, and password reset emails).
   - Enable **Anonymous** if you want cloud-persisted temporary guest UIDs (otherwise Android Guest Preview operates safely in local least-privilege preview mode without calling unprovisioned anonymous sign-in).
2. **Release / Play App Signing SHA Fingerprints:**
   - When generating a Play Store release keystore later, add its **SHA-1** and **SHA-256** fingerprints under **Project Settings -> Your apps -> com.aistudio.tjvpn.kqmzxr**.
   - Keep `debug.keystore` untouched for local/CI debug builds (`SHA-1: 13:6A:DB:F5:86:27:B7:51:EE:62:93:93:E4:EE:96:55:A5:70:DE:70`).
3. **Firebase App Check:**
   - Recommended before public release: register Play Integrity API in **App Check** for `com.aistudio.tjvpn.kqmzxr` and enforce App Check on Firestore once release builds are ready.

---

## 3. Running the Backend API (`backend/`)

1. Generate and download a **Service Account JSON key** locally from Firebase Console -> **Project Settings -> Service Accounts -> Generate new private key**. Store it outside the repository (never commit or paste private keys into chat).
2. Copy `backend/.env.example` to `backend/.env` and set:
   ```env
   NODE_ENV=development
   PORT=8080
   CORS_ALLOWED_ORIGINS=http://localhost:5173
   FIREBASE_PROJECT_ID=gen-lang-client-0750109919
   FIRESTORE_DATABASE_ID=ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8
   GOOGLE_APPLICATION_CREDENTIALS=/absolute/path/to/service-account.json
   ```
3. Start backend:
   ```bash
   cd backend
   npm install
   npm run dev
   ```
4. To connect the Android Emulator to your local backend, set `TJ_API_BASE_URL=http://10.0.2.2:8080` in your AI Studio Secrets / `.env` (never hardcode in code). For physical devices or production, deploy the backend behind HTTPS (e.g. Render, Railway, or Fly.io free tier) and set `TJ_API_BASE_URL=https://your-api-domain`.

---

## 4. Finding Your Firebase UID & Granting the First Administrator

Admin permissions are strictly server-enforced via the `admins/{uid}` Firestore document and Firebase custom claim `{ admin: true }` (zero client bypasses exist):

1. **Find your Firebase UID:**
   - Sign in once on the Android app (Google Sign-In) or Admin Website login screen, OR create/sign-in with your verified email account.
   - Open **Firebase Console -> Project `gen-lang-client-0750109919` -> Authentication -> Users**, locate your email, and copy the **User UID** column.
2. **Grant admin role via CLI bootstrap:**
   ```bash
   cd backend
   npm install
   # Reads GOOGLE_APPLICATION_CREDENTIALS, FIREBASE_PROJECT_ID, FIRESTORE_DATABASE_ID from backend/.env
   npm run grant-admin -- --uid YOUR_FIREBASE_UID
   # Or by verified email:
   npm run grant-admin -- --email your-verified-email@example.com
   ```
   > Note: `grant-admin` refuses unverified email accounts.
3. **Revoke admin privileges later (if needed):**
   ```bash
   npm run grant-admin -- --uid YOUR_FIREBASE_UID --revoke
   ```
   (Removes custom `admin` claim, revokes refresh tokens, deletes `admins/{uid}`, and logs `ADMIN_ROLE_REVOKED`.)

---

## 5. Running the Admin Website (`admin-web/`)

1. Copy `admin-web/.env.example` to `admin-web/.env`.
2. Fill in the **public** Firebase Web App configuration from Firebase Console (**Project Settings -> Your apps -> Add Web App**):
   ```env
   VITE_API_BASE_URL=http://localhost:8080
   VITE_FIREBASE_API_KEY=your_public_web_api_key
   VITE_FIREBASE_AUTH_DOMAIN=gen-lang-client-0750109919.firebaseapp.com
   VITE_FIREBASE_PROJECT_ID=gen-lang-client-0750109919
   VITE_FIRESTORE_DATABASE_ID=ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8
   ```
3. Start the Admin Portal:
   ```bash
   cd admin-web
   npm install
   npm run dev
   ```
4. Sign out and sign back in with your granted Admin Google or Email account so your token refreshes with the `{ admin: true }` claim. Non-admin users are automatically rejected with HTTP `403`.
