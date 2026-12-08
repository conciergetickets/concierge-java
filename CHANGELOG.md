# Changelog

## 0.2.0 - 2026-12-08

- Account tokens (`cpat_`): new account token option (env `CONCIERGE_ACCOUNT_TOKEN`) and an `account` resource with `me`, `guilds`, token list/create/revoke, and a generic `request` for any `/api/v1` dashboard route. The token is sent only on dashboard routes.

## 0.1.0 - 2026-12-08

- Initial release: `ConciergeClient` with REST resources (tickets, agents, customers, tags, kb, transcripts, analytics, csat), Tools API client with 208 generated typed methods plus `call()`, `Webhooks.verify`, typed exceptions, retries with Retry-After.
