# Notification (M4)

## Flow
New alert -> `AlertStored` event -> `DeliveryPlanner` -> `delivery` rows (`PENDING`) -> `DeliveryDispatcher` -> sender -> `SENT`, a new try, or `FAILED`.

## Tables (migration `V4__channel_and_delivery.sql`)
- `channel(id, user_id, type, config_enc, enabled)`. `type` is `EMAIL` or `SLACK`. `config_enc` holds the target (email address or Slack webhook URL), encrypted. `user_id` has a foreign key to `app_user` since migration `V5` (`ON DELETE CASCADE`).
- `subscription_channel(subscription_id, channel_id)`. It links a subscription to its channels. `ChannelRepository.link` writes it. `ChannelController` and `SubscriptionService` (M5) call it.
- `delivery(id, subscription_id, alert_id, channel_id, status, attempts, next_attempt_at, last_error, sent_at)`. The key `(subscription_id, alert_id, channel_id)` is unique.

## Encryption
- `AesGcmCipher` uses AES-256-GCM. The key is 32 random bytes in Base64: `openssl rand -base64 32`. Set it in `ALERTTOOL_ENCRYPTION_KEY` (property `alerttool.encryption.key`).
- The app does not start if the key is missing or not valid. The tests set a fixed test key in `src/test/resources/application.properties`.
- The stored value is `v1:` and Base64 of (12-byte random IV + cipher text + tag). The prefix allows a new format later.
- `EncryptedStringConverter` (a JPA `AttributeConverter`) does this for `Channel.target`. If the key changes, old channels cannot be read. A key rotation is not in the MVP.
- `Channel.toString()` and all error texts do not show the target.

## Planner
`DeliveryPlanner` listens for `AlertStored`. For each subscription that `SubscriptionMatcher` finds, it writes one `PENDING` delivery for each enabled channel of the subscription. The insert uses `ON CONFLICT DO NOTHING`, so a repeated call makes no second row. The planner reads only the channel IDs (no decryption of the targets). It catches errors for each subscription, so one failed subscription does not stop the others. The listener also catches all errors, so a planning error does not stop the ingest job.

Known limit: after a database error, the planner does not plan the alert again. The deliveries that were not written are lost. There is no sweep job in the MVP.

## Dispatcher
`DeliveryScheduler` calls `DeliveryDispatcher.dispatchDue()` every second (`alerttool.notification.tick`). Set `alerttool.notification.enabled=false` to turn the job off. The dispatcher takes up to 50 due `PENDING` deliveries (oldest first), and sends each one. The send runs outside a database transaction. Single instance only. For more instances, see "Open points" in `docs/plan.md`.

Backoff (`BackoffPolicy`): the wait after try n is 1 s x 2^(n-1). The maximum is 6 tries in total: the first try and 5 retries. So the waits are 1 s, 2 s, 4 s, 8 s and 16 s, and the sixth failed try gives `FAILED` with `last_error`. Settings: `alerttool.notification.backoff-initial` (`PT1S`) and `alerttool.notification.max-attempts` (`6`).

Decision: "max 5 tries" in `docs/plan.md` means 5 retries after the first try, so all five waits from the plan text (1 s to 16 s) are used.

A sender throws `NotificationException(message, retryable)`. A delivery that is not retryable gets `FAILED` at once. Examples: the channel is deleted or disabled (dispatcher), the alert is missing (dispatcher), SMTP is not configured, Slack answers 4xx (except 408 and 429). Retryable: 5xx, 408, 429, connection errors, mail send errors. Other runtime errors count as retryable. The log and `last_error` show only the exception type (no message, no stack trace), because the text can hold a secret URL or an address. The dispatcher, not a sender, throws "channel deleted or disabled", "alert missing" and "no sender".

## Time limits and threads
- SMTP: `spring.mail.properties.mail.smtp.connectiontimeout` (10000 ms), `...smtp.timeout` (15000 ms, read) and `...smtp.writetimeout` (15000 ms). Without them, Jakarta Mail waits for ever.
- Slack: 10 s connect time and 15 s read time.
- `spring.task.scheduling.pool.size` is 3. The ingest job, the delivery job and the retention job each have a thread, so a slow send cannot stop the ingest.

## Senders
`NotificationSender` has `channelType()` and `send(channel, alert)`. A new channel kind needs a new enum value in `ChannelType`, a new sender bean and a new check in `ChannelService`.
- `EmailSender`: plain text message with Spring `JavaMailSender`. Settings: `spring.mail.*` (docker compose sets the host and port of Mailpit), and `alerttool.notification.email.from` (`ALERTTOOL_MAIL_FROM`, default `alert-tool@localhost`). Without `spring.mail.host` there is no mail sender and each send fails. Line breaks are removed from the subject.
- `SlackWebhookSender`: POST of `{"text": ...}` (mrkdwn, with `&`, `<`, `>` escaped). The URL must be inside `alerttool.notification.slack.allowed-url-prefix` (default `https://hooks.slack.com/`). The check parses both as URIs: scheme, host and port must be equal, the path must start with the prefix path, a path with a `.` or `..` segment (also percent-encoded) is not allowed, and user info is not allowed. The client uses HTTP/1.1. This stops a user from making the server call any address. Redirects are not followed. Error messages hold only the HTTP status or the exception type, never the URL.

`ChannelService.create(userId, type, target)` checks the target (email format, Slack URL prefix) and saves the channel. `ChannelController` calls it. It stops at `alerttool.limits.max-channels` (default 10) channels for each user.
