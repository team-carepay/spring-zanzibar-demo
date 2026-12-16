# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Demo for a talk on relation-based authorization (Google Zanzibar) with Spring Security + SpiceDB. Spring Boot 3.2 / Java 21 / Gradle, exposing a GraphQL API (`src/main/resources/graphql/schema.graphqls`, GraphiQL at `:5000/graphiql`) over a library/author/book domain.

## Commands

```bash
docker compose up -d      # Keycloak (:9080) + MySQL (:3306)
./gradlew bootRun         # app on :5000
./gradlew build           # compile (Error Prone enabled) + tests
./gradlew test --tests com.carepay.demo.library.LibraryIntegrationTest
./gradlew integrationTest # per global convention; no such task is defined in build.gradle yet
```

- `compose.yml` only starts Keycloak and MySQL. **SpiceDB (`:50051`, token `foobar`) and Kafka (`:9094`) are not in it**; `backup-compose.yml` contains a SpiceDB service. Tests (`@SpringBootTest`, see `BaseIntegrationTests`) need these running, plus Keycloak as JWT issuer.
- Load the SpiceDB schema/relations with `zed import spicedb-backup.yaml` (see `CHEATSHEET.md`; caveats in `spicedb-caveats-backup.yaml`). `requests.http` + `http-client.env.json` hold sample requests.
- `src/itest/` has resources (`application-itest.yml`) but is not wired into `build.gradle` as a source set.
- `schema.sql` is run on every start (`sql.init.mode: always`) and Hibernate is `ddl-auto: validate`, so **entity changes require a matching manual edit to `schema.sql`**.

## Architecture

**Two-layer authorization.** Coarse RBAC comes from Keycloak realm roles (`SecurityConfiguration.jwtAuthenticationConverter` maps `realm_access.roles` to authorities). Fine-grained, per-object checks go to SpiceDB:

- `@PreAuthorize("hasAnyAuthority('admin') or hasPermission(#id, 'book', 'view')")` on service/controller methods → `ZanzibarPermissionEvaluator` (wired into the method-security expression handler) → `ZanzibarClient.checkPermission(...)`. Only the 4-arg `hasPermission(id, type, permission)` form is supported; the object form throws.
- `ZanzibarClient` is the interface; `SpiceDBClient` is the gRPC (authzed) implementation configured via `spicedb.*` (`SpiceDBProperties`). It also offers `getAllowedResources` (lookup-resources) for filtering lists, and `addRelation` for writing relationships.
- Entities extend `AbstractAggregateRoot` and register `*CreatedEvent`s (Spring Modulith; persisted in `event_publication`, some `@Externalized` to Kafka). An in-file `*EventListener` handles each event and calls `zanzibarClient.addRelation(...)`, which is how new rows get their SpiceDB relationships.
- `library/Initializer` seeds demo data (Global Corp → Euro Books → NL Boek, authors, books) on `ApplicationReadyEvent` if absent.

**Transparent field encryption** (`com.carepay.demo.security`, work in progress – uncommitted at time of writing):
- Entity class annotated `@Encrypted(key = "<property>")` names a property holding the per-row AES key (converted by `AESKeyConverter`).
- Fields typed `EncryptedString` (`ClearTextString` / `CipherTextString`; mapped by `EncryptedStringType`) are encrypted/decrypted by `HibernateEncryptionListener`, a Hibernate `PRE_INSERT`/`PRE_UPDATE`/`PRE_LOAD` listener registered programmatically in `HibernateConfiguration`. It mutates the event `state[]` array, not the entity. A key is generated on first insert if absent; a hash of the plaintext is stored alongside the ciphertext (`EncryptionUtils`).

Package layout: `library` (each `*Entity.java` is package-private and also holds that aggregate's repository, GraphQL controller, event listener, DTO records and MapStruct mapper), `security` (Zanzibar + encryption), `configuration`, `exception` (GraphQL error mapping), `util` (pagination).
