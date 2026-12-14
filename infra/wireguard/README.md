# TJ🪾VPN Linux WireGuard Infrastructure (Template)

This directory holds infrastructure-as-code templates for genuine WireGuard VPN exit nodes deployed in **Milestone 4**.

## Security Rules
- Server private keys are generated **exclusively on the Linux VPS** (`wg genkey | tee /etc/wireguard/server.key`) and never stored in Git, Firestore, or the backend database.
- Client private keys are generated **exclusively on the Android device** and never transmitted to the backend or VPS.
- The public backend API must never execute raw shell commands; peer registration (`wg set wg0 peer ...`) is delegated to a restricted, authenticated local peer-management agent over mTLS/HTTPS.

## Target Free-Tier VPS Options
- Oracle Cloud Always Free (Arm Ampere A1 / AMD Micro) — Ubuntu 24.04 LTS
- AWS / GCP / Azure free-tier micro instances (watch egress bandwidth quotas)
