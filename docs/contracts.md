# REST contracts and first vertical slice

Spring routes below use the prefix `/v1`. The same-origin Next.js BFF holds the session and forwards an audience-bound access token. UUIDs are opaque. Times are UTC instants. Money is `{amountMinor, currency}`. The pilot uses LKR and two decimal places. “Under Rs. 20,000” means strictly below 2,000,000 minor units. “Up to” includes the boundary.

| Operation and caller | Input | Success |
|---|---|---|
| Browser GET /auth/login, GET /auth/callback, POST /auth/logout (BFF) | Login return path allowlisted, callback code and state, logout CSRF token | Redirect, establish or terminate session |
| GET /me, authenticated member | Verified session context | 200 user ID, active tenant, effective roles |
| GET /products/{id}, catalog reader | Product ID | 200 published product with variant IDs, attributes, current prices and source timestamp |
| POST /products/search, catalog reader or scoped agent | SearchConstraints below and optional opaque cursor bound to tenant and filters | 200 candidate cards and next cursor |
| GET /variants/{id}/availability, catalog reader | Variant ID | 200 availability enum and observation time |
| POST /discovery, tenant shopper | DiscoveryRequest below | 200 DiscoveryResult |
| POST /carts, shopper with cart.write | Empty body. Opens the single cart for the verified merchant and shopper | 200 cart ID, version, items and ETag |
| PUT /carts/{id}/items/{variantId}, cart owner with cart.write | Absolute positive quantity and If-Match cart version. DELETE removes line | 200 updated cart and ETag, 412 on stale version |
| POST /checkout-quotes, owner or quote-scoped agent | Cart ID/version, authorized delivery address reference and fulfillment method | 201 quote ID, item snapshots, component totals, currency, expiry, approval requirement and digest |
| POST /checkout-quotes/{id}/approvals, owning human session | Displayed digest and explicit approve/decline decision, CSRF proof | 201 decision ID, status and expiry |
| POST /orders, owner or purchase-scoped delegate | Quote ID, approval ID and Idempotency-Key header | 201 order ID, state, total and Location. Exact replay returns stored response |
| GET /orders and GET /orders/{id}, owner or order-read delegate | Cursor/date range or order ID | 200 summaries or full order with items, payment state and fulfillment history |
| GET /orders/{id}/status, same readers | Order ID | 200 fulfillment state, last update and nullable merchant-sourced delivery estimate |
| POST /agent-mandates, human grantor | Registered agent ID, actions, category scope, currency, spending caps, approval threshold, expiry | 201 mandate ID and effective restrictions bounded by merchant policy |
| DELETE /agent-mandates/{id}, grantor | Mandate ID | 204 revoked, effective on next sensitive operation |
| POST /agent-authorizations/evaluate, authenticated agent | Requested action and resource reference | 200 allow, deny or approval-required with reason code. Action independently repeats checks |

Require an idempotency key for quote, approval, order, mandate creation and future payment, reservation and refund commands. Apply the scope/digest rules in the system design. Reject unknown write fields. Spring Validation checks shape, then the application validates ownership and domain rules. Return problem details with HTTP status, stable code and trace ID. Use 400 for malformed input, 401 for invalid identity, 403 for insufficient action scope, 404 for invisible resources, 409 for changed quote/stock or key reuse, 410 for expired quote, 422 for invalid constraints, 429 with retry guidance for quota and 503 for dependency failure. Publish DTOs and examples through OpenAPI/Swagger when implementing the routes.

## Discovery implementation sequence

