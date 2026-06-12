# Smart Hotspot Manager - Deployment & Operations Guide

A real-time, lightweight network auditing and compliance gateway. It integrates a secure micro-service back-end, an OpenWrt-compliant DNS captive verification landing, and a cross-platform administration console.

---

## 🛠️ System Architecture

```
                                  +---------------------------+
                                  |    Captive Browser Page   |
                                  | (Explicit Privacy Consent)|
                                  +-------------+-------------+
                                                | HTTP POST / permissions / socket heartbeats
                                                v
+------------------+  REST APIs   +-------------+-------------+  Local DB SQL   +--------------------+
|  Flutter Admin / | <----------- |   Node.js Gateway Engine  | <-------------> | PostgreSQL Cluster |
|   Compose UI     |  Socket IO   |   (Express + Socket.IO)   |  Async Query    | (Storage Cache DB) |
+------------------+              +---------------------------+                 +--------------------+
```

- **Captive Portal Layer**: Served as a local static index on routers (DD-WRT, RouterOS Mikrotik, OpenWrt, pfSense). Standard-complying with modern iOS/Android Captive Network Assistant (CNA) browser sandboxes. It requests explicit browser authorization contexts strictly via native HTML browser endpoints.
- **Microservice Layer**: Single-thread asynchronous event loop powered by Express Node.js and Socket.IO. Tracks active DHCP client state, processes data telemetry streams, and issues JSON-Web-Token (JWT) bearer administration authorization flags.
- **Relational Cache Layer**: PostgreSQL database storing device leases, granted explicit consents, and network event trails. Keyed on device session indexes for lightweight lookups.

---

## 🚀 Step 1: Microservice Docker Deployment

Spawning the database database engine, initial schemas, and the Node.js API service simultaneously requires a single commands cycle.

### Prerequisites

Ensure you have [Docker](https://docs.docker.com/get-docker/) and [Docker Compose](https://docs.docker.com/compose/install/) installed.

### Execution

1. Navigate to the docker repository folder:
   ```bash
   cd ./docker
   ```
2. Run standard compose compilation:
   ```bash
   docker compose up -d --build
   ```
3. Verify running service clusters:
   ```bash
   docker compose ps
   ```

The Gateway web socket pool is now listening live on: **`http://localhost:8080`**.

---

## 📡 Step 2: Routing Captive Portal Setup (pfSense / DD-WRT / OpenWrt)

To route connecting users automatically to our GDPR-compliant portal, set up port-level redirects:

1. Copy the standalone `/captive_portal/portal.html` onto the router's local file store (typically at `/etc/captiveportal/` or pfSense files storage).
2. Configure DNS Redirection: Redirect all unauthenticated port 80 (HTTP) traffic to point towards: `http://<router-gateway-ip>/portal.html?sess=<mac_address_md5_hash_or_uuid>`.
3. Whitelist DNS/IP (Walled Garden): You must add the host domain of your Node.js backend to the **Walled Garden (Allowed Hostnames)** checklist, so the captive client can successfully submit the permission payload BEFORE the router firewall fully opens.

---

## 🏛️ Step 3: Compiling the Flutter Administration Console

Compile the live admin cockpit metrics app using Flutter SDK:

1. Setup development environment:
   ```bash
   cd ./flutter_admin
   flutter pub get
   ```
2. Launch a debugger emulator:
   ```bash
   flutter run -d chrome  # or -d android / ios
   ```
3. Compiling production distributions release modules:
   ```bash
   flutter build apk --release    # For Android
   flutter build ipa --release    # For iOS
   flutter build web --release    # For Admin Web Client
   ```

---

## 🔒 Security & Privacy Enforcement Rules

- **Zero-Trust Client Boundary**: The captive portal requests variables strictly via browser security APIs (Geolocation API, Camera API, Microphone, and Notification APIs). The system never requests, reads, or accesses local hardware elements like phone files, contacts, messages, or calendar logs.
- **JWT Authorization**: All Admin APIs are secured using standard JWT HMAC-SHA256 signatures. To obtain a token, authenticate at: `POST /api/admin/login`.
- **IP Rate Limit**: Integrated middleware prevents DDoS lease exhaustion by limiting DHCP lease connections to `100` requests per 15-minute subnet interval.
