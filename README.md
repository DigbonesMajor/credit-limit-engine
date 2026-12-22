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

## Client identity

Reservation requests carry the caller's id in the `X-Client-Id` header. The id is recorded with each decision but is not authenticated until Phase 7, which takes it from an OAuth2 token instead. Until then, any caller can claim any id.
