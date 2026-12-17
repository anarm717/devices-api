# Devices API

A REST API to manage devices and their lifecycle state, built with Java 25 (LTS),
Spring Boot 4 and PostgreSQL.

A device has an `id`, `name`, `brand`, `state` (`AVAILABLE`, `IN_USE`, `INACTIVE`)
and `creationTime`. Three rules apply:

1. The creation time is set by the server and never changes.
2. Name and brand cannot change while the device is `IN_USE`.
3. A device that is `IN_USE` cannot be deleted.

## Quick start

Requirements: Docker with Compose.

```bash
docker compose up --build
```

This starts PostgreSQL 18 and the API on <http://localhost:8080>. The app waits for
the database to be healthy and runs the Flyway migrations on startup.

- Swagger UI: <http://localhost:8080/swagger-ui.html>
- OpenAPI spec: <http://localhost:8080/v3/api-docs>, also committed as
  [`docs/openapi.yaml`](docs/openapi.yaml) to read without running the app
- Health: <http://localhost:8080/actuator/health>

Stop with `docker compose down` (add `-v` to remove the database volume).

### Running locally without the app container

Requirements: JDK 25 (Gradle's toolchain picks it up), Docker for the database.

```bash
docker compose up -d db
./gradlew bootRun
```

### Configuration

| Variable      | Default                                    |
|---------------|--------------------------------------------|
| `DB_URL`      | `jdbc:postgresql://localhost:5432/devices` |
| `DB_USERNAME` | `devices`                                  |
| `DB_PASSWORD` | `devices`                                  |
| `APP_PORT`    | `8080` (host port in `compose.yaml`)       |

The defaults are for local development only.

## API

All endpoints are under `/api/v1/devices`. Errors are returned as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details
(`application/problem+json`). The `type` field is a stable code, so clients can tell
errors with the same status apart without parsing text, e.g. both of these are 409:

| `type` (prefix `urn:problem-type:devices:`) | Status | Meaning |
|---|---|---|
| `validation-failed`, `unreadable-body`, `invalid-sort` | 400 | Fix the request; `errors` lists invalid fields |
| `device-not-found` | 404 | No device with this id |
| `device-in-use` | 409 | Rule violation; retrying will not help |
| `concurrent-modification` | 409 | Another request won; fetch again and retry |
| `version-mismatch` | 412 | `If-Match` is stale; fetch again and retry |
| `idempotency-key-reused` | 422 | Same key, different body |
| `internal-error` | 500 | Unexpected; quote `X-Request-Id` |

| Method   | Path                   | Purpose                              | Success | Errors        |
|----------|------------------------|--------------------------------------|---------|---------------|
| `POST`   | `/api/v1/devices`      | Create a device                      | 201     | 400, 422      |
| `GET`    | `/api/v1/devices/{id}` | Fetch a single device                | 200     | 400, 404      |
| `GET`    | `/api/v1/devices`      | Fetch all / by brand / by state      | 200     | 400           |
| `PUT`    | `/api/v1/devices/{id}` | Full update (all fields required)    | 200     | 400, 404, 409, 412 |
| `PATCH`  | `/api/v1/devices/{id}` | Partial update (omitted = unchanged) | 200     | 400, 404, 409, 412 |
| `DELETE` | `/api/v1/devices/{id}` | Delete a device                      | 204     | 404, 409, 412 |

`GET /api/v1/devices` takes optional query parameters:

| Parameter | Example          | Notes                                   |
|-----------|------------------|-----------------------------------------|
| `brand`   | `brand=google`   | Case-insensitive exact match, max 100 characters |
| `state`   | `state=IN_USE`   | One of `AVAILABLE`, `IN_USE`, `INACTIVE` |
| `page`    | `page=0`         | Zero-based, default 0                   |
| `size`    | `size=20`        | Default 20, maximum 100                 |
| `sort`    | `sort=name,asc`  | `id`, `name`, `brand`, `state` or `creationTime`; default `creationTime,desc` |

Filters combine: `?brand=google&state=AVAILABLE` returns available Google devices.

### Safe retries on create

`POST` accepts an optional `Idempotency-Key` header (1–255 visible ASCII characters,
e.g. a UUID). If a client retries a create after a timeout, the API returns the device
created the first time, with `201` and `Idempotent-Replayed: true`, instead of creating
a duplicate. Reusing a key with a different body returns `422`.

```bash
curl -i -X POST localhost:8080/api/v1/devices -H 'Idempotency-Key: 5b0c...' \
  -H 'Content-Type: application/json' -d '{"name": "Pixel 9", "brand": "Google"}'
```

### Conditional updates

Responses for a single device carry an `ETag` with its version. Send it back in
`If-Match` on `PUT`, `PATCH` or `DELETE` to make the change only if nobody else has
changed the device since you read it; otherwise the API returns `412 Precondition
Failed`. `If-Match` is optional, so clients that do not use it keep working.

```bash
curl -i localhost:8080/api/v1/devices/{id}            # ETag: "0"
curl -i -X PATCH localhost:8080/api/v1/devices/{id} \
  -H 'If-Match: "0"' -H 'Content-Type: application/json' -d '{"state": "IN_USE"}'
```

### Examples

```bash
# Create (state defaults to AVAILABLE)
curl -i -X POST localhost:8080/api/v1/devices \
  -H 'Content-Type: application/json' \
  -d '{"name": "Pixel 9", "brand": "Google"}'

# Fetch by brand and state
curl 'localhost:8080/api/v1/devices?brand=google&state=AVAILABLE'

# Put it in use
curl -X PATCH localhost:8080/api/v1/devices/{id} \
  -H 'Content-Type: application/json' -d '{"state": "IN_USE"}'

# Renaming it now fails
curl -X PATCH localhost:8080/api/v1/devices/{id} \
  -H 'Content-Type: application/json' -d '{"name": "Pixel 9 Pro"}'
```

```json
{
  "title": "Device in use",
  "status": 409,
  "detail": "Device 7f1c2b9e-... is in use: name and brand cannot be changed"
}
```

## Testing

```bash
./gradlew check
```

Runs all tests and fails the build if coverage drops below 80%. The integration
tests start PostgreSQL with Testcontainers, so Docker must be running. The coverage
report is written to `build/reports/jacoco/test/html/index.html` (currently about 98%
of lines).

| Test                        | Scope                                                           |
|-----------------------------|-----------------------------------------------------------------|
| `DeviceTest`                | The three rules on the entity, plain JUnit, no Spring            |
| `DeviceServiceTest`         | Use cases with a mocked repository and a fixed `Clock`          |
| `DeviceControllerTest`      | `@WebMvcTest`: status codes, validation, problem-detail bodies  |
| `DeviceApiIntegrationTest`  | Full app on real PostgreSQL: lifecycle, filters, paging, locking |
| `RequestIdFilterTest`       | Request id taken from the caller or generated                  |
| `IdempotencyRecordsTest`    | Request fingerprint and key reuse with another body            |

`docs/openapi.yaml` is checked by a test: if the API changes and the file is not
regenerated, the build fails. Regenerate it with
`UPDATE_OPENAPI=true ./gradlew test --tests '*committedOpenApiSpec*'`.

### Continuous integration

`.github/workflows/ci.yml` runs on every push and pull request: `./gradlew check`
(all tests including Testcontainers, plus the coverage gate) and a build of the
container image. Actions are pinned to commit SHAs, the token is read-only, and the
Gradle wrapper checksum is verified. Dependabot opens weekly PRs for the pinned
actions, Gradle dependencies and Docker base images.

## Logging

SLF4J with Logback (Spring Boot's default), written to stdout for the container runtime
to collect. Every write logs one INFO line with the device id. Rejected requests (4xx)
are not logged; unexpected errors are logged with their stack trace.

Each request carries a request id: the caller's `X-Request-Id` if it is safe to log,
otherwise a new UUID. It is returned in the response header and added to every log
line of that request. Locally logs are plain text; `compose.yaml` switches them to JSON
(Elastic Common Schema) with `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`:

```json
{"@timestamp":"...","log":{"level":"INFO","logger":"...DeviceService"},
 "message":"Created device 487d3984-... in state AVAILABLE","requestId":"demo-42"}
```

## Design decisions

**Rules live in the entity.** `Device.update()` and `Device.ensureDeletable()` enforce
the rules, so they hold for every caller, and they can be tested without Spring. The
service only loads, applies and saves inside a transaction.

**Creation time is protected at three levels.** No request DTO has the field; unknown
JSON fields are rejected with 400, so a client sending `creationTime` gets an error
instead of having it silently ignored; and the column is mapped `updatable = false`.
The time comes from an injected `Clock` and is truncated to microseconds, the precision
PostgreSQL stores, so the `POST` response matches later reads.

**What counts as changing name or brand.** The rule is checked against the state
*before* the update:

- An `IN_USE` device can change state only. Renaming it in the same request that sets
  it back to `AVAILABLE` is rejected, because at that moment it is still in use. Release
  first, then rename.
- Renaming a device in the request that puts it into use is allowed: it is not in use yet.
- Sending the current name and brand again is not a change. This is what lets a `PUT`
  (which must carry every field) change only the state of an in-use device.

**PUT and PATCH share one code path.** `PATCH` treats a missing or `null` field as
"unchanged". No field can legitimately be cleared, so `null` has only one meaning and
JSON Merge Patch or `JsonNullable` would add complexity without benefit.

**One collection endpoint for "all", "by brand" and "by state".** The filters are
composable JPA Specifications. A missing filter adds no condition, so one query covers
every combination. Brand matching is case-insensitive and backed by an index on
`LOWER(brand)`; `state` has its own index.

**Optimistic locking, two levels.** `@Version` turns lost updates into a 409
"Concurrent modification": if two requests change the same device at once, the second
fails instead of overwriting the first. It also closes the gap in delete, where a device
could otherwise become `IN_USE` between the check and the `DELETE`. The same version is
exposed as an `ETag`, so `If-Match` catches the slower case too: a client that read the
device minutes ago and writes based on that read gets a 412 instead of overwriting a
newer change.

**Schema owned by Flyway.** Hibernate runs with `ddl-auto=validate`, so a mismatch
between the entity and the table fails at startup. A `CHECK` constraint keeps `state`
valid even for writes that bypass the application.

**Idempotent create, decided by the database.** The key is the primary key of an
`idempotency_keys` table, written in the same transaction as the device, together with
a SHA-256 hash of the request. A retry finds the key and replays the stored device.
Two concurrent requests with the same key both miss the lookup, but only one insert
can commit; the other hits the unique constraint, rolls back its device and answers
with the winner's result. The check is on the primary database on purpose: a check
against a replica or a cache could miss a key that was just written. Keys are removed
together with their device (`ON DELETE CASCADE`).

**Pages wrapped in `PagedModel`.** This gives a stable JSON shape (`content` + `page`)
instead of serializing Spring's `Page` implementation; page size is capped at 100.
Every sort gets `id` as a last key: rows with equal values (same brand, same state)
have no fixed order in SQL, and without it a page could repeat or skip devices.

**Virtual threads.** Request handling runs on Java virtual threads. The work here is
blocking JDBC, so this raises the number of requests in flight without a reactive
rewrite; the Hikari pool size remains the real limit on database concurrency.

**Container.** Multi-stage build, JRE runtime image, non-root user, Spring Boot layers
in separate image layers so dependencies stay cached, heap sized from the container
memory limit, and a readiness healthcheck in Compose.

## Project structure

```
src/main/java/com/anarmammadov/devices
├── api            REST controller, exception handler, request id filter, DTOs
├── config         Clock and OpenAPI beans
├── domain         Device entity, DeviceState, domain exceptions
├── persistence    Repository and filter specifications
└── service        Use cases and transactions, idempotency records, request errors
src/main/resources
├── application.yaml
└── db/migration   Flyway scripts
```

## Assumptions

- Brand filtering is an exact, case-insensitive match (`google` finds `Google`, `goo`
  does not).
- A new device defaults to `AVAILABLE` when no state is given.
- Name and brand are limited to 100 characters, must not be blank and must not contain
  control characters such as line breaks. Surrounding whitespace is removed before they
  are stored, so `" Google "` is saved as `Google` and the brand filter finds it.
- Name and brand do not have to be unique: two devices can share both.
- Any state can change to any other state; the task names no transition rules.
- Deleting a device removes it; there is no soft delete.
- The states `available`, `in-use` and `inactive` from the task are exposed as the
  enum values `AVAILABLE`, `IN_USE` and `INACTIVE`.

## Known limitations

- **Idempotent replay returns the device as it is now**, not a copy of the first
  response. If the device was updated in between, the replay shows the new values;
  if it was deleted, its key is deleted too and a retry creates a new device.
- **Idempotency keys never expire** and are global, not scoped per client (there are
  no clients without authentication).
- **`If-Match` is optional.** A client that sends it is protected from lost updates
  between its read and its write; a client that does not is only protected inside a
  single request by `@Version`.
- **No authentication**: every caller can read, change and delete every device.
- **Offset paging shifts under writes.** A device created or deleted while a client
  walks the pages moves the rest by one, so the client can see a device twice or miss
  one. Cursor pagination (below) fixes this.

## Not included / future improvements

- **Authentication and authorization**, e.g. OAuth 2.0 resource server with scopes
  per operation (read vs. write). Spring Security would also add the standard security
  response headers.
- **Expiry for idempotency keys** (for example 24 hours) with a scheduled cleanup, if
  devices live long and the key table grows.
- **Cursor (keyset) pagination** for large tables, where offset paging gets slow and
  shifts under concurrent writes.
- **Partial brand search** (`ILIKE` with a trigram index) if users need it.
- **Audit trail** of state changes (who changed what and when), e.g. an event table or
  Hibernate Envers.
- **Soft delete**, if deleted devices must stay traceable.
- **Rate limiting** at the gateway or ingress, per client once authentication exists.
  A limiter inside the service only counts the requests of one instance.
- **Metrics export** (Prometheus) and **distributed tracing** (OpenTelemetry), which
  would replace the request id with a trace id.
- **503 with `Retry-After`** when the database is unreachable, instead of a generic 500,
  so clients know the error is temporary.
- **Conditional GET**: answer `If-None-Match` with `304 Not Modified`, using the ETag
  the API already returns.
- **State transition rules**, if the business defines them (for example, an inactive
  device must become available before it can be in use). They would go into
  `Device.update` next to the in-use rule.
- **Swagger UI off in production** through a profile, keeping `/v3/api-docs`.
- **Hypermedia links** (HAL) only if clients need to discover actions from responses;
  plain JSON is enough for the current use.
- **Ports-and-adapters layout** once the service has more aggregates or outside
  integrations. With one entity, the current layers keep the code easy to follow.
- **Release pipeline:** scan the image for vulnerabilities, sign it and publish it to a
  registry; CI currently only builds it.
