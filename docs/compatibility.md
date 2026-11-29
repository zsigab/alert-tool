# Compatibility check (plan item 14)

Date of check: 2026-11-29. Source: Maven Central metadata.

| Part | Version | Note |
|---|---|---|
| Spring Boot | 4.2.0 | Uses Spring Framework 7 and Jackson 3. Java 21. |
| Testcontainers | 2.x (managed by Spring Boot 4.2.0) | Do not set a version. Spring Boot 4 needs the 2.x artifact names (`testcontainers-postgresql`). Used in M1 by `PostgisMigrationTest` with `@ServiceConnection`. |
| Rome | 2.1.0 | Rome has no Jackson dependency. It uses JDOM. No conflict with Jackson 3. Spring Boot does not manage it, so the pom sets `rome.version`. M2 added the dependency. The parser tests (`RssFetcherTest`, `GdacsFetcherTest`) confirm that Rome 2.1.0 works with Spring Boot 4.2.0. JSON sources use Jackson 3 (`tools.jackson`). |
| frontend-maven-plugin | 2.0.2 (latest 2.x) | A Maven plugin. It does not depend on Spring or Jackson. Added in M6. The plugin installs Node v22.12.0 in `frontend/node/` and runs Vite 7, React 19 and Vitest 3. See `docs/ui.md`. |
| Hibernate ORM + Hibernate Spatial | 7.4.15.Final (managed by Spring Boot 4.2.0) | Added after M3 with `spring-boot-starter-data-jpa` and `hibernate-spatial`. JTS 1.19.0 comes with Hibernate Spatial. No PostGIS JDBC driver is necessary. `ddl-auto: validate` accepts the `geography(Point,4326)` and `text[]` columns. |
| Spring Security | managed by Spring Boot 4.2.0 | Added in M5: `spring-boot-starter-security`, `spring-boot-starter-security-oauth2-client` and (test) `spring-boot-starter-security-test`. BCrypt for passwords. |
| Flyway | managed by Spring Boot | Needs `spring-boot-starter-flyway` and `flyway-database-postgresql` in Spring Boot 4. |

Spring Boot 4 splits the auto-configuration into modules. Test classes moved too. Example: `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`.
