# Running discovery through day 12

## Merchant onboarding

The pilot assumes one merchant, LKR, one fulfillment location and a complete catalog snapshot. The repository contains synthetic fixtures. Merchant authorization, export location, named refresh owner, maximum snapshot age and permission to send product attributes to the configured language provider require merchant confirmation. Record those decisions before using merchant data. Discovery makes no stock reservations or fulfillment promises.

## Start the pilot

1. Run the database and Flyway instructions in the repository README. Apply through V5 and grant the backend database login commerce_cart_editor alongside commerce_catalog_reader. Import a dated, authorized snapshot with the offline importer.
2. Configure an OIDC confidential web client with the exact callback URL `WEB_ORIGIN/auth/callback`, authorization code, PKCE S256 and the scopes `openid catalog.read cart.write`. Configure the issuer to issue an access token for the catalog audience and include the shopper's active `tenant_id`. Register the issuer/subject membership as described in the README.
3. Provision a `commerce.discovery_grant` row for the same tenant, issuer and subject with an explicit expiry. This grants that shopper use of the first-party read-only discovery assistant. Deleting the row revokes the grant. Direct catalog search still uses the shopper's catalog membership.
4. Start the packaged commerce service with its existing database and resource-server settings. Set `OPENAI_API_KEY` in the backend environment. Optionally set `OPENAI_MODEL` to a Responses model supporting strict function calls. The default is `gpt-4.1-mini`.
5. In `apps/web`, run `npm ci`, `npm run build -- --webpack` and `npm start`. Use Node 22 or a compatible supported Next.js runtime. Configure the web process with `WEB_ORIGIN` (canonical browser origin), `COMMERCE_URL` (private Spring service URL), `CATALOG_ISSUER`, `OIDC_CLIENT_ID` and `OIDC_CLIENT_SECRET`. Use HTTPS for the pilot. HTTP is supported for loopback development.
6. Sign in and enter “I need a mechanical keyboard under Rs. 20,000 for programming.” Check the displayed comparator, price, title, listing URL, evidence and source date against the merchant export. An empty result is valid when the merchant has no qualifying offers.

## Request and trust boundaries

The browser receives an opaque HttpOnly session cookie. The Next.js process stores the access token server-side, checks exact origin on POST and forwards only the token and request body to the fixed Spring route. The pilot uses a bounded in-memory session store for one web instance. A restart requires sign-in. Shared sessions are a prerequisite for multiple web replicas.

Spring checks scope, membership and the discovery grant before interpreting a prompt. A typed provider adapter sends one interpretation request and, when candidates exist, one ranking request. Search arguments pass backend validation. Each database operation runs in its own short transaction. The final read reapplies tenant, availability, budget, freshness and grant checks. Evidence must match the original and current variant before it can appear on a card. Price and links come from the final database read. A failed ranking can return labeled catalog results. A failed interpretation leaves the shopper a structured search form. The API returns a request trace ID for support.

Eight concurrent discovery requests per Spring instance bound provider concurrency. Tenant quotas, shared sessions and commercial observability belong to later deployment work. The OpenAI transport uses a 15-second request deadline, disables parallel tool calls and requests no response storage. [Responses function calling](https://developers.openai.com/api/docs/guides/function-calling)

## Repeatable acceptance run

The catalog CI workflow provisions a disposable PostgreSQL instance, applies Flyway migrations, verifies RLS, runs the Java tests, packages the service and builds the web app. Playwright starts a loopback OIDC issuer, a test-only Responses endpoint, the packaged Spring service with a test-classpath provider, and Next.js. The test signs in with PKCE, reads actual PostgreSQL records, checks all three fixture cards, exercises provider failure and empty catalog search, then signs out. The fourth fixture is exactly Rs. 20,000 and must be excluded.

To repeat locally follow the fixture and role setup in the workflow against a disposable database. From `apps/web`, run `npm test` after packaging both applications. Install Chromium with `npx playwright install chromium` or set `BROWSER_CHANNEL=chrome` to use an installed Chrome. An explicit `LIVE_OPENAI_SMOKE=1` run starts the production backend adapter with the configured API key and sends the synthetic keyboard query and eligible fixture records to OpenAI. It still uses the test merchant and loopback issuer. Keep the live merchant acceptance result separate from this test.

## Comparing products and editing a cart

Search for keyboards and select Compare on two or three cards. The table aligns prices and merchant attributes by name. A missing attribute displays as “Not listed.” Add a variant to the cart and use its quantity controls. The cart persists for that shopper and merchant in PostgreSQL for the lifetime of the database. The local demo starts with a new disposable database each run.

To try a conflict, open the same signed-in page in two tabs after adding an item. Increase its quantity in the first tab, then try an edit in the second. The second tab reloads the saved cart and asks you to review it before retrying. Editing a cart does not reserve stock; checkout will revalidate it in a later stage.
