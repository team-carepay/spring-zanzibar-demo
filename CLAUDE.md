# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Demo for a talk on relation-based authorization (Google Zanzibar) with Spring Security + SpiceDB. Spring Boot 4.2 (Hibernate 7, Jackson 3, Spring Security 7, Spring Modulith 2.2) / Java 21 / Gradle 9, every version in `gradle/libs.versions.toml`, exposing a GraphQL API (`src/main/resources/graphql/schema.graphqls`, GraphiQL at `:5000/graphiql`) over a library/author/book domain.

## Commands

```bash
docker compose up -d      # Postgres, Keycloak, SpiceDB, Kafka (bootRun and integrationTest start it themselves)
./gradlew bootRun         # app on :5000
./gradlew test            # unit tests: no Docker, no database
./gradlew build           # compile (Error Prone enabled) + unit and integration tests
./gradlew integrationTest --tests com.carepay.demo.library.LibraryIntegrationTest
./gradlew integrationTest # src/itest, via the com.softeq.gradle.itest plugin
```

- `compose.yml` runs one Postgres with a login + database per service: `app` (the app; it is `POSTGRES_USER`/`POSTGRES_DB`, which Spring Boot's docker compose support turns into the datasource), `spicedb` and `keycloak` (created by `postgres/init.sql`, which only runs on an empty volume: `docker compose down -v` to re-run). SpiceDB token `foobar`; it loads `spicedb/schema.yaml` as bootstrap file, which only works on an empty datastore, so Spring never stops the stack (`lifecycle-management: start_only`) and a restarted spicedb needs `docker compose down -v`. Host ports are random, except Kafka's (`KAFKA_PORT`, default 9094: the broker advertises it); the app finds Postgres via Spring Boot and SpiceDB/Kafka via the `*DockerComposeConnectionDetailsFactory` classes (`META-INF/spring.factories`), falling back to `spicedb.host` / `spring.kafka.*`. Integration tests all extend `BaseIntegrationTests` and share its one Spring context (`itest` profile: Docker Compose support; test settings in `application-itest.yml`; no context-changing annotations in subclasses) need the stack, plus Keycloak as JWT issuer; `@SpringBootTest` does not belong in `src/test`.
- Postgres: `user` is a reserved word, hence `hibernate.auto_quote_keyword` and `"user"` in `schema.sql`; the database collation is `C.UTF-8` (code point order), so case-insensitive sorting must be explicit (`Sort.Order.ignoreCase()`).
- `spicedb/schema.yaml` duplicates the schema of `spicedb-backup.yaml`: keep them in step. Load demo relations with `zed import spicedb-backup.yaml` (see `CHEATSHEET.md`; caveats in `spicedb-caveats-backup.yaml`). `requests.http` + `http-client.env.json` hold sample requests.
- `src/itest/` holds the integration tests (`integrationTest` task); they reuse the test dependencies and `src/test` classes; `BaseIntegrationTests` lives here.
- `schema.sql` is run on every start (`sql.init.mode: always`) and Hibernate is `ddl-auto: validate`, so **entity changes require a matching manual edit to `schema.sql`**.

## Architecture

**Two-layer authorization.** Coarse RBAC comes from Keycloak realm roles (`SecurityConfiguration.jwtAuthenticationConverter` maps `realm_access.roles` to authorities). Fine-grained, per-object checks go to SpiceDB:

- `@PreAuthorize("hasAnyAuthority('admin') or hasPermission(#id, 'book', 'view')")` on service/controller methods → `ZanzibarPermissionEvaluator` (wired into the method-security expression handler) → `ZanzibarClient.checkPermission(...)`. Only the 4-arg `hasPermission(id, type, permission)` form is supported; the object form throws.
- `ZanzibarClient` is the interface; `SpiceDBClient` is the gRPC (authzed) implementation configured via `spicedb.*` (`SpiceDBProperties`). It also offers `getAllowedResources` (lookup-resources) for filtering lists, and `addRelation` for writing relationships.
- Entities extend `AbstractAggregateRoot` and register `*CreatedEvent`s (Spring Modulith; persisted in `event_publication`, some `@Externalized` to Kafka). An in-file `*EventListener` handles each event and calls `zanzibarClient.addRelation(...)`, which is how new rows get their SpiceDB relationships.
- `library/Initializer` seeds demo data (Global Corp → Euro Books → NL Boek, authors, books) on `ApplicationReadyEvent` if absent.

**Transparent field encryption** (`com.carepay.demo.security`, work in progress – uncommitted at time of writing):
- The entity field annotated `@EncryptionKey` holds the per-row AES key (stored wrapped by `AESKeyConverter`); an entity with exactly one such field is encrypted.
- Key hierarchy (`security.keys`): root key (cloud KMS, selected by `encryption.provider`: `local` dev-only / `aws-kms`; add a cloud by implementing `SecretUnwrapper`; cloud settings such as the AWS region/credentials come from the standard environment, not from `encryption.*`) → versioned master keys from `encryption.master-keys` → per-row DEK. `KeyEnvelope` stores the DEK as `[1 byte master key version][40 byte AES-KWP]` (41 bytes). The searchable alias hash is `BlindIndex` = HMAC-SHA256 under `encryption.blind-index-key` (not a plain hash). `EncryptionMaintenance.run()` (at startup, `encryption.maintenance.enabled`) uses the first byte (the version) to find, in SQL, the rows not on the current master key version and re-encrypts each of them with a new data key and recomputed hash, one transaction per batch (`encryption.maintenance.batch-size`); rotate a master key by adding `master-keys.<n+1>` (the highest version is used for writing; `current-master-key-version` optionally pins it), restarting so the maintenance job re-encrypts the old rows, then removing the old version.
- Fields typed `EncryptedString` (`ClearTextString` / `CipherTextString`; mapped by `EncryptedStringType`) are encrypted/decrypted by `HibernateEncryptionListener`, a Hibernate `PRE_INSERT`/`PRE_UPDATE`/`PRE_LOAD` listener registered programmatically in `HibernateConfiguration`. It mutates the event `state[]` array, not the entity. A key is generated on first insert if absent; a hash of the plaintext is stored alongside the ciphertext (`EncryptionUtils`).

Package layout: `library` (each `*Entity.java` is package-private and also holds that aggregate's repository, GraphQL controller, event listener, DTO records and MapStruct mapper), `security` (Zanzibar + encryption), `configuration`, `exception` (GraphQL error mapping), `util` (pagination).
