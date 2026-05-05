# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run

```bash
# Requires Java 17 — use the JDK IntelliJ downloaded:
export JAVA_HOME=/home/dangln/.jdks/ms-17.0.16
export PATH=$JAVA_HOME/bin:$PATH

# Build (skip tests)
mvn clean package -DskipTests

# Run (production — requires MongoDB env vars)
MONGO_HOST=... MONGO_USERNAME=... MONGO_PASSWORD=... MONGO_DATABASE=... mvn spring-boot:run

# Run (dev mode — stub camera + seed data; seeds admin/admin123 user)
MONGO_HOST=... MONGO_USERNAME=... MONGO_PASSWORD=... MONGO_DATABASE=... mvn spring-boot:run -Dspring-boot.run.profiles=dev

# Run tests
mvn test
```

Requires Java 17. The system default is Java 11 — always set `JAVA_HOME` before running Maven.

## Docker

```bash
# First time setup
cp .env.example .env
# Edit .env with real values

# Build and run
docker compose up -d --build

# Logs
docker compose logs -f app
```

See `.env.example` for required environment variables.

## Environment Variables

All credentials are externalized — never hardcoded in committed files.

`MongoConfig` builds the connection URI from individual parts and URL-encodes special characters automatically (no manual encoding needed).

| Variable | Default | Description |
|---|---|---|
| `MONGO_HOST` | `localhost` | MongoDB host |
| `MONGO_PORT` | `27017` | MongoDB port |
| `MONGO_USERNAME` | `ivacamadmin` | MongoDB username |
| `MONGO_PASSWORD` | — | MongoDB password (special chars safe, auto-encoded) |
| `MONGO_DATABASE` | `ivacamdb` | MongoDB database name |
| `MONGO_AUTH_DATABASE` | `ivacamdb` | MongoDB auth source database |
| `APP_IMAGE` | `employee-sync-service:latest` | Docker image to run (docker-compose) |
| `APP_PORT` | `8080` | Host port to bind (docker-compose) |

## Architecture

The service pushes employee face data to IVA camera devices. A sync job fans out across all devices in a group, paging through employees in batches and sending face data via HTTP.

### Request flow — Sync

```
POST /api/sync/employee          { groupId, departmentId }
  → SyncOrchestrator.createJob()   — persists SyncJob (ACCEPTED) to MongoDB
  → SyncOrchestrator.runSync()     — @Async on "taskExecutor" thread pool
      → per device (max 5 concurrent via Semaphore):
          DeviceSyncWorker.process()
            → GroupDeviceIVARepository.findByGroupIdAndDeviceId()
            → if camAppAddr null/empty → skip
            → if isMqttServer() → skip (MQTT disabled for now)
            → HttpDeviceHandler.acquireToken()  — called ONCE per device session
            → loop: EmployeePageReader.nextPage()  — keyset pagination (page size 10)
                    HttpDeviceHandler.handle(..., token)  — returns int (success count)
                    ResultApplier.markOne()  — upserts FaceDepotEmployee
            → HttpDeviceHandler.fetchPersonPids(..., token)  — /person/list verification
            → ResultApplier.markOne() per employee based on device ground truth

GET /api/sync/employee/job/{jobId}   — poll SyncJob status (includes deviceIds list)
```

### Request flow — Delete

```
POST /api/sync/employee/delete   { groupId, departmentId }
  → DeleteOrchestrator  — same structure as SyncOrchestrator
      → per device:
          DeviceDeleteWorker.process()
            → if camAppAddr null/empty → skip
            → if isMqttServer() → skip
            → loop: EmployeePageReader.nextPage()
                    HttpDeviceHandler.handleDelete(..., token)
                    ResultApplier.markDeleted() / markOne(..., false)
```

### Single-employee operations

```
POST /api/sync/employee/person/resync   { employeeId, deviceId }
POST /api/sync/employee/person/delete   { employeeId, deviceId }
```

Backed by `SyncPersonController`. Looks up `DeviceIVA` via `MongoTemplate` with ObjectId fallback (production `_id` is ObjectId; dev-seeded `_id` is plain String). Resync has 3-retry exponential backoff (2s → 4s).

