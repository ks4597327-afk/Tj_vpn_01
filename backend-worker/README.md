# TJ🪾VPN Backend Worker (Cloudflare Workers + Hono)

Cloudflare Workers edge runtime implementation of the TJ🪾VPN control-plane API. Preserves all API routes, status codes, Firestore document structures, and RBAC protections from `backend/`.

## Stack
- **Router & Security Middleware:** Hono (`secureHeaders`, strict `CORS_ALLOWED_ORIGINS` allowlist, 64KB `bodyLimit`, Cloudflare `[[ratelimits]]` binding)
- **Firebase Auth Verification:** `jose` RS256 JWKS verification + Google Identity Toolkit REST `accounts:lookup` (`checkRevoked` & disabled check)
- **Database:** Firestore REST API v1 targeting named database `ai-studio-android-tjvpn-3e63433c-047d-41b4-93a9-ce9ad6a955d8`
- **Service Account Auth:** Web Crypto PKCS#8 RS256 OAuth2 assertion (`FIREBASE_CLIENT_EMAIL` + `FIREBASE_PRIVATE_KEY` stored exclusively in Cloudflare Worker Secrets)

## Secrets Setup (Do Not Commit Keys)
Before enabling live Firebase calls, configure these 2 **encrypted Secrets** (via Cloudflare Dashboard -> Workers & Pages -> `tj-vpn-backend-worker` -> **Settings -> Variables and Secrets**, or via Wrangler CLI):
```bash
cd backend-worker
npx wrangler secret put FIREBASE_CLIENT_EMAIL
npx wrangler secret put FIREBASE_PRIVATE_KEY
```

For local `wrangler dev`, copy `.dev.vars.example` to `.dev.vars` (gitignored).

## Deploying from GitHub (Mobile-Friendly, No Credit Card)
In Cloudflare Dashboard -> **Workers & Pages -> Create -> Import a repository**:
- **Root directory:** `backend-worker`
- **Build command:** `npm run typecheck`
- **Deploy command:** `npx wrangler deploy`
- **Environment variables:** already configured in `wrangler.toml` (`FIREBASE_PROJECT_ID`, `FIRESTORE_DATABASE_ID`, `CORS_ALLOWED_ORIGINS`, `RATE_LIMIT_MAX_PER_MIN`). Update `CORS_ALLOWED_ORIGINS` later if you host `admin-web` on a public domain.

## Verification
```bash
cd backend-worker
npm ci
npm run typecheck
npm test
npm run build
```

## Granting / Revoking Admin Role (Operator CLI Only)
No public HTTP endpoint exists to grant admin roles. Run locally with your service-account JSON:
```bash
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
npm --prefix backend-worker run grant-admin -- --uid YOUR_FIREBASE_UID
```
