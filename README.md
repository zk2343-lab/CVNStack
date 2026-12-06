<!-- AI-assisted. -->

# CVNStack

Waitlist Management Service for COMS W4156. Client applications create a waitlist, add prioritized entries, and move those entries from waiting to called, served, or cancelled. The API contract follows the team proposal (*Waitlist Management Service — CVNStack Proposal*) with the MVP deviations listed below.

Team: Zengxiaoran Kang (zk2343-lab), Ding Wang (wdingding0924-ux), Yoongu Kang (ygkang-cu).

Tasks live on the project board: <https://github.com/users/zk2343-lab/projects/1/views/1>

No third-party source is copied into this repository. Libraries come from Maven Central.

## Prerequisites

Install JDK 21 and Maven 3.9 or newer. `java -version` must report 21. If `mvn -version` shows a different Java, set `JAVA_HOME` to the JDK 21 home and run Maven again.

Tests also require a running Docker-compatible runtime. Testcontainers starts isolated
`redis:7.4-alpine` and `postgres:16-alpine` containers and removes them after testing.
No separately installed database servers are needed for tests. Tests are not skipped when
Docker is unavailable.

With rootless Docker on Linux, set these in the shell that runs Maven:

```bash
export DOCKER_HOST="unix:///run/user/$(id -u)/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/run/user/$(id -u)/docker.sock"
```

```bash
git clone https://github.com/zk2343-lab/CVNStack.git
cd CVNStack
```

## Build, test, style, coverage

[API equivalence partitions and test mappings](docs/equivalence-partitions.md)

- [Unit tests](src/test/java) cover domain rules, response objects, and isolated adapters.
- [Class and integration tests](src/test/class-and-integration) cover service behavior,
  HTTP endpoints, and integration with PostgreSQL, Redis, and webhook receivers.

Both folders run under `mvn test` and `mvn verify`. Checkstyle scans both.

| Goal | Command | Tool / path |
| --- | --- | --- |
| Compile and package | `mvn -DskipTests package` | Maven |
| Unit, class, and integration tests | `mvn test` | JUnit 5, Mockito, REST Assured, Testcontainers |
| Style check | `mvn checkstyle:check` | Checkstyle, `config/checkstyle/checkstyle.xml` (Google Java Style) |
| Full verification | `mvn verify` | Tests, Checkstyle, SpotBugs, and the 80% JaCoCo branch gate. Fresh HTML is generated in `target/site/jacoco/`. |
| Clean Checkstyle report | committed under `reports/checkstyle/` | `mvn checkstyle:checkstyle antrun:run@print-checkstyle-report` writes HTML and prints a `file://` link |

```bash
mvn test
mvn checkstyle:check
mvn verify
```

Runnable jar after package: `target/cvnstack-0.1.0-SNAPSHOT.jar`.

### Static analysis and CI

Run the analyzer from the repository root with JDK 21.

```sh
mvn -DskipTests compile spotbugs:check
```

`mvn verify` runs the tests, enforces at least 80% JaCoCo branch coverage, and runs
Checkstyle and SpotBugs. JaCoCo generates `target/site/jacoco/index.html`. The
[checked-in coverage report](reports/jacoco/index.html) is also available.

See the [SpotBugs before-and-after report](reports/spotbugs/README.md).