### HTTP camera protocol (`HttpDeviceHandler`)

All calls go to `http://{GroupDeviceIVA.camAppAddr}/cgi-bin/jvsweb.cgi?cmd=parameter`.

1. **Login** — `POST { uri: "/system/account/login_in", param: { username, password } }`  
   → reads `result.access_token`; `code == 0` means success  
   → called via `acquireToken()` — **once per device per sync session**
2. **Add person** — `POST` with `access_token` header and `{ uri: "/person/add", param: { pid, name, gender, age, department, photo, category } }`  
   → `code == 0` or body contains `"uuid already exists"` → success  
   → other codes → stored as `errorMessage` in `FaceDepotEmployee`
3. **Delete person** — `POST { uri: "/person/delete", param: { pid } }`  
   → `code == 0` means success
4. **List persons** — `POST { uri: "/person/list", param: { channelid, page_num, page_size } }`  
   → paginated; used after all `/person/add` calls as ground truth verification  
   → matches by `pid` field (= `username`); also checks `name` field as fallback

Token is fetched once in `DeviceSyncWorker.process()` and passed to all subsequent calls (`handle`, `handleDelete`, `fetchPersonPids`). Camera credentials are currently hardcoded in `HttpDeviceHandler.acquireToken()`.

Avatar photos are fetched via `URLConnection` (not RestTemplate) to avoid extra headers that break S3 pre-signed URLs (`X-Amz-SignedHeaders=host`).

### Verification logic (`/person/list`)

After all `/person/add` calls complete, `DeviceSyncWorker` calls `fetchPersonPids()` to get the ground truth list from the device. For each `pid` in the device list, it looks up the matching employee by `username == pid`. Only employees found this way are marked `sync=true`; the rest are marked `sync=false` with error message `"Không có trong danh sách thiết bị sau khi đồng bộ"`.

### Retry logic

`DeviceHandler.handle()` returns `int`:
- `>= 0` → success count (no retry)
- `-1` → fatal error → retry up to 5× with exponential backoff (2s → 4s → 8s → 16s → 32s)

Single-employee resync (`SyncPersonController`): up to 3 retries (2s → 4s).

Individual employee failures within a batch do NOT trigger retry — recorded immediately via `ResultApplier.markOne(..., errorMessage)`.

### MQTT

MQTT is **disabled**. Devices with `GroupDeviceIVA.isMqttServer() == true` are skipped.  
`MqttDeviceHandler` exists but is not wired — topic/payload structure needs confirmation with team.

### MongoDB collections

| Collection | Model | Key fields |
|---|---|---|
| `Employee` | `Employee` | `groupId`, `department` (mapped as `departmentId`), `msnv` (mapped as `maNV`), `username`, `avatarFile`, `faceFeatures` (List) |
| `DeviceIVA` | `DeviceIVA` | `groupId`, `ipDevice`, `camUsername`, `camPassword` |
| `GroupDeviceIVA` | `GroupDeviceIVA` | `groupId`, `deviceId`, `camAppAddr`, `mqttServer` |
| `SyncJob` | `SyncJob` | `status: ACCEPTED → IN_PROGRESS → COMPLETED / FAILED`, `deviceIds` (List) |
| `FaceDepotEmployee` | `FaceDepotEmployee` | `deviceId`, `employeeId`, `sync` (Boolean), `errorMessage`, `lastModified` |
| `Group` | `Group` | `id`, `name`, `ancestorIds` (List) — used for group tree traversal |
| `User` | `User` | `username`, `password` (PBKDF2 hash), `groupId`, `groupAncestorIds` |
| `UserSession` | `UserSession` | `userId`, `username`, `remoteAddress`, `userAgent`, `createDate`, `lastModified` |

**Important field mappings** (DB name ≠ Java field name):
- `Employee.department` → Java field `departmentId` (`@Field("department")`)
- `Employee.msnv` → Java field `maNV` (`@Field("msnv")`)

**FaceDepotEmployee.sync semantics**: `null` = PENDING, `true` = SUCCESS, `false` = FAILED.

