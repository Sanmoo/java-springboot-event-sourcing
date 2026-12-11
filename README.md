# Credit Account Event Sourcing

A practice project implementing **event sourcing** with **ports and adapters** architecture using:

- **Java 25 LTS** + **Spring Boot 4.0.6**
- **PostgreSQL 18** + **Liquibase**
- **Gradle Kotlin DSL**

## Domain

A revolving credit account with limit reservation:

- Open account, assign/change credit limit
- Authorize purchases (reserve limit)
- Capture or release authorizations
- Receive payments

## Architecture

```
adapter/in/rest/       ← REST controllers, DTOs, exception handler
application/           ← Use cases (command service), ports, results
domain/                ← Aggregate, events, value objects
adapter/out/postgres/  ← Event store, idempotency store
```

### Key Design Decisions

- **Manual event sourcing** with PostgreSQL `event_store` table (JSONB payload)
- **Outbox pattern**: each appended event also writes a row to `outbox_events` in the same transaction
- **Asynchronous projection**: a scheduled worker applies outbox events to `credit_account_summary`
- **Query side reads only the read model**: `GET` endpoints no longer rehydrate the aggregate
- **`minVersion` query parameter** for read-your-writes consistency
- **Optimistic locking** via `UNIQUE(aggregate_id, aggregate_version)`
- **Idempotent commands** via `Idempotency-Key` header and idempotency store

## REST Endpoints

| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/credit-accounts` | Open a credit account |
| `POST` | `/credit-accounts/{id}/credit-limit` | Assign or change credit limit |
| `POST` | `/credit-accounts/{id}/purchases/authorizations` | Authorize a purchase |
| `POST` | `/credit-accounts/{id}/purchases/authorizations/{authId}/capture` | Capture an authorization |
| `POST` | `/credit-accounts/{id}/purchases/authorizations/{authId}/release` | Release an authorization |
| `POST` | `/credit-accounts/{id}/payments` | Receive a payment |
| `POST` | `/credit-accounts/{id}/block` | Block a credit account |
| `POST` | `/credit-accounts/{id}/unblock` | Unblock a credit account |
| `GET` | `/credit-accounts` | List account summaries (paginated) |
| `GET` | `/credit-accounts/{id}` | Get account summary; `?minVersion=N` enables read-your-writes |
| `GET` | `/credit-accounts/{id}/events` | Get event history; `?type=EVENT_TYPE` filters by versioned event type; `fromVersion` and `limit` control pagination |

All `POST` endpoints require `Idempotency-Key` header.

## Running

### Local development

Start PostgreSQL 18:

```bash
docker compose up -d
```

Then run the Spring Boot application locally. The default datasource configuration points to the Compose database at `localhost:5432/credit_account` using username and password `credit_account`.

Stop PostgreSQL:

```bash
docker compose down
```

Remove the persisted database volume when you want a clean database:

```bash
docker compose down -v
```

If port `5432` is already in use on your machine, change the host side of the port mapping in `docker-compose.yml` and update the local datasource URL accordingly.

### Tests

Tests require:

- JDK 25 installed locally
- Docker for Testcontainers

```bash
./gradlew test
```

### Java formatting

Java sources are formatted with [Spotless](https://github.com/diffplug/spotless) and Google Java Format (versions pinned in `build.gradle.kts`). The formatting covers the hand-written Java sources of the `main`, `test`, `qualityTest` and `acceptanceTest` source sets; generated code and build outputs (`**/generated/**`, `**/build/**`) are excluded.

```bash
./gradlew spotlessApply  # Format the Java sources, without running the build
./gradlew spotlessCheck  # Check the formatting without modifying any file; fails on unformatted sources
```

`./gradlew build` (and every Java compilation task) applies the formatting before compiling, so **the build can leave modified Java sources in your Git checkout**: review `git diff` before committing. Use `spotlessCheck` wherever sources must not be rewritten (for example in CI).

`scripts/verify-java-formatting` exercises these commands, including a parallel `build`, on a temporary copy of the checkout.

## Tests

- **Domain tests**: Given-When-Then style, event-sourced aggregate behavior
- **Application tests**: Command service orchestration with fake ports
- **Integration tests**: Real PostgreSQL 18 via Testcontainers (event store + idempotency)
- **REST tests**: Full happy path with `@SpringBootTest(webEnvironment = RANDOM_PORT)`
