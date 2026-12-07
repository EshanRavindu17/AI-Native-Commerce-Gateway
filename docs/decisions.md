# Architecture decision records

Proposed for the first merchant pilot. Each row records the problem, selected design, alternative and consequences to revisit during implementation.

| ADR | Context and decision | Alternative considered | Benefit, cost and review trigger |
|---|---|---|---|
| 001 · Commerce boundary | Inventory, orders and approvals must commit together. Use a modular Spring monolith in one monorepo with separately deployable Next.js | Independent order and stock services | Local rollback and atomic contract changes. Shared deployment couples releases. Extract when teams or scaling needs diverge |
| 002 · Authority | Concurrent buyers need consistent stock, quotes and order history. Use PostgreSQL with constraints, locks and Flyway | Distributed document stores per aggregate | One ACID boundary. Hot variants serialize confirmations. Measure lock waits before splitting |
| 003 · Tenant isolation | Merchants share infrastructure. Use verified membership, scoped references and RLS | Database per merchant | Lower operating cost with layered isolation. Queries and workers need tenant context. Revisit dedicated storage for contractual isolation |
| 004 · Agent authority | Language input and catalog descriptions are untrusted. Use typed tools, evidence references and deterministic rules | Free-form responses or direct model database access | Auditable and provider-portable. Restricted explanations require maintained evidence mappings |
| 005 · Human approval | A shopper's discovery session may outlive a price or mandate. Bind approval to a short-lived quote and revalidate at commit | Standing authority alone | Makes accepted terms demonstrable. Requires another interaction and reapproval on changes |
| 006 · Event delivery | A database commit can succeed while the broker is down. Write outbox locally, relay to Kafka when downstream consumers exist | Synchronous dual writes or distributed transactions | Durable intent and independent consumers. Requires duplicate handling, backlog monitoring and replay |
| 007 · Read acceleration | Discovery tolerates bounded staleness. Start with PostgreSQL, add Redis cache-aside and OpenSearch projections after measurement | Deploy every read system on day one | Smaller early failure surface. Later projections add lag and hydration work. Track search relevance and database pressure |

An interview walkthrough can start with two buyers approving the last keyboard. Trace the stock predicate, the loser’s rollback and the winner’s durable event. Then retry the winner’s request after a lost response and explain why a different idempotency key still cannot reuse the quote.
