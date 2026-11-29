# Alerting Tool

## Functional requirements
- See @pm_requirement.md
- Setup alerts 
  - RSS feeds
  - any public API-s we can subscribe to that's delivering news?
    - let the users bring in API keys if some need that
  - "natural disasters" -> must have some public alerting system, investigate how these work. 
  - Location-based
    - countries/provinces
    - radius around a specific coordinate
    - optional, e.g. breaking news and market alerts may not be limited to location
  - Time
    - Ideally the application should store an offset of what alerts have been sent out to which user.
- Get notified
  - Slack
  - Email
  - Anything else (Discord, App with push notifications) -> Out of scope, but make the code ready for the abstractions
- Admin view (quite vague as-is :))
  - Users have a login
  - They can manage their subscriptions
  - Admins are special users that can view/manage other users' subscriptions.
- Deliverable
  - Setup GitHub action to build and deploy to GHCR.
- Technology
  - Java 21, Spring Boot 4, Maven stack should be fine for backend. React for the admin view. Postgres for DB of users.

## Non-functional requirements
- None given, so let's make this as simple as possible.
- App should be able to scale horizontally, but we'll only deploy a single instance.
- Caching
  - Public alerts should be fetched once and sent out to users from Cache (maybe store last N days in DB as well)
  - Private alerts (BYOK) should go into a private repository.
  - Would Kafka make sense as the Alert-store?

## Homework requirements
- commits and meaningful commit messages
- prompt history
- evidence docs, drafts, scratches
  - create an evidence folder
- deliverables

## Out of scope
- Monitoring via Grafana, log collection, etc.
- Kafka for the alert store -> Too much effort for now, we already have a Database we can leverage.
- Detailed Market news feed (e.g. 'AAPL moved more than 5% in a day')
- OIDC logins (Facebook, Google, Microsoft account, etc.)
- BYOK private sources for news portals
- Actual horizontal scaling with ShedLock (so that app instances don't poll the same service)
- Deduplication of natural disasters from multiple sources
- H2 database for local runs, Testcontainers and the full docker stack is fine for now. I like H2 though for quick debugging.