See [CI and branch protection](reports/ci/README.md) and the
[manual Cloud Run deployment guide](docs/gcp.md#4-cloud-run-deployment-issue-45).

## Start

```bash
mvn spring-boot:run
```

Or after a package:

```bash
java -jar target/cvnstack-0.1.0-SNAPSHOT.jar
```

The process listens on `PORT` (default 8080). `GET /health` returns 200 and `{"status":"UP"}`. Stop with Ctrl-C.

The app uses `PostgresWaitlistStorage` and `RedisCacheStorage`. Local defaults are
`localhost:5432/cvnstack` and Redis `localhost:6379`. Override them with `DATABASE_URL`,
`DATABASE_USERNAME`, `DATABASE_PASSWORD`, `REDIS_HOST`, and `REDIS_PORT`. Hosts
come from those variables. To start both stores and the packaged image together, use
`docker compose up -d` ([local compose and image](#local-compose-and-image-issue-38)).

### Request-flow visualizer

With the app running, open http://localhost:8080/visualizer.html . Markup,
styles, and behavior live in `visualizer.html`, `visualizer.css`, and
`visualizer.js`. Each HTTP action is independent: click **Send this request**
to fire one call, watch the flow animate, and see the live PostgreSQL and Redis
tables. A preset only preloads a set of those actions with sample JSON; it does
not run them. The **DEV** key wipes every waitlist and entry from PostgreSQL
and flushes Redis so a scenario can start over.

```bash
scripts/visualize-data-flow.sh          # open the visualizer
scripts/visualize-data-flow.sh live     # start local stores, run presets, write a report
```

The live report is written to `target/data-flow-report.html` and is not committed.

## Layout

Single Maven module. Flat packages under `com.cvnstack`:

```text
pom.xml
README.md
.gitignore
config/checkstyle/checkstyle.xml
reports/checkstyle/
src/
  main/
    java/com/cvnstack/
      WaitlistApplication.java
      controller/  # HTTP API request handlers (ResponseEntity)
      service/     # app services, WaitlistStorage / CacheStorage
      model/       # entities + modeling rules
        response/  # HealthResponse, ErrorResponse, later API bodies
      error/       # ErrorCode, ApiException, ControllerAdvice
    resources/
      application.properties
  test/
    java/com/cvnstack/
      controller/
      service/
      model/
      error/
```

There is no production in-memory store. Mocks and fakes stay in unit tests.
`RedisCacheStorageTest` uses an actual Redis container. `StoreConsistencyTest` starts
PostgreSQL and Redis together and exercises add, patch, delete, serve-next, cache
rebuild, and overlapping serve-next.

### Quality and data tools (names and config)

| Tool | Role | Where configured |
| --- | --- | --- |
| Checkstyle | Google Java Style (2-space indent, 100-char lines) | `config/checkstyle/checkstyle.xml`, root `pom.xml` plugin |
| JUnit 5 | Unit tests | root `pom.xml` dependency |
| Mockito | Mocks in unit tests | root `pom.xml` dependency |
| REST Assured | HTTP API tests | root `pom.xml` dependency |
| JaCoCo | Branch coverage (**81.23%** in the committed report, 80% gate) | `pom.xml` plugin; committed report [`reports/jacoco/index.html`](reports/jacoco/index.html) |
| Flyway | Schema migrations | `src/main/resources/db/migration/` |
| Testcontainers | Isolated PostgreSQL and Redis in tests | root `pom.xml`, `StoreConsistencyTest` |

## Local stores and GCP

PostgreSQL is the source of truth. Redis holds the waiting-order sorted set, the serve-next lock, and a read cache of entry payloads.

### Redis storage (issue #19)

`service.RedisCacheStorage` implements the existing `CacheStorage` interface.
`CacheConsistencyService` is the issue #20 coordinator: mutations commit to PostgreSQL
first, then refresh Redis. A Redis failure deletes that waitlist's rank and entry keys.

- `replaceWaitingOrder` receives ids already sorted by `WaitingOrder`: higher priority first,
  then earlier insertion. The Sorted Set score is the zero-based index in that list.
  Redis reads ascending scores; public positions still start at 1.
- The ready key stores the expected waiting count. This distinguishes an uncached queue from a
  cached empty queue and detects a missing rank key.
- Entry Hashes store `id`, `waitlistId`, `name`, `priority`, `status`, `insertedAt`, and `calledAt`.
  `calledAt` is optional; cached entries written before this field was added remain readable.
  Position and wait estimates are not cached inside the entry payload.
- `deleteEntry` removes only the entry payload. The caller separately replaces or invalidates
  waiting order when a mutation changes it.
- `invalidateWaitlist` removes that waitlist's order and all its cached entries, not its lock
  or another waitlist's data. A per-waitlist Set tracks entry cache keys; no global key scan is used.
- Keys start with `cvnstack:waitlist:<encoded-id>:`. Each id component uses URL-safe Base64
  without padding, so ids containing separators do not collide.

Configure the application through Spring properties or their environment-variable equivalents:

```properties
spring.data.redis.host=localhost
spring.data.redis.port=6379
```

Serve locks have a unique owner token and expire after 30 seconds. Release checks the
token atomically before deleting the lock. Acquire and release must use the same adapter instance
and thread, normally in a `try` / `finally` block. Locks are not reentrant or automatically renewed.
Contention returns `false`; Redis failures propagate to the caller rather than returning stale data.
A lock can expire during a long operation, so serve-next still uses
`callEntryIfWaiting` to prevent claiming an entry twice.

Lua scripts keep related Redis changes atomic. References:
[Spring Data Redis scripting](https://docs.spring.io/spring-data/redis/reference/redis/scripting.html),
[Redis lock ownership](https://redis.io/docs/latest/develop/clients/patterns/distributed-locks/),
[Sorted Set scores](https://redis.io/docs/latest/commands/zadd/).

### Consistency rules (issue #20)

1. Mutations are write-through: commit the PostgreSQL row first, then write the new Redis state.
2. If the Redis update fails, delete that waitlist's rank key and the entry cache key so the next read rebuilds from the database.
3. Redis must not be the only copy of waitlist or entry data.
4. A missing rank or entry key is rebuilt from PostgreSQL before the HTTP response.
5. `serve-next` takes the lock, updates `WAITING` to `CALLED` only if the row is still `WAITING`, writes the called entry through to Redis, then removes that member from the waiting order.

### Local compose and image (issue #38)

`docker-compose.yml` starts PostgreSQL 16, Redis 7.4, and the service image.
`Dockerfile` builds that image from the Spring Boot jar for `linux/amd64`, which
is the architecture Cloud Run runs. The container is given the same keys Cloud
Run will set. Java reads those variables (with local defaults only when a
variable is unset). Compose service names stay in the compose file. The image
sets `VERIFY_STORES=true`, so startup pings Redis after Flyway migrates
PostgreSQL. It listens on `0.0.0.0` and `PORT`, and the JVM heap follows the
container memory limit.

```bash
docker compose up -d
curl -s http://localhost:8080/health
```

`GET /health` returns 200 and `{"status":"UP"}` once the process is serving.
Flyway applies `src/main/resources/db/migration/` on startup, so PostgreSQL must
be up. `GET /debug/stores` reads both PostgreSQL and Redis. Stop with
`docker compose down`.

| Key | Compose value for the app container | Spring property |
| --- | --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://postgres:5432/cvnstack` | `spring.datasource.url` |
| `DATABASE_USERNAME` | `cvnstack` | `spring.datasource.username` |
| `DATABASE_PASSWORD` | `cvnstack` | `spring.datasource.password` |
| `REDIS_HOST` | `redis` | `spring.data.redis.host` |
| `REDIS_PORT` | `6379` | `spring.data.redis.port` |
| `PORT` | `8080` | `server.port` |
| `REDIS_PASSWORD` | unset | `spring.data.redis.password` |
| `REDIS_SSL` | `false` | `spring.data.redis.ssl.enabled` |
| `REDIS_CA_CERT` | unset | Memorystore server CA PEM path |
| `VERIFY_STORES` | `true` in the image | ping Redis during startup |
| `DATABASE_POOL_SIZE` | `5` | Hikari maximum pool size |

Ports `5432`, `6379`, and `8080` are published on the host. A `java -jar` process
on the host can keep the `localhost` defaults. The app container uses the Compose
service names in the table, because Compose sets those keys. Memorystore AUTH
sets `REDIS_PASSWORD`. In-transit encryption sets `REDIS_SSL=true`,
`REDIS_PORT=6378`, and `REDIS_CA_CERT` to the mounted server CA.

### Cloud SQL and Memorystore

Use the same property keys. A private-IP JDBC URL works when the Cloud Run
service can reach that address. For the Cloud SQL Java connector, set
`DATABASE_URL` to a socket-factory URL. The `postgres-socket-factory` library is
on the classpath. `cloudSqlRefreshStrategy=lazy` avoids background refreshes
while Cloud Run is throttling CPU. The connector still needs a network path
(VPC connector or Direct VPC egress) and Application Default Credentials.

```text
jdbc:postgresql:///cvnstack?cloudSqlInstance=PROJECT:REGION:INSTANCE&socketFactory=com.google.cloud.sql.postgres.SocketFactory&ipTypes=PRIVATE&cloudSqlRefreshStrategy=lazy
```

`DATABASE_USERNAME` and `DATABASE_PASSWORD` stay separate. Cloud Run can inject
the password from Secret Manager. Memorystore still uses `REDIS_HOST` and
`REDIS_PORT`.

### Cloud component relationships

The two restaurant clients are separate Cloud Run machines, but they share one
waitlist service and one pair of managed stores. A browser opens a client page;
the client then calls the service over HTTPS and sends `X-Client-Instance` so
the service can attribute each row to the client copy that created it.

```mermaid
flowchart LR
  Browser["Browser or laptop"] -->|HTTPS page| ClientA["Cloud Run: cvnstack-client-a<br/>Client A · us-central1"]
  Browser -->|HTTPS page| ClientB["Cloud Run: cvnstack-client-b<br/>Client B · us-east1"]

  ClientA -->|HTTPS JSON API<br/>X-Client-Instance: gcp-client-a| Service["Cloud Run: cvnstack-service<br/>Waitlist API · us-central1"]
  ClientB -->|HTTPS JSON API<br/>X-Client-Instance: gcp-client-b| Service

  Service -->|reads DB password| Secret["Secret Manager: cvnstack-db-password"]
  Service -->|private IP access| Connector["Serverless VPC Access<br/>cvnstack-connector"]

  Connector --> VPC["VPC: cvnstack"]
  VPC --> Postgres["Cloud SQL PostgreSQL 16<br/>cvnstack-pg"]
  VPC --> Redis["Memorystore Redis 7.2<br/>cvnstack-redis"]

  Build["Local Maven and Docker build"] -.->|push image| Registry["Artifact Registry<br/>cvnstack"]
  Registry -.->|deploy| ClientA
  Registry -.->|deploy| ClientB
  Registry -.->|deploy| Service
```

| GCP resource | Name and location | How CVNStack uses it | Main relationship |
| --- | --- | --- | --- |
| Cloud Run | `cvnstack-client-a`, `us-central1` | Public host-stand page for Client A. | Browser -> Client A -> `cvnstack-service` |
| Cloud Run | `cvnstack-client-b`, `us-east1` | Public host-stand page for Client B. | Browser -> Client B -> `cvnstack-service` |
| Cloud Run | `cvnstack-service`, `us-central1` | Public waitlist API used by both clients. | Both clients -> service |
| Secret Manager | `cvnstack-db-password` | Supplies the database password to the service. | Service reads secret |
| Serverless VPC Access | `cvnstack-connector`, `us-central1` | Gives Cloud Run a private route into the VPC. | Service -> connector -> VPC |
| VPC | `cvnstack` | Private network for the managed stores. | Connector, Cloud SQL, and Memorystore |
| Cloud SQL | `cvnstack-pg`, PostgreSQL 16 | Source of truth for waitlists and entries. | Service -> VPC -> PostgreSQL |
| Memorystore | `cvnstack-redis`, Redis 7.2 | Waiting order, entry cache, and serve-next lock. | Service -> VPC -> Redis |
| Artifact Registry | `cvnstack`, `us-central1` | Stores the service and mocked-client container images. | Build -> registry -> Cloud Run |

The live managed deployment (Cloud Run + Cloud SQL PostgreSQL 16 + Memorystore
Redis 7.2 + Secret Manager + Serverless VPC Access) is hosted at
`https://cvnstack-service-xgl4tzechq-uc.a.run.app`. Setup details, deployment
commands, architecture overview, and the repeatable mentor walkthrough live in
[`docs/gcp.md`](docs/gcp.md).

### Compute Engine starter

`infra/` is a Pulumi program that creates one Compute Engine VM and runs this
Compose stack on it. CDK for Terraform is archived, so Pulumi is the CDK-style
tool used here. The VM has no public address. Curl reaches the free
[sslip.io](https://sslip.io) site name on port `80` through a regional load
balancer. PostgreSQL and Redis stay on the VM. Commands are in
[`infra/README.md`](infra/README.md).

## Domain rules (MVP)

- Priority is an integer **1–5**. **5 is most urgent.** Default is **1**.
- Among `WAITING` entries, higher priority comes first, then earlier insertion time.
- Position starts at **1**. `entriesAhead` counts only `WAITING` entries ranked ahead.
  Responses that include `estimatedWaitTimeMinutes` report it in integer minutes.
- With valid completion history, multiply entries ahead by the waitlist's cumulative
  mean service duration and round up to whole minutes at the end. Four entries at
  45 seconds each give 3 minutes, and two at 40 seconds give 2. With zero samples,
  multiply entries ahead by the configured `processingTimePerEntryMinutes` fallback
  (two at 5 minutes give 10). The first entry has an estimate of 0. Estimates above
  2,147,483,647 are capped there.
- Position and estimate are **null** unless the entry is `WAITING`.
- Status: `WAITING` → `CALLED` → `SERVED`. `WAITING` or `CALLED` → `CANCELLED`. `SERVED` and `CANCELLED` are terminal.
- A successful `CALLED` → `SERVED` transition measures whole elapsed milliseconds from
  `calledAt` to completion and records the duration, total, and sample count atomically.
  A missing or future call time allows completion without a sample.
  Cancellations and repeated completions add no samples. History starts at zero after
  migration, with no durations backfilled for existing served rows. Deleting a served
  row keeps its recorded contribution.
- Priority changes only while `WAITING` or `CALLED`.
- Waitlist names are unique.

## Client instance identity (issue #40)

The service tells copies of the same client apart with the `X-Client-Instance` header.
Each running copy (for example one laptop) sends a stable id on every write. The
service stores that id on the waitlist or entry row in PostgreSQL and returns it as
`clientInstance` on reads. Two copies can share one waitlist; their ids stay distinct
on the rows they created.

Required on `POST /waitlists`, `POST /waitlists/{id}/entries`,
`PATCH /waitlists/{id}/entries/{entryId}`, `DELETE /waitlists/{id}/entries/{entryId}`,
and `POST /waitlists/{id}/serve-next`. Missing or blank is **400** `INVALID_REQUEST`.
GET routes do not require the header. Later mutations still send the header but do
not overwrite the stored creator.

## HTTP status and error body

Error body shape: `{ "error": "...", "message": "..." }` (`model.response.ErrorResponse`). Controllers return Spring `ResponseEntity`.

| Code | `error` value | When |
| --- | --- | --- |
| 200 | | Success |
| 204 | | Serve-next found nobody waiting |
| 400 | `INVALID_REQUEST` or `INVALID_STATE_TRANSITION` | Bad field, empty update, or illegal status change |
| 404 | `NOT_FOUND` | Missing waitlist or entry |
| 409 | `CONFLICT` | Waitlist name already exists |
| 422 | `CAPACITY_EXCEEDED` | Add would exceed `maxLength` |

## API endpoints

These routes match the proposal, plus `GET /waitlists/{id}` for the ordered board.
Routes that are not implemented return Spring's default 404, not the waitlist `NOT_FOUND` body.

### `POST /waitlists` (issue #4)

- **Input:** JSON with waitlist `name`, `maxLength`, and `processingTimePerEntryMinutes`;
  header `X-Client-Instance` required. The processing time is the configured fallback.
- **Success:** 200 with the assigned waitlist id, settings, and `clientInstance`.
- **Side effects:** Inserts the waitlist in PostgreSQL; may seed Redis structures.
- **Errors:** 400 invalid fields; 409 name already exists.

### `POST /waitlists/{id}/entries` (issue #5)

- **Input:** path `id`; JSON with entry `name` and optional `priority` (1–5, default 1);
  header `X-Client-Instance` required.
- **Success:** 200 with entry id, status `WAITING`, position, `estimatedWaitTimeMinutes`,
  and `clientInstance`. The estimate follows the shared ranking and estimate rules.
- **Side effects:** Inserts the entry; updates waiting order in Redis after PostgreSQL commit.
- **Errors:** 404 unknown waitlist; 400 invalid fields; 422 capacity exceeded.
- **Idempotency:** entry creates are **not** idempotent (see deviations).

### `GET /waitlists/{id}`

- **Input:** path `id`. No body.
- **Success:** 200 with waitlist settings, `clientInstance`, and `entries` in waiting
  order (higher priority first, then earlier insertion). Each entry includes
  `clientInstance`. Waiting entries use the shared estimate rule. Non-waiting entries
  follow, with `position` and estimate null.
- **Side effects:** none. A repeated get does not change stored data.
- **Errors:** 404 unknown waitlist; 400 invalid waitlist id.

### `GET /waitlists/{id}/entries/{entryId}` (issue #6)

- **Input:** path `id`, `entryId`. No body.
- **Success:** 200 with `waitlistId`, `entryId`, `status`, `priority`, `position`,
  `estimatedWaitTimeMinutes`, `clientInstance` (`position` / estimate null when not
  `WAITING`).
- **Side effects:** a missing entry or rank key is rebuilt into Redis from PostgreSQL.
- **Errors:** 404 waitlist or entry missing, or entry on another waitlist.
- **Implementation:** `EntryQueryService` reads through `CacheConsistencyService`.
  The waiting order gives the position. The shared estimate rule uses service history
  read from PostgreSQL even when the entry is already cached.

### `POST /waitlists/{id}/serve-next` (issue #7)

- **Input:** path `id`; header `X-Client-Instance` required. No body.
- **Success:** 200 with `waitlistId`, `entryId`, `status: "CALLED"`, `priority`, and
  `clientInstance`;
  **204** without a body when no waiting candidate can be claimed.
- **Side effects:** Takes the serve-next lock, records `CALLED` through a conditional
  database update, writes the called entry through to Redis, then removes that member
  from the waiting order. If the Redis update fails, the waitlist rank and entry keys
  are deleted. Empty and missing waitlists do not change records.
- **Errors:** 404 unknown waitlist.
- **Repeated requests:** Select the next waiting entry, not necessarily the same entry.
  Two overlapping calls claim two different entries, or one entry and HTTP 204.

`WaitlistStorage.callEntryIfWaiting` updates only a matching `WAITING` row, records
`calledAt`, and returns the updated entry after commit. The service skips a candidate
that another request has already claimed. `StoreConsistencyTest` runs both stores.

### `PATCH /waitlists/{id}/entries/{entryId}` (issue #8)

- **Input:** path ids; header `X-Client-Instance` required; JSON with optional
  `status` and/or `priority`. Empty body is 400 `INVALID_REQUEST`.
- **Success:** 200 with updated entry, position and the shared estimate when still waiting.
- **Side effects:** Persists status and priority. `CALLED` → `SERVED` records a valid
  sample under the shared rules above. Redis updates follow PostgreSQL commit.
- **Errors:** 404 missing waitlist/entry; 400 `INVALID_STATE_TRANSITION` or `INVALID_REQUEST`.

### `DELETE /waitlists/{id}/entries/{entryId}` (issue #9)

- **Input:** path ids; header `X-Client-Instance` required.
- **Success:** 200 confirming removal.
- **Side effects:** entry removed; waiting positions for remaining entries shift.
- **Errors:** 404 if waitlist/entry missing or already removed.

### Liveness

- `GET /health` → 200 `{"status":"UP"}`.

### `POST /waitlists/{waitlistId}/webhooks` (issue #49)

- **Input**. Path `waitlistId`, required `X-Client-Instance` header, and a JSON
  body with `url` (an absolute HTTP or HTTPS callback URL).
- **Success**. 200 with `waitlistId` and the saved `url`.
- **Side effects**. Saves one callback URL per waitlist in PostgreSQL. A later
  registration replaces the existing URL.
- **Errors**. 400 `INVALID_REQUEST` for a missing or blank client instance,
  an invalid waitlist ID, or a missing or invalid URL. 404 `NOT_FOUND` for
  an unknown waitlist.
- **Webhook events**. After PostgreSQL commits a successful serve-next, changed
  PATCH, or DELETE, the worker asynchronously POSTs `waitlistId`, `entryId`,
  `status`, and `clientInstance` from the initiating request. DELETE emits
  `DELETED`. Delivery failures leave the mutation response intact.

Delivery uses a five-second HTTP timeout and logs failures. The in-memory
queue can drop events when full or when the process stops. Deliveries can
arrive out of order and have no retry or deduplication protocol.

The worker blocks loopback, private, and several other non-public address ranges by
default and does not follow redirects. DNS can change between validation and
connection. Before accepting registrations from untrusted callers, enforce
outbound network controls that deny private, link-local, and metadata
destinations at connection time. Keep
`cvnstack.webhooks.allow-private-addresses` disabled in public deployments.

## Call order

### Correct walkthrough

1. `POST /waitlists` — create a waitlist.
2. `POST /waitlists/{id}/entries` — add one or more entries (higher priority optional).
3. `GET /waitlists/{id}` — read every entry in waiting order.
4. `GET /waitlists/{id}/entries/{entryId}` — read position and estimate.
5. `POST /waitlists/{id}/serve-next` — call the next waiting entry.
6. `PATCH /waitlists/{id}/entries/{entryId}` — mark `SERVED` (or `CANCELLED`).
7. Optionally `DELETE` an entry that should leave the list without being served.

### Bad sequences (expected status)

1. `POST /waitlists/{id}/entries` before the waitlist exists → **404** `NOT_FOUND`.
2. `PATCH` `SERVED` → `WAITING` → **400** `INVALID_STATE_TRANSITION`.
3. `POST /waitlists` twice with the same name → second call **409** `CONFLICT`.
4. Add entries until `maxLength`, then add another → **422** `CAPACITY_EXCEEDED`.
5. Mutating route without `X-Client-Instance` → **400** `INVALID_REQUEST`.

## Deviations from the written proposal

| Proposal idea | Implemented behavior |
| --- | --- |
| Boolean `prioritized` on add | Integer priority **1–5** (default 1) |
| Duplicate entry create as conflict | Entry creates are **not** idempotent |
| Event broker + webhook worker | Excluded from the MVP. Iteration 2 adds best-effort delivery through an in-process webhook worker. |
| Empty PATCH as `MALFORMED_REQUEST` | **400** `INVALID_REQUEST` |

## Restaurant client (issue #41)

`mocked_client/` is a separate host-stand application. It calls this service over HTTP and is not a page inside the waitlist process. Build, the local port script, and the mode that boots the stand against the hosted service are in [mocked_client/README.md](mocked_client/README.md). The client points at any origin with `--base-url`, `--mode`, or `UPSTREAM_URL`. Its README also explains how this service tells copies apart through `X-Client-Instance`. The two-machine checklist is [docs/e2e-checklist.md](docs/e2e-checklist.md).

Two copies of the client run on Cloud Run, one in each region, so the demo can show two separate instances at once. Each page names the copy it is in its colored band. Both call the waitlist service above.

| Copy | Region | Instance id | URL |
| --- | --- | --- | --- |
| Client A | us-central1 | `gcp-client-a` | <https://cvnstack-client-a-xgl4tzechq-uc.a.run.app> |
| Client B | us-east1 | `gcp-client-b` | <https://cvnstack-client-b-xgl4tzechq-ue.a.run.app> |

Demo: open both pages. On A, open a room and copy the book id under the room name. On B, paste that id into "Join an open room" and add a party. Refresh A. Each party is tagged with the copy that added it. Open a separate room on B to show the two copies working independently. The repeatable deploy script is `mocked_client/scripts/deploy-gcp.sh`.

## AI-assisted work

Coding agents follow [AGENTS.md](AGENTS.md) and `.agents/skills/`. Usage is recorded in [docs/ai-usage.md](docs/ai-usage.md). A file a model wrote or debugged is marked `AI-assisted` in its header.

## Read-path API tests (issue #10)

`src/test/class-and-integration/com/cvnstack/controller/ReadPathApiTest.java` runs GET entry and serve-next
requests through the actual HTTP server with PostgreSQL and Redis containers. No storage
ports are mocked. Container connections are set by `@DynamicPropertySource` in the test.

```bash
mvn -Dtest=ReadPathApiTest test
```

The tests cover ranks, configured and history-based estimates, non-waiting entries,
saved call timestamps, cache invalidation, repeated requests, and 400/404/204 responses.
The history scenario uses PATCH to record a completion and checks estimates from GET,
POST, and PATCH. `PostgresWaitlistStorageTest` covers migration, concurrent completions,
rollback, and retained history after deletion. `StoreConsistencyTest` covers cache
rebuild, failure recovery, lock use, and overlapping serve-next (issue #20).

```bash
mvn -Dtest=StoreConsistencyTest test
```
