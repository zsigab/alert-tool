# Implementation plan: alert-tool (MVP)

## Context
The PM asks for a tool that sends alerts about world events (breaking news, market movements, natural disasters) by email and Slack, with an admin view, and with space for more channels later. `docs/dev_plan.md` has the first developer draft. The repo has no code yet (no `pom.xml`).
This plan closes the gaps in the draft, records the decisions, and gives the build order for an MVP.

First step of execution: save this plan as `docs/plan.md`. In `CLAUDE.md`, state that `docs/plan.md` overrides `docs/dev_plan.md`.

## MVP scope
- User login (self-registration) and admin login (admin from `.env`).
- Admin dashboard.
- Alert types the user can subscribe to:
  - **Natural disasters** — GDACS, USGS, NWS together. The user does not select the source.
  - **Market movements** — default market news feeds.
  - **News** — default news feeds.
  - **Custom RSS** — the user gives a feed URL.
- Channels: email and Slack (incoming webhook).
- An open abstraction for more alert types and more channels.

Out of scope for MVP: BYOK (user API keys), price-threshold alerts, multi-instance operation, polygon location matching, monitoring.

## Decisions
| Topic | Decision | Reason |
|---|---|---|
| Alert store | **Postgres only. No Kafka.** | Low volume. We need Postgres anyway. Kafka keeps offsets per consumer group, not per user/subscription. A `delivery` table with a unique key gives the per-user "offset" and an audit log. An `AlertBus` interface keeps Kafka possible later. |
| Instances | Single instance. Plain `@Scheduled` jobs. | Simple. Multi-instance is an open point (see below). |
| Market | News feeds only, no price thresholds. | Same pipeline as news. |
| Login | Local login (email + BCrypt password, session cookie), self-registration. Admin from `.env`. OIDC (Google, GitHub, Facebook) stubs, disabled by default. | Simple now, open for later. |
| Location | Codes from the source (country/region) + radius (PostGIS `ST_DWithin`). Offered only for alert types that have location data. | No polygon import. |
| Packaging | One Docker image: React build inside the Spring Boot jar. | One artifact for GHCR. |
| Package | `com.zsigab.alerttool` | User request. |
| Data access | Spring Data JPA (Hibernate) with JPA entities. Hibernate Spatial maps the PostGIS `geography` columns to JTS `Point`. Flyway owns the schema (`ddl-auto: validate`). Native queries only where PostGIS functions are necessary (`ST_DWithin`). | Little CRUD, so JPA is simpler than hand-written `JdbcTemplate` SQL. Changed after M3 (user request). |
| Package layout | By type, not by feature (see "Architecture"). | User request after M3. |

## Alert types and sources
An **alert type** is what the user subscribes to. A **source** is where the app fetches data. One type can have many sources. The app ships the types and their default sources.

| Alert type | Sources (shipped) | Location filter | Severity filter | Keyword filter |
|---|---|---|---|---|
| Natural disasters | GDACS RSS (world; point + country), USGS earthquakes GeoJSON (point), NWS active alerts API (US; state/zone codes) | yes | yes | yes |
| Market movements | Default RSS feeds, for example CNBC Markets, MarketWatch, Yahoo Finance | no | no | yes |
| News | Default RSS feeds, for example BBC World, The Guardian World, Al Jazeera, NPR | no | no | yes |
| Custom RSS | URL from the user | no | no | yes |

Notes:
- Free market/news APIs (Finnhub, Alpha Vantage, Marketaux, NewsAPI, Guardian Open Platform) all need an API key. With BYOK out of scope, RSS is the MVP default. **GDELT DOC API** is free, needs no key, and has geo data. It is a good next source for "News" with location. Confidence for the feed URLs: medium — M2 checks each URL and saves a fixture.
- Severity mapping to one scale `LOW | MEDIUM | HIGH | EXTREME`: GDACS green/orange/red; USGS magnitude bands; NWS Minor/Moderate/Severe/Extreme.
- Shared fetch: each source is fetched once, independent of the number of subscribers. Custom RSS sources are unique by URL, so two users with the same URL share one fetch.
- Admins can enable/disable default sources and see their poll status. Users cannot see the source list of the shipped types.
- External API rules: send a generic `User-Agent` (`alert-tool/<version>`, no personal data; NWS requires one). Use `ETag` / `If-Modified-Since`. Respect a minimum poll interval per source (default 5 min, GDACS/USGS/NWS from their update rate).

