# TJ🪾VPN Backend Control Plane

Node.js + TypeScript REST API foundation for TJ🪾VPN.

## Milestone 1 Scope
- Strict Zod environment validation (`src/config/env.ts`)
- Security headers (`helmet`), explicit CORS origin allowlist, rate limiting, and JSON body size limit
- `/healthz` readiness endpoint

## Upcoming Milestones
- **Milestone 3**: Firebase Admin SDK token verification, Firestore catalogue & user profile APIs, guest session issuance, device registration, and WireGuard peer provisioning endpoints.
- **Milestone 4**: Restricted mTLS/token communication with the Linux VPS WireGuard peer agent (zero arbitrary shell execution from public API).
