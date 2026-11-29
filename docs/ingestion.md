# Ingestion (M2)

## Flow
The `IngestScheduler` calls `IngestService.pollDueSources()` every 30 seconds. A source is due if it was never polled or if its poll interval is over. For each due source, the service fetches the URL, parses the body, stores new alerts, and publishes an `AlertStored` event on the `AlertBus`. It then saves the poll status in the table `source`. One failed source does not stop the others.

Set `ALERTTOOL_INGEST_ENABLED=false` to stop the job. The tests use this setting. `@EnableScheduling` is on `SchedulingConfig`, which is always active. Only `IngestScheduler` has the condition. Other `@Scheduled` jobs run when the ingest job is off.

## Alert types
Keys: `NATURAL_DISASTER`, `MARKET`, `NEWS`, `CUSTOM_RSS`. `GET /api/alert-types` gives the types and their capabilities (location, severity, keywords, user URL).

## Sources and fetchers
| Kind | Library | Alert types | Notes |
|---|---|---|---|
| `RSS` | Rome | market, news, custom RSS | ID is the guid, then the link. No severity, no location. |
| `GDACS` | Rome + foreign markup | natural disasters | External ID is `<guid>:<gdacs:episodeid>` (the guid alone if there is no episode ID). The guid is the event. A new episode with a higher alert level is a new alert. Severity from the alert level. Point from `georss:point`. Country is the ISO3 code. |
| `USGS` | Jackson 3 | natural disasters | Severity from the magnitude. Point from the geometry. |
| `NWS` | Jackson 3 | natural disasters | Severity from the NWS severity. Region codes are the UGC zone codes (for example `TXC001`), then the state codes in the format `US-<XX>` (for example `US-TX`). `XX` is the first two letters of the UGC code. A state code is in the list once. For a marine zone, `XX` is the marine area (for example `US-PZ`). The seed URL has `message_type=alert,update`, because a severity upgrade comes as an update. Each update has a new NWS `id`, so it is a new alert. Country is `USA`. No point (the alert has an area). |

Country codes are ISO 3166-1 alpha-3 for all sources (GDACS gives alpha-3).

## Severity mapping
| Source | Rule |
|---|---|
| GDACS | Green = LOW, Orange = HIGH, Red = EXTREME. |
| USGS | Magnitude below 4.5 = LOW, 4.5 to 5.99 = MEDIUM, 6.0 to 6.99 = HIGH, 7.0 or more = EXTREME. |
| NWS | Minor = LOW, Moderate = MEDIUM, Severe = HIGH, Extreme = EXTREME. "Unknown" = no severity. |

GDACS has no MEDIUM value. The plan does not define the exact mapping, so this is a decision of M2.

## Storage
Migration `V2__source_and_alert.sql` creates `source` and `alert` and seeds 10 default sources. The URL of a source is unique. An alert is unique by `(source_id, external_id)`. `IngestService` checks `AlertRepository.existsBySourceIdAndExternalId` before it saves an alert. Only one scheduler thread polls, so this check is safe. The unique key stays as the last guard. `SourceRepository.saveStatus` is a JPQL update of the status columns only, so a poll does not overwrite other columns (for example `enabled`).

Data access uses Spring Data JPA. The entities are in `model`, the repositories in `repository`. Hibernate Spatial maps `alert.location` to a JTS `Point`. The `text[]` columns map to `List<String>`. `source.owner_id` has a foreign key to `app_user` (migration `V5`, `ON DELETE SET NULL`; the trigger of migration `V6` runs before). The poller reads `SourceRepository.findPollable`: enabled shipped sources, and enabled sources of users with at least one enabled subscription. `FeedHttpClient` does not follow redirects by itself. It follows them by hand and, for a source with an owner, checks each host with `FeedUrlValidator`.

## HTTP rules
`FeedHttpClient` sends `User-Agent: alert-tool/<version>`, `If-None-Match` (ETag), and `If-Modified-Since`. A 304 answer gives status `NOT_MODIFIED`. The client reads at most `alerttool.ingest.max-body-bytes` bytes (default 5 MB, 5242880). A larger body stops the read and gives an `ERROR` status. RSS and GDACS bodies go to Rome as raw bytes through `XmlReader`, so the HTTP charset and the XML declaration apply (for example ISO-8859-1). JSON bodies are UTF-8. The poll intervals are 900 s for GDACS and 300 s for the other sources.

## Fixtures
`src/test/resources/fixtures` has trimmed copies of the real feeds (saved 2026-11-29). All shipped URLs answered with HTTP 200. The first Yahoo Finance URL in the draft (`finance.yahoo.com/news/rssindex`) gives 404, so the seed uses `feeds.finance.yahoo.com/rss/2.0/headline?s=^GSPC`.