## Gaps found in `dev_plan.md` and how we close them
1. **Filter criteria.** Keywords (all types) and minimum severity (where the type supports it).
2. **No location data.** The UI does not offer the location filter for types without location data (driven by type capabilities from the API).
3. **Backlog flood.** A subscription matches only alerts with `published_at >= subscription.created_at`.
4. **Duplicates.** Same item fetched twice → unique key `(source_id, external_id)`. Same alert sent twice → unique key `(subscription_id, alert_id, channel_id)`.
5. **Delivery failures.** Exponential backoff: 1 s, 2 s, 4 s, 8 s, 16 s; max 5 tries; then status `FAILED` with the error text. The admin dashboard shows failed deliveries.
6. **Scheduling.** Single instance now. Open point for scaling.
7. **Secrets at rest.** The Slack webhook URL comes from the user. Store it encrypted (AES-GCM, key from env `ALERTTOOL_ENCRYPTION_KEY`).
8. **Retention.** Purge job for old alerts and deliveries (default 30 days). Late step.
9. **Channel setup.** Slack: per-user incoming webhook. Email: SMTP from config; Mailpit for local runs.
10. **Who manages sources.** The app ships alert types and default sources. Admins enable/disable them. Users add only Custom RSS.
11. **User creation.** Self-registration. First admin from `.env`.
12. **Health check.** Actuator `/actuator/health` for the container.
13. **External API etiquette.** See "External API rules" above.
14. **Spring Boot 4 compatibility.** Check Rome, Testcontainers, frontend-maven-plugin versions against Spring Framework 7 / Jackson 3 in M1.
15. **Cross-source duplicates** (new). GDACS also reports USGS earthquakes. MVP: no cross-source deduplication. Open point.

## Architecture
One Maven module, base package `com.zsigab.alerttool`. Packages are by type (layer), not by feature. Inside `service`, a subpackage holds one area.
- `config` — Spring configuration (`SchedulingConfig`; later the security configuration).
- `model` — JPA entities and their enums: `Source`, `Alert`, `Subscription`, `Channel`, `Delivery`, `Severity`, `SourceKind`, `LocationMode`, `ChannelType`, `DeliveryStatus`. Later `AppUser`.
- `repository` — Spring Data JPA repositories: `SourceRepository`, `AlertRepository`, `SubscriptionRepository`, `ChannelRepository`, `DeliveryRepository`.
- `controller` — REST controllers. `AlertTypeController`: `GET /api/alert-types` returns types and capabilities for the UI. Later the user and admin endpoints.
- `service` — `AlertBus` (in-process Spring events now), `SpringEventAlertBus`, the event `AlertStored`.
- `service.alerttype` — `AlertTypeDefinition` interface (`key()`, `displayName()`, `capabilities()` = location / severity / keywords / user URL). One Spring bean per type: `NaturalDisasterType`, `MarketType`, `NewsType`, `CustomRssType`. New type = new bean + its sources.
- `service.ingest` — `IngestService` (fetch, store new alerts, publish), `IngestScheduler` (polls due sources).
- `service.ingest.fetcher` — `SourceFetcher` interface with `RssFetcher` (Rome), `GdacsFetcher`, `UsgsFetcher`, `NwsFetcher`. `FeedHttpClient`. A fetcher makes new `Alert` entities. The ingest service sets the source and saves them.
- `service.subscription` — `SubscriptionMatcher` (SQL prefilter on type, source, severity, location; keywords in Java), `MatchRules`.
- `service.notification` — `NotificationSender` SPI (`channelType()`, `send(channel, alert)`), `EmailSender`, `SlackWebhookSender`, `DeliveryPlanner` (writes the `delivery` rows), `DeliveryDispatcher` (sends, retry/backoff), `DeliveryScheduler`, `ChannelService` (checks and saves channels), `AesGcmCipher` (encrypts channel targets), `BackoffPolicy`. Discord/push later = new sender + enum value.
- `service.user` / `config` (security) — Spring Security, local login, registration, roles `USER`/`ADMIN`, admin bootstrap from env, OIDC stub (`spring-boot-starter-oauth2-client`, config in profile `oidc`, `OidcUserService` that maps to `app_user`; disabled by default).
- `controller` (admin) — admin REST endpoints.
- `model.converter` — JPA `AttributeConverter` for encrypted columns (`EncryptedStringConverter`).
- `frontend/` — React + Vite + TypeScript, built by `frontend-maven-plugin` into `static/`.

