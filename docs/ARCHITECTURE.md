# TJ🪾VPN — System Architecture & Master Plan

**Product:** TJ🪾VPN  
**Owner:** TOR JANAN  
**Slogan:** Your Internet. Your Privacy. Your Freedom.

## 1. End-to-End Architecture

```
+-----------------------+        HTTPS + Firebase ID Token       +-------------------------+
| Android App (Kotlin)  | <------------------------------------> | Backend Control Plane   |
| - Jetpack Compose UI  |                                        | (Node.js + TypeScript)  |
| - Android Keystore    |        Firestore (Read/Sync)           | - Firebase Admin Verify |
| - WireGuard Tunnel    | <------------------------------------> | - Peer Provisioning API |
|   (VpnService + FGS)  |                                        | - Audit Logs & RBAC     |
+-----------+-----------+                                        +------------+------------+
            |                                                                 |
            | UDP 51820 (Encrypted WireGuard Packets)                         | mTLS / Restricted API
            v                                                                 v
+-----------------------------------------------------------------------------------------+
| Linux VPS VPN Exit Node(s)                                                              |
| - WireGuard Kernel Module (wg0)  |  - Restricted Peer Agent (no arbitrary shell)        |
| - UFW Firewall + IP Forwarding   |  - Unbound / Secure DNS Resolver                     |
+-----------------------------------------------------------------------------------------+

+-----------------------+        HTTPS + Admin ID Token          +-------------------------+
| Admin Web (React+TS)  | <------------------------------------> | Backend Control Plane   |
| - 13 Control Sections |                                        | (Admin RBAC Middleware) |
+-----------------------+                                        +-------------------------+
```

## 2. Cryptographic & Key Custody Boundary
- **Client Keypair (X25519):** Generated exclusively on the Android device. Private key stays in encrypted device storage backed by Android Keystore. Only the client public key is sent to the backend for peer registration.
- **Server Keypair (X25519):** Generated exclusively on each Linux VPS WireGuard node. Private key never leaves `/etc/wireguard` on the VPS.
- **Zero-Trust Auth:** Backend verifies Firebase ID tokens on every authenticated request; Admin routes verify custom admin claims + Firestore admin role records.