1. Obtain a permitted, dated merchant export with stable SKU, product URL, category, attributes, current unit price, currency and stock. Import through an operator-only path. Validate uniqueness per tenant, nonnegative balances/prices and parent references. Quarantine invalid rows. Record import time and suspend recommendations after the agreed freshness window. Keep synthetic rows in test fixtures only.
2. Implement just Tenant, User, Membership, read-only Agent/Mandate, Product, ProductVariant and Inventory with Flyway. Seed two tenants for integration tests. Index tenant/SKU, tenant/category/price and searchable product text. Scope every join through the tenant. Expose product detail and paged search using explicit DTOs.
3. Build parameterized PostgreSQL search. Enforce category, currency, comparator and in-stock hard filters. Use lexical terms and normalized attributes as ranking preferences, then price and variant ID as stable tie-breakers. Return at most 12 candidates per tool call. Keep at most one variant per product for the three-card display. Indexed search later replaces candidate selection behind this interface.
4. Register one tool, `searchProducts`. Scope the first-party discovery agent to catalog reads for this shopper and tenant. The dispatcher injects identity from Spring context. Present the executed hard filters in the UI so the shopper can spot an interpretation error. Ask for clarification on ambiguous currency or incompatible constraints.
5. Call OpenAI through AIProvider to select structured arguments, validate them and execute search. Send a compact list of candidate IDs and typed evidence IDs to the ranking call. Accept up to three distinct candidate/evidence selections. Validate membership, attribute ownership and reason type. Render explanations with deterministic templates using the selected evidence, such as “Within your budget and available with tactile switches.” Only display supported facts. Hydrate selected cards again immediately before rendering and drop newly ineligible candidates. Avoid a database transaction spanning either model call. [OpenAI function calling](https://developers.openai.com/api/docs/guides/function-calling)
6. Render conversation input, interpreted budget/category chips, accessible pending/error states and up to three merchant-linked product cards. Preserve merchant titles and authoritative display prices. If fewer products qualify, show the available count. A provider failure after search may return qualifying cards labeled “Catalog results” without AI explanations. Before search, offer the structured search form.

### Tool contract

The tool's required argument object is also the filter portion of the search API. Strict mode rejects additional properties. Nullable fields express omitted constraints. Spring additionally bounds text length, requires the price and comparator together, verifies category against the tenant catalog and caps ranking terms at eight.

```json
{
  "type": "function",
  "name": "searchProducts",
  "description": "Find published, available merchant variants matching the shopper's constraints.",
  "strict": true,
  "parameters": {
    "type": "object",
    "additionalProperties": false,
    "properties": {
      "category": {"type": ["string", "null"]},
      "query": {"type": "string"},
      "currency": {"type": "string", "enum": ["LKR"]},
      "maxPriceMinor": {"type": ["integer", "null"]},
      "priceComparator": {"enum": ["lt", "lte", null], "type": ["string", "null"]},
      "preferredAttributes": {"type": "array", "items": {"type": "string"}}
    },
    "required": ["category", "query", "currency", "maxPriceMinor", "priceComparator", "preferredAttributes"]
  }
}
```

| DTO | Fields and rules |
|---|---|
| DiscoveryRequest | message (1–2,000 characters), locale. Bind the first slice to a single turn |
| SearchPage | candidates, nextCursor. Each candidate includes productId, variantId, title, price, availability, merchant URL, sourceUpdatedAt and evidence entries with ID, attribute and value |
| RankingSelection | Ordered list of variantId, evidenceIds and reason enum (budget, attribute match, availability). Each reason must pass a deterministic predicate |
| DiscoveryResult | status (recommended, empty, clarify, catalog_only), interpreted filters, cards, optional clarification and traceId. Cards join verified selections to authoritative DTOs |

### Acceptance gate

| Layer | Evidence required |
|---|---|
| JUnit 5 and Mockito | Strict/inclusive budget boundaries, malformed or negative amounts, nullable constraints, unknown IDs, foreign evidence and duplicate picks. A forged model price never reaches a card |
| Spring Boot + PostgreSQL Testcontainers | Two tenants share SKU labels. Search, detail and hydration only return the caller's published, eligible records. Exercise pooled connection reuse, zero matches, stale import, changed price and deleted variants between ranking and rendering |
| Orchestration contract | Recorded synthetic provider responses cover malformed calls, extra tool attempts, prompt-like catalog text, timeout and ranking failure. Live smoke separately requires a configured provider and permitted catalog |
| Playwright | Authenticate, submit the keyboard request, inspect strict budget chip and three distinct grounded cards when three qualify. Repeat with one and zero matches, quota errors and provider outage |
| Review | Compare displayed SKU, evidence, available quantity predicate and minor-unit price against the merchant import. Inspect redacted trace across UI request, tool and database. Run lint, type checks, unit/integration/E2E tests and both application builds |
