# React UI (M6)

## Build
- Source: `frontend/` (React 19, Vite, TypeScript). Maven builds it with `frontend-maven-plugin` (version in `pom.xml`).
- The plugin installs its own Node (`node.version` in `pom.xml`) in `frontend/node/`. It runs `npm ci`, `npm run test` (Vitest) and `npm run build`.
- Vite writes the files to `target/classes/static`. Spring Boot serves them from the jar. The Dockerfile builds the same way, so the image has the UI.
- Use `-Dfrontend.skip=true` to skip the UI build and the UI tests. Then `UiServingTest` fails, because the files are missing.
- Dev mode: run `npm run dev` in `frontend/`. Vite proxies `/api` to `localhost:8080`.

## Routes
The UI uses hash routes (`#/channels`), so the server needs no rule for UI paths.
| Route | Page |
|---|---|
| (not logged in) | Login and registration. |
| `#/` | My subscriptions, with the form for a new subscription. |
| `#/channels` | My channels (email and Slack). |
| `#/admin` | Admin only: dashboard, users and their subscriptions, sources, delivery log. |

## Behavior
- The UI calls `GET /api/me` at start. A 401 answer means "not logged in". This call also sets the `XSRF-TOKEN` cookie.
- After a logout the CSRF cookie is gone. The UI calls `GET /api/me` again to get a new cookie. The login page does the same call if the cookie is missing.
- When an API call gives 401 (the session ended), the UI calls `GET /api/me` and shows the login page.
- Each `POST`, `PATCH` and `DELETE` request sends the cookie value in the header `X-XSRF-TOKEN` (`frontend/src/http.ts`).
- The subscription form shows only the filters that the type supports (`capabilities` from `GET /api/alert-types`): keywords, minimum severity, location, feed URL. The radius filter has the fields latitude, longitude and km. A custom RSS subscription makes the custom feed (the type with `userUrl`).
- The admin page shows failed deliveries in red. The delivery log can filter by status. The admin can enable and disable a source.
- The UI hides the admin link for a user. The server checks the role for each `/api/admin` call.

## Tests
- `http.test.ts`: CSRF header, error text, cookie reading.
- `subscriptionForm.test.ts`: the request that the form builds for each capability set, and the checks of the values.
- `UiServingTest` (Java): the UI files (`/`, `/index.html`, a hashed asset) are in the app and are public. The API still needs login.
- `CsrfCookieTest` (Java): a GET call after a logout sets a new CSRF cookie.
