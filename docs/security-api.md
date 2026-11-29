# Security and REST API (M5)

## Login
- Local login: email and password. The password hash is BCrypt. The session is a cookie (`JSESSIONID`, `HttpOnly`, `SameSite=Lax`).
- `POST /api/register` (JSON `{"email","password"}`) makes a user with the role `USER`. The email is saved in lower case. The password needs 8 characters and at most 72 bytes (BCrypt limit). A used email gives 409.
- `POST /api/login` (form fields `email` and `password`) gives 200 and the session cookie, or 401. `POST /api/logout` gives 200.
- `GET /api/me` gives `{id, email, role}`.
- Known limit: there is no lock after many wrong passwords, and the registration answer shows that an email is used. Both are open points after the MVP.

## CSRF
CSRF protection is on. Each response sets the cookie `XSRF-TOKEN`. The UI must send its value in the header `X-XSRF-TOKEN` for each `POST`, `PATCH` and `DELETE` request (also `register` and `login`). A `GET` request (for example `/api/me`) gives the first cookie, also if the answer is 401.

## Access rules (`SecurityConfig`)
| Path | Access |
|---|---|
| `/actuator/health/**` | public |
| `POST /api/register`, `POST /api/login` | public |
| `/api/admin/**` | role `ADMIN` |
| all other `/api/**` (also `/api/alert-types`) | logged-in user |
| all other paths (UI files) | public |

The API answers 401 (no redirect) if the user is not logged in. Errors have the body `{"error": "..."}`: 400 for a bad request, 404 for an unknown object or an object of another user, 409 for a conflict.

## Admin account
`AdminBootstrap` reads `ALERTTOOL_ADMIN_EMAIL` and `ALERTTOOL_ADMIN_PASSWORD` (`alerttool.admin.*`) at start-up. The environment is the source of truth: it makes the admin, or it sets the role `ADMIN` and the password of an existing local user with this email. Each other account loses the role `ADMIN` at start-up, so an old admin does not keep the role after a change of the email. If both are empty, there is no admin (the app logs a warning). If only one is set, or a value is not valid, the app does not start.

## User endpoints
- `GET /api/alert-types` (M2): types and capabilities.
- `GET|POST /api/channels`, `PATCH|DELETE /api/channels/{id}`. The body of `POST` is `{"type": "EMAIL"|"SLACK", "target"}`. The answer never shows a Slack webhook URL (only `https://<host>/...`). Limit: `alerttool.limits.max-channels` (10).
- `GET|POST /api/subscriptions`, `PATCH|DELETE /api/subscriptions/{id}`. `PATCH` takes `{"enabled": true|false}`. Limits: `alerttool.limits.max-subscriptions` (50) and `alerttool.limits.max-sources` (10 custom feeds that one user made).
  - `POST` body: `name`, `alertType`, `feedUrl` (custom RSS only), `keywords`, `minSeverity`, `locationMode`, `countryCodes`, `regionCodes`, `latitude`, `longitude`, `radiusKm`, `channelIds` (1 to 10 channels of the user).
  - `SubscriptionService` checks the request against the capabilities of the type: a location or severity filter for a type without that data gives 400. A feed URL for a type without a user URL gives 400.
  - Custom RSS: `FeedUrlValidator` accepts only `http` and `https` URLs with a public address (no loopback, private, link-local, unique-local, shared (100.64.0.0/10), benchmark (198.18.0.0/15), reserved (192.0.0.0/24, 240.0.0.0/4) or multicast address, no user info). IPv6 forms with an IPv4 address (NAT64, 6to4, IPv4-compatible, IPv4-mapped) are checked with the IPv4 address. The service saves the URL in a normal form: lower-case scheme and host, no default port, no fragment. So the same feed in another letter case gives the same source. The service then makes a `source` (kind `RSS`, `owner_id` = user) or uses the source with the same URL (one fetch for all users). A URL of a shipped source or of a disabled source gives 409. The source and the subscription are saved in one transaction. `FeedHttpClient` follows redirects by hand (at most 5). For a source with an owner it checks the host again before each poll and before each redirect target, so a redirect to a private address, or a host that later changes to a private address, is refused. Limit: the check and the connection are two separate DNS lookups, because the JDK `HttpClient` cannot connect to a checked address. They give the same address only while the JVM DNS cache holds the entry. The application sets `networkaddress.cache.ttl` to 30 seconds at start-up if the operator did not set it. A change of the address between the two lookups, after the cache entry expires, is not covered. Add an egress filter at network level to cover it. A source of a user is polled only while at least one enabled subscription uses it (`SourceRepository.findPollable`). When the last subscription of a source of a user is deleted, the service deletes the source. If other users still use the source and the owner has no other subscription on it, the source goes to the remaining subscriber with the smallest user ID (the rule of `V6`). So the old owner is not counted against `max-sources` any more. Create and delete lock the source row (`SELECT ... FOR UPDATE`), so a parallel create and delete of the same feed cannot lose a subscription. Migration `V6` makes the same for the delete of a user: it deletes the sources that no other user uses and gives the other sources to a remaining subscriber. Set `alerttool.custom-rss.allow-private-hosts=true` only in tests.

## Admin endpoints (`/api/admin`)
- `GET /summary`: counts of users, subscriptions, channels, sources and deliveries for each status.
- `GET /users`, `GET /users/{id}/subscriptions`.
- `GET /sources`, `PATCH /sources/{id}` (`{"enabled"}`). The update writes only the column `enabled`, so it does not overwrite the poll status.
- `GET /deliveries?status=FAILED&limit=50`: newest first, at most 200.

## Tables (migration `V5__app_user.sql`)
`app_user(id, email unique, password_hash null, role USER|ADMIN, auth_provider LOCAL|GOOGLE|GITHUB|FACEBOOK, provider_subject null, created_at)`. The migration adds foreign keys: `channel.user_id` and `subscription.user_id` (`ON DELETE CASCADE`), `source.owner_id` (`ON DELETE SET NULL`). The trigger `app_user_release_sources` (migration `V6`) runs before the delete of a user, so no source stays without owner.

## External login (OIDC stub)
Off by default. Start with the profile `oidc` (`SPRING_PROFILES_ACTIVE=oidc`) and set the client IDs and secrets (`ALERTTOOL_OIDC_<PROVIDER>_CLIENT_ID` and `..._CLIENT_SECRET`; see `application-oidc.yml`). `AppOidcUserService` (Google) and `AppOAuth2UserService` (GitHub, Facebook) map the login to a row of `app_user` (first login makes the user, role `USER`). They do not link to an existing account by email, because a provider may not check the email: an email of another account gives a refused login. The login starts at `/oauth2/authorization/<provider>`. No test calls a real provider. The mapping classes have unit tests with mocks.