**Keyset pagination**: `EmployeePageReader` paginates on `_id` as plain String comparison.  
Employee `_id` values are 32-char UUID strings, not 24-char MongoDB ObjectIds.  
Index required: `{ groupId: 1, department: 1, _id: 1 }`.

**DeviceIVA._id type**: production devices have auto-generated ObjectId `_id`. `SyncPersonController.resolveDevice()` tries `new ObjectId(deviceId)` first, falls back to String — handles both production and dev-seeded devices.

### GroupDeviceIVA lookup

`DeviceSyncWorker` and `DeviceDeleteWorker` look up `GroupDeviceIVA` by `{ groupId, deviceId }` where `deviceId` equals `DeviceIVA._id`. Missing `deviceId` in the document causes the worker to silently skip the device.

### HTTP timeouts

Configured in `application.yml` under `http.client`:
- `connect-timeout-ms: 5000`
- `read-timeout-ms: 10000`

Avatar fetch uses separate hardcoded timeouts (5s connect / 10s read) via `URLConnection`.

### Status UI

`GET /sync-status.html` — browser UI for triggering sync/delete jobs and viewing per-employee results.

Features:
- Trigger sync or delete job by `groupId` + optional `departmentId`
- Poll job status every 2s until COMPLETED/FAILED
- Device dropdown populated from `GET /api/sync/employee/devices?groupId=`
- Per-employee table with status badges (SUCCESS / FAILED / PENDING), error messages, last updated time
- **Sync lại** button for FAILED and PENDING employees (calls `/api/sync/employee/person/resync`)
- **Xóa** button for SUCCESS employees (calls `/api/sync/employee/person/delete`)
- PENDING employees use the currently selected `deviceId` from dropdown (no FaceDepotEmployee record yet)

Backed by `SyncStatusController`: `GET /api/sync/status?groupId=&deviceId=&departmentId=`  
When `deviceId` is provided, queries `FaceDepotEmployee` by device. When omitted, merges across all devices (best status wins: true > false > null).

### Authentication

Session-based auth via `SESSION_TOKEN` cookie (httpOnly, path=/, maxAge=86400s).

`SessionAuthFilter` is registered at order 1 and covers `/api/*` and `/sync-status.html`:
- `/api/auth/login` and `/api/auth/logout` are always allowed through
- Unauthenticated HTML requests → redirect to `/login.html`
- Unauthenticated API requests → `401 { "error": "Phiên đăng nhập hết hạn" }`

Endpoints:
```
POST /api/auth/login    { username, password } → sets SESSION_TOKEN cookie
POST /api/auth/logout                          → clears SESSION_TOKEN cookie
```

Password storage: PBKDF2-HMAC-SHA1, stored as `"iterations:salt_hex:hash_hex"` in the `User.password` field.  
`AuthService.createUser()` generates the hash; `AuthService.validate(token)` looks up `UserSession` by token.

## Dev profile (`--spring.profiles.active=dev`)

- Replaces `RestTemplate` with `CameraStubInterceptor` — intercepts all camera HTTP calls, returns fixed responses
- Stubs: login → `dev-stub-token`; `/person/add` → success; `/person/list` → 4 dev pids; `/person/delete` → success
- Seeds MongoDB with 2 devices (`device-001`/`group-001`, `device-002`/`group-002`), 4 employees, and a group tree
- Dev seed uses 24-char hex IDs for employees
- `GroupDeviceIVA` in seed **must** have `deviceId` set to match `DeviceIVA._id`
- Seeds a default user `admin / admin123` into the `User` collection (only if collection is empty)

## TODOs

- [ ] **Credentials**: `HttpDeviceHandler.acquireToken()` hardcodes `admin / 7c1488b6367a399d05b6fb00a6b5751d` — should come from `DeviceIVA.camUsername` / `camPassword`
- [ ] **MQTT**: Confirm topic format and payload structure with team, then re-enable `MqttDeviceHandler`
- [ ] **faceFeatures**: `Employee.faceFeatures` is loaded but not yet sent to camera — `photo` field in `/person/add` currently sends only avatar image
- [ ] **Status UI pagination**: `SyncStatusController` loads all employees into memory — add server-side pagination for large groups
