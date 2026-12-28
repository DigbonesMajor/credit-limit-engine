# LimitGuard

A real-time credit limit engine. It approves or rejects credit requests against nested customer, group and country limits, and never approves a request that would exceed any of them.

## Run locally

Requires Java 21 and Docker.

```sh
docker compose up -d --wait
./mvnw spring-boot:run
curl localhost:8080/actuator/health
```

## Test

```sh
./mvnw verify
```

Tests start their own Postgres through Testcontainers, so Docker must be running.

## API

| Method and path | Purpose | Required headers |
| --- | --- | --- |
| `POST /v1/limit-checks` | See whether an amount would fit, without holding it | |
| `POST /v1/reservations` | Decide, and hold the credit if approved | `X-Client-Id`, `Idempotency-Key` |
| `GET /v1/reservations/{id}` | View a reservation | |
| `POST /v1/reservations/{id}/confirm` | Use the held credit, in full or in part | `X-Client-Id`, `Idempotency-Key` |
| `POST /v1/reservations/{id}/release` | Give the held credit back | `X-Client-Id`, `Idempotency-Key` |
| `GET /v1/limits/{id}` | View a limit and its usage | |
| `PUT /v1/limits/{id}/amount` | Raise or cut a limit | |

Amounts are whole numbers in minor units, such as cents.

### Safe retries

**A request can be retried safely for 24 hours.** Within that window, the same `Idempotency-Key` with the same request returns the original answer and changes nothing. After it, the key is deleted and a retry counts as a new request.

- The same key with a different body, path or method gets a 422.
- Failed requests, including a 503, are not saved, so the same key can be used to try again.
- Keys belong to one client and can be up to 255 characters long.

The window is set by `limitguard.idempotency.retention`. The service refuses to start if it is shorter than `limitguard.reservation.hold-duration`. An hourly cleanup deletes old keys, so a key can live up to an hour longer than the window.

### Client identity

Requests to reserve, confirm or release carry the caller's id in the `X-Client-Id` header. The id is recorded with each decision but is not authenticated until Phase 7, which takes it from an OAuth2 token instead. Until then, any caller can claim any id.
