# Product and system design

The shopper knows their budget and use case but often lacks the vocabulary for switch type, layout or connectivity. The paying customer is a specialty retailer with maintained SKU, price and availability data. Embed discovery in its existing storefront and link each recommendation to its merchant listing. This gives the retailer a pilot it can run before integrating checkout. Measure eligible sessions that reach a product page, zero-result rate, grounded recommendation accuracy and provider cost per session. Compare product-page visits against the merchant's existing search for equivalent traffic before claiming conversion lift.

The commercial differentiators are explanations traceable to SKU attributes, merchant isolation, and eventually revocable purchasing authority with a human approval trail. Pilot discovery requires permission to use the merchant's data, a refresh owner and an agreed freshness window. Show the import timestamp. Enabling orders requires a single inventory writer or a merchant reservation integration across all sales channels.

## Runtime boundaries

```text
Browser -> TLS ingress -> Next.js session/BFF -> Spring resource server
External agent (later) -> TLS ingress --------> Spring resource server
OIDC provider -> signed user / delegated access tokens
Spring orchestration -> OpenAI adapter
                    -> scoped tool dispatcher -> catalog / search
Spring commerce modules -> PostgreSQL primary -> transactional outbox
Outbox worker -> Kafka -> search projector / notifications / analytics
Search -> OpenSearch candidate IDs -> PostgreSQL hydration
Catalog -> optional Redis metadata cache
```

Keep one monorepo. Introduce apps/web for Next.js, React, TypeScript, Tailwind and shadcn/ui and services/commerce for the Spring Boot application. Keep HTTP adapters, application commands and repositories inside each business module. Modules call published application interfaces synchronously. Identity resolves principals and memberships. Delegation owns mandates and authorization. Catalog owns descriptive data and variant prices. Inventory owns availability and reservations. Checkout owns quotes, totals and approval binding. Orders owns confirmed snapshots and transitions. Payments owns provider references and reconciliation. Orchestration owns language interpretation and tool dispatch. It calls the same secured application operations as REST. An AIProvider port accepts typed tool definitions and returns typed calls or ranked evidence references. Keep SDK objects inside the OpenAI adapter.

Deploy web and Spring separately. Use private networking for services, database and brokers. Start with an external OIDC provider, PostgreSQL, Flyway and a Compose development environment. In production terminate TLS at ingress, encrypt internal connections and persistent storage, isolate migration privileges, use managed secrets and test backup restoration. GitHub Actions should validate/build immutable images and run migrations once per release. Use additive migrations compatible with the previous app during rollout.

## Identity and isolation

Use authorization code with PKCE, state and nonce for the web session. Store tokens server-side behind a Secure, HttpOnly, SameSite cookie. Spring Security validates signature, issuer, audience, lifetime and scopes. Resolve the active merchant through verified identity context and live membership. Selecting a storefront starts a membership check. A URL, header or model-provided ID cannot grant access. External delegated tokens must bind the human subject, authenticated agent client, audience and tenant. Effective permission is the intersection of token scopes, membership, ownership, active mandate and merchant policy. A service credential alone cannot purchase for a shopper.