Flow: poll source → normalize → store alert → publish on `AlertBus` → matcher writes `delivery` rows (`PENDING`) → dispatcher sends → `SENT` / retry / `FAILED`.

## Data model (Flyway, PostGIS image)
- `app_user(id, email unique, password_hash null, role, auth_provider, provider_subject, created_at)`
- `source(id, alert_type, kind, url, config jsonb, owner_id null, enabled, poll_interval, last_polled_at, last_status, etag)` — unique `url` for RSS
- `alert(id, source_id, alert_type, external_id, title, summary, link, severity null, published_at, fetched_at, location geography(Point) null, country_codes text[], region_codes text[])` — unique `(source_id, external_id)`
- `channel(id, user_id, type, config_enc, enabled)`
- `subscription(id, user_id, name, alert_type, source_id null (custom RSS), keywords text[], min_severity null, location_mode NONE|AREA|RADIUS, country_codes text[], region_codes text[], center geography null, radius_km null, enabled, created_at)` + `subscription_channel(subscription_id, channel_id)`
- `delivery(id, subscription_id, alert_id, channel_id, status, attempts, next_attempt_at, last_error, sent_at)` — unique `(subscription_id, alert_id, channel_id)`

## Milestones (commits in `commit-message` skill format)
- **M0 Docs.** Save this plan to `docs/plan.md`. Add a line to the `Documentation` section of `CLAUDE.md`: "`docs/plan.md` overrides `docs/dev_plan.md`. If they conflict, follow `docs/plan.md`." Add `docs/adr/0001-postgres-instead-of-kafka.md`. Keep `docs/dev_plan.md` unchanged as evidence of the first draft.
- **M1 Skeleton + CI.** `pom.xml` (Java 21, Spring Boot 4), Flyway, Actuator health, `docker-compose.yml` (postgis/postgis, mailpit, app), `.env.example`, multi-stage `Dockerfile`, `.github/workflows/build.yml` (`mvn verify` → build → push `ghcr.io/<owner>/alert-tool:<sha>` + `latest` on `main`, version tag on `v*`; `permissions: packages: write`).
- **M2 Alert types + ingestion.** `AlertTypeDefinition` beans, sources, fetchers (RSS, GDACS, USGS, NWS), default sources seeded by Flyway. Parser tests with saved fixtures.
- **M3 Subscriptions + matching.** Entity, matcher, keyword/severity/location rules, start-time rule.
- **M4 Notification.** Channels (encrypted Slack URL), email + Slack senders, dispatcher with backoff (1 s ×2, max 5).
- **M5 Security + REST API.** Registration, login, admin bootstrap from `.env`, OIDC stub, user endpoints, admin endpoints.
- **M6 React UI.** Register/login; my channels; my subscriptions (type picker → filters from capabilities; radius as lat/lon/km fields); my custom RSS. Admin: users and their subscriptions, sources (enable/disable, poll status), delivery log with failed deliveries.
- **M7 Finish.** Retention purge job, README (local run, env variables), docs update, evidence folder check.

## Verification
- Unit tests: parsers (fixtures), severity mapping, matcher rules (location, keywords, severity, start time), backoff calculation.
- Integration tests: Testcontainers PostGIS (`@ServiceConnection`), WireMock for feeds and Slack webhook, GreenMail for SMTP. One end-to-end test: feed item → alert → delivery → email received.
- `mvn verify` green. The commit hook runs `mvn test`.
- Manual: `docker compose up`, register a user, add a Mailpit email channel and a "Natural disasters" subscription, see the email in the Mailpit UI. Log in as admin, see the delivery.
- CI: push a branch, check the workflow. On `main`, the image appears in GHCR.

## Open points (not blocking)
- **Horizontal scaling:** add ShedLock for pollers and `FOR UPDATE SKIP LOCKED` in the dispatcher.
- **Cross-source deduplication** for natural disasters (same event in GDACS and USGS).
- **BYOK** sources (Finnhub, NewsAPI) with encrypted user keys.
- **GDELT** as a news source with location.
- Digest / rate limit per user (MVP: send each alert at once).
- Email channel verification (MVP: none).
