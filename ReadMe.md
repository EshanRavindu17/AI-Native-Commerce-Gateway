# AI-Native-Commerce-Gateway

A merchant gateway for conversational product discovery and explicitly approved purchases. The first pilot serves a shopper choosing a keyboard from one Sri Lankan electronics merchant's catalog. LKR, one fulfillment location, and a merchant-authorized catalog export are pilot assumptions to validate with the merchant.

| Design document | Contents |
|---|---|
| [System design](docs/architecture.md) | Product, deployment, trust boundaries, domain, checkout correctness, threats and scaling |
| [Contracts and discovery slice](docs/contracts.md) | Caller permissions, REST DTOs, tool schema, implementation sequence and acceptance tests |
| [45-day delivery plan](docs/roadmap.md) | Priorities, milestones, release gates and demo |
| [Day 12 discovery](docs/discovery-pilot.md) | Run browser sign-in, conversational discovery and the full-stack acceptance suite |
| [Architecture decisions](docs/decisions.md) | Decisions, alternatives, benefits and costs |

## Running the catalog foundation

The first implementation increment supplies the PostgreSQL catalog, Flyway migration and isolation test. Set `POSTGRES_PASSWORD` in your local shell to a unique development secret, then run `docker compose run --rm migrate`. PostgreSQL listens on loopback port 55432 by default. The database volume persists between runs. Run `docker compose run --rm migrate validate` to check migration history.

On a disposable migrated database, run the isolation test from PowerShell:

```powershell
Get-Content -Raw services/commerce/src/test/sql/catalog_isolation.sql | docker compose exec -T postgres psql -X -U commerce_migrator -d commerce
```

The test rolls back its two synthetic merchants. Both own the same SKU. The reader role should see only the active merchant and lose the context at transaction end. Future Spring requests must derive this context from verified membership and set it transaction-locally using a separate unprivileged login granted only the reader role. The database keeps migration ownership separate because owner privileges bypass row policies. Provision one database cluster per installation for this initial role-creating migration.

## Running authenticated catalog search

Apply migrations through V5. Provision an unprivileged PostgreSQL login inheriting `commerce_catalog_reader` and `commerce_cart_editor`, then register the shopper's exact OIDC issuer, subject and merchant UUID in `commerce.catalog_membership` as the migration owner. Deleting that membership revokes access and removes its cart.

Set `CATALOG_DATABASE_URL` (JDBC URL), `CATALOG_DATABASE_USER`, `CATALOG_DATABASE_PASSWORD`, `CATALOG_ISSUER` and `CATALOG_AUDIENCE`. Run `mvn -f services/commerce/pom.xml spring-boot:run` on Java 17. The issuer must supply signing keys through discovery. Use a bearer access token with the configured audience, expiry, subject, signed `tenant_id` and `catalog.read` scope.

Send a JSON body to `POST /v1/products/search`, for example:

```json
{"query":"keyboard","currency":"LKR","category":"keyboard","maxPriceMinor":2000000,"priceComparator":"lt","preferredAttributes":["tactile"]}
```

The service checks live membership, sets the merchant context and searches in one read-only transaction. Spring JDBC binds all search inputs and keeps these calls on the same connection. The response contains up to twelve published, available variants with unexpired source data, ordered by attribute matches, price and variant ID. Each candidate carries evidence entries with an ID, attribute name and source value. Resolve evidence against the candidate in the current response because a later import can change its value.

Run `mvn -f services/commerce/pom.xml verify` for unit tests and packaging. The catalog CI workflow also runs HTTP integration tests with real PostgreSQL and a test JWT decoder. Merchant data rights, refresh cadence and live identity-provider configuration remain pilot dependencies.

## Importing a merchant snapshot


Apply migrations through V3. The offline Java command accepts a complete JSON snapshot for one existing tenant. Give the trusted operator a separate login inheriting `commerce_catalog_importer`. That role can refresh every merchant. Keep it restricted to platform operations. Set `CATALOG_DATABASE_URL`, `CATALOG_IMPORT_USER` and `CATALOG_IMPORT_PASSWORD` in the operator environment.

The merchant export must include the snapshot observation time in UTC, stable product and variant UUIDs, an LKR price in minor units, physical on-hand quantity including reserved units, an HTTPS listing URL and a string-valued attributes object. The following abbreviated catalog is synthetic and illustrates the file format.

```json
{
  "tenantId": "00000000-0000-0000-0000-000000000001",
  "snapshotAt": "2026-12-07T00:00:00Z",
  "variants": [{
    "productId": "00000000-0000-0000-0000-000000000010",
    "variantId": "00000000-0000-0000-0000-000000000011",
    "sku": "KEY-01", "title": "Fixture keyboard", "category": "keyboard",
    "merchantUrl": "https://example.invalid/key-01", "priceMinor": 1950000,
    "currency": "LKR", "onHand": 3, "attributes": {"switch": "tactile"}
  }]
}
```

After packaging, run the command below from the repository root in PowerShell. Supply the authorized tenant, the merchant-agreed freshness window in hours and the export path.

```powershell
java '-Dloader.main=commerce.importer.CatalogImport' -cp services/commerce/target/commerce-0.1.0-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher $tenantId $freshnessHours $exportPath
```

The importer rejects an invalid file as a whole. A successful transaction publishes the new snapshot and withdraws omitted offers. Exact file retries with the same deadline are idempotent. A conflicting snapshot at the same timestamp or an older snapshot is rejected. The inventory update preserves reservations and rolls back if the export reports fewer units than already reserved. The database tracks the source time, import time, deadline and file digest. Existing rows without a freshness deadline become eligible for search after their first valid import.
