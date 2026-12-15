# tinyurl

A URL shortener built to learn system design: pre-generated keys, a Redis cache, a Postgres read replica, and Citus sharding. Based on the "TinyURL/Bitly" system design deck by Jordan Has No Life.

![screenshot](docs/screenshot.png)

## Architecture

```mermaid
flowchart LR
  U[Browser] --> N[nginx]
  N -->|/| F[Next.js]
  N -->|"/api/*, /{key}"| B[Spring Boot]
  B --> R[(Redis cache)]
  B -->|creates, fallback reads| L[(Postgres leader)]
  B -->|redirect reads| P[(Postgres replica)]
  L -. streaming replication .-> P
```

- **Create:** claim a pre-generated key with `FOR UPDATE SKIP LOCKED`, so concurrent requests never collide.
- **Redirect:** Redis, then replica, then leader (the replica can lag), then `302`.
- **Scale-out (optional profile):** the table can be sharded across Citus workers by a `bucket` column.

Design decisions, trade-offs and measurements are in [docs/design-notes.md](docs/design-notes.md).

## Stack
Spring Boot (Java 25), Next.js + Tailwind, PostgreSQL 18, Redis 8, Flyway, Citus 14.1, nginx, Docker Compose, Testcontainers, k6.

## Run it

**Everything in Docker** (needs Docker only):
```
cp .env.example .env
docker compose --profile app up -d --build
```
Open http://localhost.

**Development** (infra in Docker, apps on your machine):
```
cp .env.example .env
docker compose up -d                  # Postgres, replica, Redis
cd backend && ./mvnw spring-boot:run
cd frontend && pnpm install && pnpm dev   # http://localhost:3000
```

**Sharded with Citus** (optional):
```
docker compose -f compose.citus.yml up -d
docker exec tinyurl-citus-coordinator-1 psql -U tiny -d tinyurl -c "SELECT citus_add_node('worker1', 5432);"
docker exec tinyurl-citus-coordinator-1 psql -U tiny -d tinyurl -c "SELECT citus_add_node('worker2', 5432);"
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=citus
```

## Tests
```
cd backend && ./mvnw test      # needs Docker (real Postgres and Redis via Testcontainers)
k6 run load-test/k6/baseline.js
```
Covered: concurrent key claims, API contract, cache behavior, Redis-down and replica-lag fallbacks, key pool top-up. Load test results are in [load-test/RESULTS.md](load-test/RESULTS.md).

## Limitations
No auth, rate limiting, TLS, backups or automatic failover. Credentials in `.env.example` are placeholders. Load numbers come from one laptop and are not capacity claims. See the design notes for details.