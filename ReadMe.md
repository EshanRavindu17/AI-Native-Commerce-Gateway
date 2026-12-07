# AI-Native-Commerce-Gateway

A merchant gateway for conversational product discovery and explicitly approved purchases. The first pilot serves a shopper choosing a keyboard from one Sri Lankan electronics merchant's catalog. LKR, one fulfillment location, and a merchant-authorized catalog export are pilot assumptions to validate with the merchant.

| Design document | Contents |
|---|---|
| [System design](docs/architecture.md) | Product, deployment, trust boundaries, domain, checkout correctness, threats and scaling |
| [Contracts and discovery slice](docs/contracts.md) | Caller permissions, REST DTOs, tool schema, implementation sequence and acceptance tests |
| [45-day delivery plan](docs/roadmap.md) | Priorities, milestones, release gates and demo |
| [Architecture decisions](docs/decisions.md) | Decisions, alternatives, benefits and costs |

## Running the catalog foundation

The first implementation increment supplies the PostgreSQL catalog, Flyway migration and isolation test. Set `POSTGRES_PASSWORD` in your local shell to a unique development secret, then run `docker compose run --rm migrate`. PostgreSQL listens on loopback port 55432 by default. The database volume persists between runs. Run `docker compose run --rm migrate validate` to check migration history.

On a disposable migrated database, run the isolation test from PowerShell:

```powershell
Get-Content -Raw services/commerce/src/test/sql/catalog_isolation.sql | docker compose exec -T postgres psql -X -U commerce_migrator -d commerce
```

The test rolls back its two synthetic merchants. Both own the same SKU. The reader role should see only the active merchant and lose the context at transaction end. Future Spring requests must derive this context from verified membership and set it transaction-locally using a separate unprivileged login granted only the reader role. The database keeps migration ownership separate because owner privileges bypass row policies. Provision one database cluster per installation for this initial role-creating migration.

## Running authenticated catalog search

Apply migrations through V2. Provision an unprivileged PostgreSQL login inheriting only `commerce_catalog_reader`, then register the shopper's exact OIDC issuer, subject and merchant UUID in `commerce.catalog_membership` as the migration owner. Deleting that membership revokes access on subsequent requests.

Set `CATALOG_DATABASE_URL` (JDBC URL), `CATALOG_DATABASE_USER`, `CATALOG_DATABASE_PASSWORD`, `CATALOG_ISSUER` and `CATALOG_AUDIENCE`. Run `mvn -f services/commerce/pom.xml spring-boot:run` on Java 17. The issuer must supply signing keys through discovery. Use a bearer access token with the configured audience, expiry, subject, signed `tenant_id` and `catalog.read` scope.

Send a JSON body to `POST /v1/products/search`, for example:

```json
{"query":"keyboard","currency":"LKR","category":"keyboard","maxPriceMinor":2000000,"priceComparator":"lt","preferredAttributes":["tactile"]}
```

The service checks live membership, sets the merchant context and searches in one read-only transaction. Spring JDBC binds all search inputs and keeps these calls on the same connection. The response contains up to twelve published, available variants, ordered by attribute matches, price and variant ID. This increment returns a bounded candidate list. Pagination and recommendation evidence are planned extensions.

Run `mvn -f services/commerce/pom.xml verify` for unit tests and packaging. The catalog CI workflow also runs HTTP integration tests with real PostgreSQL and a test JWT decoder. Merchant data rights, refresh cadence and live identity-provider configuration remain pilot dependencies.
