# 45-day roadmap

Assume one engineer, 45 focused development days, a merchant export and OIDC/provider access by day 5. Day 12 is the target for a real end-to-end discovery session. If catalog access slips, exercise the pipeline with labeled fixtures and keep the live pilot gate open.

**Day 12 status, 7 December 2026.** The implemented discovery flow passed seven Java tests, PostgreSQL isolation checks, the production web build, TypeScript checks and a Chrome journey through a loopback OIDC issuer and Responses fixture. The browser verified all three eligible fixture cards and the strict budget boundary. The live OpenAI smoke did not return recommendations. A separate model-access check returned HTTP 401. Merchant sign-off, an authorized export and freshness agreement, pilot identity configuration and a successful live query remain open. [Pilot runbook](discovery-pilot.md)

| Days | Priority | Deliverable and exit test |
|---|---|---|
| 1–3 | Must Have | Review contracts with merchant, record data rights, refresh cadence and fulfillment assumptions. Bootstrap monorepo, Compose, CI, Flyway and structured trace IDs |
| 4–6 | Must Have | OIDC login, tenant membership, RLS, approved catalog import and PostgreSQL search. Test two tenants against real PostgreSQL |
| 7–9 | Must Have | OpenAI adapter, validated search tool and evidence-bound ranking. Test malformed tool output and timeouts |
| 10–12 | Must Have | Next.js discovery UI, product links and displayed filters. Run the keyboard query live and verify every card against the source |
| 13–16 | Must Have | Product comparison using shared evidence, optimistic cart updates and accessibility checks. Test conflicting cart edits |
| 17–21 | Must Have | Checkout quotes, deterministic totals, policy evaluation and exact-quote human approval. Test expiry, revocation, changed cart and stale prices |
| 22–26 | Must Have | Offline-settlement order, reservation, idempotency, audit and outbox transaction. Force failure after reservation and verify full rollback. Race two buyers and retry confirmations |
| 27–29 | Must Have | Order history/status with ownership checks and merchant fulfillment updates. Test valid transitions and release on cancellation |
| 30–32 | Must Have | Security review, quotas, CSRF, redaction, dependency scanning, core metrics and traces. Re-run tenant and mandate tests |
| 33–35 | Should Have | Profile catalog reads. If justified, add Redis metadata caching and Kafka outbox delivery. Use Testcontainers to test cache outage, broker downtime, duplicate events and replay |
| 36–38 | Must Have | Playwright journey, load baseline and outage drills. Verify dependency failures preserve purchase invariants. Should Have if time permits: OpenSearch projection with stale-index and outage tests |
| 39–41 | Must Have | Deploy private merchant pilot, smoke test, restore backup, rehearse rollback and document onboarding, API contracts and incident procedures |
| 42–45 | Must Have | Fix release blockers, refresh ADRs and prepare career-fair demo. Rehearse discovery, human approval and duplicate confirmation with one resulting order. Keep a labeled recording for venue outages |

**Scope cut.** Drop optional read infrastructure before compressing authorization, concurrency or recovery testing. If offline fulfillment or stock ownership is unverified, release discovery only and demonstrate checkout in an explicitly labeled test tenant.

**Future.** Production payment and refund integrations, external assistant clients, multiple fulfillment locations, hybrid vector search, advanced spending policies, dedicated tenant placement and orchestration across regions. Schedule these against merchant demand and measured operating limits.
