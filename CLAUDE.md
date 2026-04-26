# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run

```bash
# Build (skip tests)
mvn clean package -DskipTests

# Run
mvn spring-boot:run

# Run tests
mvn test

# Run a single test class
mvn test -Dtest=ClassName
```

Requires Java 17, a running MongoDB on `localhost:27017`, and (for MQTT devices) an MQTT broker on `localhost:1883`.

## Architecture

The service pushes employee face data to IVA camera devices. A sync job fans out across all devices in a group, paging through employees in batches and sending face data via either HTTP or MQTT depending on the device's group configuration.

### Request flow

```
POST /api/sync/employee
  → SyncOrchestrator.createJob()   — persists SyncJob (status: ACCEPTED) to MongoDB
  → SyncOrchestrator.runSync()     — @Async, runs on "taskExecutor" thread pool
      → per device (max 5 concurrent via Semaphore):
          DeviceSyncWorker.process()
            → EmployeePageReader.nextPage()   — keyset pagination (page size 10) on Employee collection
            → DeviceHandler.handle()          — HttpDeviceHandler or MqttDeviceHandler
            → ResultApplier.apply()           — upserts FaceDepotEmployee sync status
GET /api/sync/employee/job/{jobId}  — polls SyncJob status
```

### Protocol routing

`GroupDeviceIVA.isMqttServer()` determines which handler is used:
- **HTTP** (`HttpDeviceHandler`): multipart POST to `http://{device.ipDevice}/api/face/add` — success determined by `status == "Add face successfully"`
- **MQTT** (`MqttDeviceHandler`): publishes to `device/{deviceId}/face/add`, waits up to 10 s on response topic — success determined by `message` containing `"Faces added successfully"`

Both handlers are retried up to 5 times with exponential backoff starting at 2 s (2s → 4s → 8s → 16s → 32s).

### MongoDB collections

| Collection | Model | Purpose |
|---|---|---|
| `Employee` | `Employee` | Source employee records; queried by `groupId` / `departmentId` |
| `DeviceIVA` | `DeviceIVA` | Camera devices; queried by `groupId` |
| `GroupDeviceIVA` | `GroupDeviceIVA` | Device group config; `isMqttServer` flag drives protocol choice |
| `SyncJob` | `SyncJob` | Job state: `ACCEPTED → IN_PROGRESS → COMPLETED / FAILED` |
| `FaceDepotEmployee` | `FaceDepotEmployee` | Per-(device, employee) sync result; upserted by `ResultApplier` |

`EmployeePageReader` requires a compound index `{ groupId: 1, _id: 1 }` on the Employee collection for efficient keyset pagination.

### Known TODOs in the code

- `HttpDeviceHandler`: actual multipart face data (faceFeatures, image bytes) not yet added to `buildFormData()`
- `MqttDeviceHandler`: MQTT topic format and payload structure (`buildPayload`, `buildPublishTopic`) need confirmation with team
- Both handlers have a `// TODO: confirm` comment on the endpoint/topic path
