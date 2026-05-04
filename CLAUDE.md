# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run

```bash
# Requires Java 17 — use the JDK IntelliJ downloaded:
export JAVA_HOME=/home/dangln/.jdks/ms-17.0.16
export PATH=$JAVA_HOME/bin:$PATH

# Build (skip tests)
mvn clean package -DskipTests

# Run (production DB)
mvn spring-boot:run

# Run (dev mode — stub camera + seed data)
mvn spring-boot:run -Dspring-boot.run.profiles=dev

# Run tests
mvn test
```

Requires Java 17. The system default is Java 11 — always set `JAVA_HOME` before running Maven.

## MongoDB

Production DB: `mongodb://ivacamadmin:ViettelRD%21%40%23%24@localhost:27017/ivacamdb?authSource=ivacamdb`  
Configured directly in `application.yml` (no env var needed).

## Architecture

The service pushes employee face data to IVA camera devices. A sync job fans out across all devices in a group, paging through employees in batches and sending face data via HTTP.

### Request flow

```
POST /api/sync/employee          { groupId, departmentId }
  → SyncOrchestrator.createJob()   — persists SyncJob (ACCEPTED) to MongoDB
  → SyncOrchestrator.runSync()     — @Async on "taskExecutor" thread pool
      → per device (max 5 concurrent via Semaphore):
          DeviceSyncWorker.process()
            → GroupDeviceIVARepository.findByGroupIdAndDeviceId()
            → if isMqttServer() → skip (MQTT disabled for now)
            → EmployeePageReader.nextPage()   — keyset pagination (page size 10)
            → HttpDeviceHandler.handle()      — returns int (success count)
            → ResultApplier.markOne()         — upserts FaceDepotEmployee with sync status + errorMessage

GET /api/sync/employee/job/{jobId}       — poll SyncJob status
GET /api/sync/status?groupId=&deviceId=&departmentId=  — per-employee sync status UI API
```

### HTTP camera protocol (`HttpDeviceHandler`)

All calls go to `http://{GroupDeviceIVA.camAppAddr}/cgi-bin/jvsweb.cgi?cmd=parameter`.

1. **Login** — `POST` with `{ uri: "/system/account/login_in", param: { username, password } }`  
   → reads `result.access_token`; `code == 0` means success
2. **Add person** — `POST` with `access_token` header and `{ uri: "/person/add", param: { pid, name, gender, age, department, photo, category } }`  
   → `code == 0` means success; any other `code` is stored as `errorMessage` in `FaceDepotEmployee`

Credentials are currently hardcoded: `admin / 7c1488b6367a399d05b6fb00a6b5751d`.

Avatar photos are fetched via `URLConnection` (not RestTemplate) to avoid adding extra headers that break S3 pre-signed URLs (`X-Amz-SignedHeaders=host`).

### Retry logic

`DeviceHandler.handle()` returns `int`:
- `>= 0` → number of successfully synced employees (no retry)
- `-1` → fatal error (e.g. token fetch failed) → retry up to 5× with exponential backoff (2s → 4s → 8s → 16s → 32s)

Individual employee failures within a batch do NOT trigger a retry — they are recorded immediately via `ResultApplier.markOne(..., errorMessage)`.

### MQTT

MQTT is **disabled**. Devices with `GroupDeviceIVA.isMqttServer() == true` are skipped with a log message.  
`MqttDeviceHandler` exists but is not wired — topic/payload structure needs confirmation with team.

### MongoDB collections

| Collection | Model | Key fields |
|---|---|---|
| `Employee` | `Employee` | `groupId`, `department` (mapped as `departmentId`), `msnv` (mapped as `maNV`), `username`, `avatarFile`, `faceFeatures` (List) |
| `DeviceIVA` | `DeviceIVA` | `groupId`, `ipDevice` |
| `GroupDeviceIVA` | `GroupDeviceIVA` | `groupId`, `deviceId`, `camAppAddr`, `mqttServer` |
| `SyncJob` | `SyncJob` | status: `ACCEPTED → IN_PROGRESS → COMPLETED / FAILED` |
| `FaceDepotEmployee` | `FaceDepotEmployee` | `deviceId`, `employeeId`, `sync` (Boolean), `errorMessage` |

**Important field mappings** (DB name ≠ Java field name):
- `Employee.department` → Java field `departmentId` (`@Field("department")`)
- `Employee.msnv` → Java field `maNV` (`@Field("msnv")`)

**Keyset pagination**: `EmployeePageReader` paginates on `_id` as plain String comparison (NOT `new ObjectId()`).  
Employee `_id` values are 32-char UUID strings, not 24-char MongoDB ObjectIds.  
Index required: `{ groupId: 1, department: 1, _id: 1 }`.

### GroupDeviceIVA lookup

`DeviceSyncWorker` looks up `GroupDeviceIVA` by `{ groupId, deviceId }` where `deviceId` equals `DeviceIVA._id`.  
Both fields must be set in the document — missing `deviceId` causes the worker to silently skip the device.

### HTTP timeouts

Configured in `application.yml` under `http.client`:
- `connect-timeout-ms: 5000`
- `read-timeout-ms: 10000`

Avatar fetch uses separate hardcoded timeouts (5s connect / 10s read) via `URLConnection`.

### Status UI

`GET /sync-status.html` — browser UI showing per-employee sync results.  
Backed by `GET /api/sync/status?groupId=&deviceId=&departmentId=` (`SyncStatusController`).  
Displays: employee name, maNV, username, status badge (SUCCESS / FAILED / PENDING), error message, last updated time.

## Dev profile (`--spring.profiles.active=dev`)

- Replaces `RestTemplate` with a stub that intercepts all camera HTTP calls and returns fixed success responses
- Seeds MongoDB with 1 device (`device-001`, `group-001`) and 3 employees
- Dev seed uses 24-char hex IDs for employees to be compatible with any ObjectId-based tooling
- `GroupDeviceIVA` in seed **must** have `deviceId` set to match `DeviceIVA._id`

## TODOs

- [ ] **Credentials**: `HttpDeviceHandler` hardcodes `admin / 7c1488b6367a399d05b6fb00a6b5751d` — should come from `DeviceIVA.camUsername` / `camPassword`
- [ ] **MQTT**: Confirm topic format and payload structure with team, then re-enable `MqttDeviceHandler`
- [ ] **faceFeatures**: `Employee.faceFeatures` is loaded but not yet sent to camera — the `photo` field in `/person/add` currently sends only the avatar image; face feature vectors are a TODO
- [ ] **Status UI pagination**: `SyncStatusController` loads all employees into memory — add server-side pagination for large groups
- [ ] **Sync status page**: add auto-refresh and link from job status response