Place tenant identity in every merchant-owned record, key lookup, projection, event and cache namespace. Enforce same-tenant parent references. Apply PostgreSQL row-level security with transaction-local tenant context established from the verified request on each borrowed connection. Use an application role without ownership, superuser or bypass privileges. Apply separate scoped roles to workers. Verify default denial and connection reuse between tenants. [PostgreSQL row security](https://www.postgresql.org/docs/current/ddl-rowsecurity.html)

## Conceptual domain

| Entity | Relationships and invariants |
|---|---|
| Tenant | Merchant boundary owning memberships, catalog, policy and integrations |
| User / Membership | Identity keyed by issuer and subject. Membership joins user to tenant and carries shopper or staff roles |
| Agent | Registered client with independent identity and lifecycle |
| AgentMandate | One grant from a tenant member to one agent. Actions, categories, currency, per-order and period limits, approval threshold, expiry and revocation version |
| Product | Merchant listing with category, descriptive facts, source reference and publication state |
| ProductVariant | Purchasable SKU belonging to one product. Holds variant attributes, authoritative currency, price and version |
| Inventory / Reservation | Balance per variant and location. Available equals on-hand less reserved. Reservation ties quantity to an order and has a release or fulfillment transition |
| Cart / CartItem | Versioned shopper-owned collection. Each line references one variant and positive quantity |
| CheckoutQuote | Immutable priced snapshot of cart version, lines, destination, discounts, tax, shipping, total, policy version and expiry |
| Approval | Authenticated human decision bound to exact quote digest, tenant, user, agent, expiry and single consumption |
| Order / OrderItem | At most one order per quote. Items retain SKU, description, quantity and price snapshots independent of later catalog edits |
| Payment | Order has zero or more attempts. Each has amount, currency, provider reference and independently verified state |
| IdempotencyRecord | Principal, agent if delegated, tenant, operation and key identify a request digest and committed result |
| AuditEvent | Append-only actor, represented user, tenant, decision, approver, resource, time and trace ID. Restrict access and retention |
| OutboxEvent | Durable event ID, tenant, aggregate ID/version, type, schema version and minimal payload written with the domain change |

## Checkout correctness

Quote creation reads the current cart, prices, availability, deterministic shipping, discounts and tax rules. Represent monetary amounts in integer minor units and carry currency. A quote records an offer for review and reserves zero units. Require explicit approval for every pilot order. Render the exact total and items on a first-party confirmation screen. A typed “yes” in the model transcript cannot create an approval.

At confirmation, authenticate the caller and verify access before returning any stored result. In one Spring transaction claim the idempotency key under a unique constraint. A matching committed digest returns the stored outcome, a changed digest conflicts. Concurrent duplicates wait for the winner or receive a retryable conflict. Lock the quote, approval, mandate and spending counters, and relevant price and inventory rows in a consistent order within each resource class. Recheck quote expiry, digest, approval, revocation, policy version, cart version, totals and stock. Serialize policy/cart updates against the versions used for acceptance. Evaluate daily/monthly spending using a defined merchant timezone and currency. Update counters in the same transaction.

Reserve only where available quantity covers the order. Consume approval and quote, persist order snapshots, audit, outbox and idempotent result, then commit. Any failed check rolls back all changes. A different key for the same quote still cannot create a second order. Changed terms require a fresh quote and approval. Use optimistic versions for carts where a user can resolve a conflict. Short row locks suit scarce stock where one winner must commit. Bound lock waits and retry transient database conflicts only with the original idempotency key. Keep model and payment network calls outside locks. [PostgreSQL locking](https://www.postgresql.org/docs/current/explicit-locking.html)

Pilot orders use merchant-approved offline settlement and carry an unpaid state. Later initiate payments through durable work with provider idempotency keys. Verify webhook signatures, deduplicate provider events and reconcile uncertain results before retry. Expired or cancelled unpaid orders release reservations once. Persist denied sensitive decisions in an independent audit transaction so rollback preserves the denial record.

## Read models, operations and growth

Use PostgreSQL lexical search first. Introduce OpenSearch when catalog size, fuzzy matching or facets justify it. Filter candidates by tenant at retrieval and hydrate from the primary with tenant, publication, budget and availability predicates. Hybrid ranking can merge lexical and embedding candidates behind the same interface. Track index age and missing candidates. A bounded database fallback or explicit temporary failure protects the primary during a search outage.

Use Spring Cache cache-aside for catalog metadata when repeated reads become expensive. Example key `catalog:{tenant}:{locale}:{product}:v{version}`, initial TTL ten minutes with jitter. Invalidate after committed catalog changes via outbox, let old version keys expire. On Redis timeout bypass with a concurrency-limited DB read. Price, stock, approval and order confirmation use authoritative reads. Keep rate-limit infrastructure failure separate from cache failure and enforce a conservative local cap.

Publish committed outbox events at least once with aggregate partition keys. Mark delivery after broker acknowledgment. A crash between acknowledgment and marking can duplicate delivery. Deduplicate by event ID in the consumer's transaction with its changes. Search writes use monotonic aggregate versions and tombstones to handle retries and deletes. Monitor oldest unpublished event, consumer lag and poison messages. Retain dead letters for diagnosis and replay. Kafka downtime delays projections while orders remain durable.

Propagate trace context from ingress through provider, tools, Spring, SQL and asynchronous event headers. Use Actuator, Micrometer, OpenTelemetry and structured redacted logs. Expose operations endpoints privately. Prometheus/Grafana track p95 latency, error rates, DB pool waits, cache hits, search latency, queue age, LLM latency/tokens/estimated cost, tool failures, approval denials and checkout conversion. Keep customer IDs out of metric labels. Apply Resilience4j deadlines, circuit breakers and bounded concurrency to remote calls. Preserve ordinary catalog and order access during provider outages.

| Stage | Deployment decision and trigger |
|---|---|
| Development | Compose PostgreSQL, web and Spring, local OIDC realm. Record baseline search plans and latency with realistic SKU distribution |
| Small production | Managed primary with backups, private subnets, ingress rate limits, stateless app replicas and shared server-side sessions. Exercise restore and rollback |
| Thousands of users | Load-test concurrent sessions and peak checkout. Tune tenant-leading indexes and pool limits first. Scale stateless workers by measured saturation. Add Redis for repeated reads, OpenSearch for search bottlenecks and Kafka for independent consumers |
| Large commercial | Isolate noisy tenants by quotas or database placement, partition large event/history data, scale projection workers by partition lag. Extract deployment units only when independent scaling or team ownership outweighs distributed consistency cost. Evaluate Kubernetes against operating capacity |

## Threat model

| Threat / trust boundary | Control and release check |
|---|---|
| SQL injection through filters | Parameterized JPA queries, enumerated sorts and bounded search input. Test malformed values as data |
| Cross-tenant or cross-shopper lookup | Membership, ownership, scoped queries, same-tenant references and RLS. Test guessed IDs, pooled connections and worker paths |
| Unauthorized agent / excessive permission | Separate client identity, narrow audience and action scopes, live mandate checks and human-only approval route. Test revoked and expired grants |
| Prompt injection in shopper or catalog text | Treat both as untrusted data. Fixed tool registry, typed arguments, no credentials in context, verified evidence references. Test instruction-like descriptions |
| Tool abuse and denial of service | One bounded search and one ranking step, request/body limits, deadlines, tenant and user quotas, separate provider concurrency pool. Verify 429 and bounded fallback load |
| Duplicate purchase or replay | Idempotency, unique quote consumption, short-lived single-use approvals bound to subject and total. Test parallel replay with same and different keys |
| Stale price / stock | Recompute totals and conditionally reserve under lock. Race a price update and two purchases of the final unit |
| Compromised credentials | Short-lived audience-specific tokens, revocation, secret rotation, merchant-admin MFA, sanitized logs and private data plane. Rehearse credential rotation |
| Browser session abuse | CSRF token and origin checks on cookie-authenticated writes, exact CORS allowlist, CSP, encoded rendering and secure headers. Test untrusted origins |
| Sensitive-data disclosure | Send only minimum product evidence and shopping intent to provider. Exclude tokens, customer details, payment data and raw prompts from telemetry. Verify redaction and tenant-scoped audit access |
