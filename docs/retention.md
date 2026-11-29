# Retention (M7)

## What it does
`RetentionScheduler` calls `RetentionService.purge()` every 6 hours (`alerttool.retention.interval`). The first run is one minute after start-up.
`purge()` runs in one transaction. It deletes the deliveries of the old alerts, then the old alerts.
An alert is old if `fetched_at` is before "now" minus `alerttool.retention.days` (default 30, env `ALERTTOOL_RETENTION_DAYS`). A value below 1 stops the start-up.
Set `alerttool.retention.enabled=false` (env `ALERTTOOL_RETENTION_ENABLED`) to turn the job off. The tests turn it off.

The job uses `fetched_at`, not `published_at`. A feed can hold items that are older than the limit. With `published_at`, the job would delete such an item at each run, and the poll job would add it again.

A failed run is logged (only the exception class). The next run tries again.
The job runs in the scheduler pool (`spring.task.scheduling.pool.size` is 3).

## Known limit
A feed can keep an item for longer than the retention time. After the purge, the next poll adds the item again as a new alert. If a subscription is older than the item, it matches the item and the app sends it a second time. This is rare for the default feeds (they hold recent items). Single instance only.

## Tests
- `RetentionServiceTest`: the cut-off time, the delete order, the check of the days, the scheduler.
- `RetentionPurgeIntegrationTest`: runs against PostGIS. Old alerts and their deliveries go. New ones stay.
