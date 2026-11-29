# alert-tool

alert-tool reads public feeds and sends alerts to users. A user subscribes to an alert type
(natural disasters, market movements, news or a custom RSS feed). The user adds filters
(keywords, minimum severity, location). The app sends each match to the email or Slack channels of the user.

Stack: Java 21, Spring Boot, PostgreSQL with PostGIS, React UI. Maven builds all of it.

## Run with Docker Compose
1. Copy `.env.example` to `.env`. Change the values.
2. Make an encryption key: `openssl rand -base64 32`. Put it in `ALERTTOOL_ENCRYPTION_KEY`.
3. Start the stack: `docker compose up --build`.
4. Open `http://localhost:8080`. Register a user, or log in as the admin from `.env`.
5. Open Mailpit at `http://localhost:8025` to see the emails that the app sends.

Compose starts PostGIS, Mailpit (SMTP on port 1025) and the app. The app health check is `/actuator/health`.

## Run locally
You need Java 21, Maven and a PostGIS database. Docker can run the database:
`docker compose up db mailpit`.

```
export ALERTTOOL_ENCRYPTION_KEY=$(openssl rand -base64 32)
export ALERTTOOL_ADMIN_EMAIL=admin@example.com
export ALERTTOOL_ADMIN_PASSWORD=change-me-now
export SPRING_MAIL_HOST=localhost SPRING_MAIL_PORT=1025
mvn spring-boot:run
```

The database defaults match the Compose database (`localhost:5432`, user and password `alerttool`).
Flyway makes the tables at start-up.

## Build and test
- `mvn verify` builds the UI, runs the unit tests and runs the integration tests.
- The integration tests use Testcontainers. They need Docker. Without Docker, they are skipped.
- `-Dfrontend.skip=true` skips the UI build and the UI tests.

## Environment variables
| Variable | Default | Meaning |
|---|---|---|
| `ALERTTOOL_ENCRYPTION_KEY` | none (required) | 32 random bytes in Base64. Encrypts the channel targets. The app does not start without it. |
| `ALERTTOOL_ADMIN_EMAIL` | empty | Email of the admin account. The app makes the account at start-up. |
| `ALERTTOOL_ADMIN_PASSWORD` | empty | Password of the admin account (8 to 72 bytes). With both admin values empty, there is no admin. |
| `ALERTTOOL_DB_URL` | `jdbc:postgresql://localhost:5432/alerttool` | JDBC URL of the database. |
| `ALERTTOOL_DB_USER` | `alerttool` | Database user. |
| `ALERTTOOL_DB_PASSWORD` | `alerttool` | Database password. |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | `alerttool` | Used by Docker Compose for the database and the app connection. |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT` | none | SMTP server. Without a host, email sends fail. Compose sets Mailpit. |
| `ALERTTOOL_MAIL_FROM` | `alert-tool@localhost` | Sender address of the emails. |
| `ALERTTOOL_INGEST_ENABLED` | `true` | Set to `false` to stop the feed poll job. |
| `ALERTTOOL_NOTIFICATION_ENABLED` | `true` | Set to `false` to stop the send job. |
| `ALERTTOOL_RETENTION_ENABLED` | `true` | Set to `false` to stop the purge job. |
| `ALERTTOOL_RETENTION_DAYS` | `30` | The purge job deletes alerts (and their deliveries) that the app fetched more than this number of days ago. |
| `ALERTTOOL_OIDC_<PROVIDER>_CLIENT_ID`, `..._CLIENT_SECRET` | `unset` | External login for `GOOGLE`, `GITHUB` and `FACEBOOK`. Use with `SPRING_PROFILES_ACTIVE=oidc`. |

## Documentation
The `docs/` folder has the plan (`docs/plan.md`), the requirements and one file for each area
(ingestion, subscriptions, notification, security and API, UI, retention).
