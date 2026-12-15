# Design Notes

Reference: "TinyURL/Bitly" system design deck (Jordan Has No Life). Scale target from the deck:
228 creates/s, 3805 redirects/s, ~720B URLs over a century (~48 TB).

## 0. Basics

**Requirements:** `CreateShortURL(longURL) -> shortURL` and `FetchShortURL(shortURL) -> redirect`.
Out of scope: pastebin, click counts.

**Scale (from the deck):** 600M creates/month (~228/s), 10B redirects/month (~3805/s), so reads
outnumber writes about 17:1.

**Key space and storage:** 36 characters (a-z, 0-9) over 8 positions = 36^8, about 2.8 trillion keys,
comfortably above 720B URLs per century. At ~74 bytes per row (8 B key + ~50 B URL + 8 B creator
+ 8 B expiry), 720B rows is about 53 TB (about 48 TiB), too much for one node, hence sharding.

**Data model:** `url_mappings(bucket, short_url, long_url, creator_id, expiry_time)`, primary key
`(bucket, short_url)`, where `bucket` is the first character of the key (see section 5).

**Key lifecycle:**
1. *Unclaimed:* pre-generated, `expiry_time = epoch`.
2. *Claimed:* on create, `expiry_time = now + 1 year`, long URL and creator set.
3. *Expired:* `expiry_time < now`. Redirects return 404, and the key is eligible to be claimed again.

**API:**
- `POST /api/urls {longUrl, creatorId}` -> `201 {shortUrl}`; `400` on invalid input; `503` if the key pool is empty.
- `GET /{key}` -> `302` with `Location`; `404` if unknown, unclaimed or expired.
- All errors share one JSON shape: `{status, message, timestamp}`.

**Request flows:**
- *Create:* pick a random bucket -> claim a free key there with `FOR UPDATE SKIP LOCKED` -> return it.
- *Redirect:* Redis -> on miss, replica -> on miss or failure, leader -> populate Redis -> `302`.

**Testing:** integration tests against real Postgres 18 and Redis 8 (Testcontainers): key-claim
concurrency, API contract, cache behavior, Redis-down fallback, replica fallback, key top-up.
A k6 script produced the baseline numbers in section 3.

## 1. Key generation: pre-generated pool, not hashing
- **Decision:** keys are pre-generated (8 chars, a-z0-9) and claimed on create with
  `FOR UPDATE SKIP LOCKED`.
- **Why:** no collision checks on the request path; concurrent creators skip locked rows
  instead of waiting. Random keys are not guessable.
- **Trade-offs:** a pool to maintain (see top-up job); hashing the long URL would need no pool
  but has to handle collisions and gives the same key for the same URL.
- **Verified by:** a concurrency test (100 parallel creates, all keys unique).

## 2. Redirect status: 302, not 301
- Browsers cache 301 permanently and would skip our server, breaking expiry/key reuse
  and any future click counts.

## 3. Caching: Redis look-aside
- **Decision:** check Redis, on miss read the DB and populate. Cache TTL = min(time until URL expiry, 1h).
- **Why the TTL rule:** expired keys are reused; a cache entry outliving the URL would send
  a recycled key to its previous owner's destination.
- **Failure mode:** Redis errors are swallowed and requests fall back to the DB.
- **Measured (single laptop, 200 hot keys, best case):** at 2000 reads/s + 120 creates/s,
  redirect p95 went from ~499 ms to ~2.4 ms, create p95 from ~517 ms to ~6 ms, and dropped
  iterations from 22,577 to 0. Hit ratio 99.76%.
- **Caveats:** one machine; real traffic has a long tail so the real hit ratio is lower.
  Cause of the original slowdown is consistent with DB connection-pool contention between
  reads and creates, not proven.
- **Not done:** negative caching (unknown keys always hit the DB), stampede protection.

## 4. Replication: single leader + read replica
- **Decision:** writes go to the leader; redirect reads go to an async streaming replica.
- **Lag problem:** a URL can be created and not yet visible on the replica. A replica
  miss therefore falls back to the leader (replica failure does too).
- **Trade-off:** 404s cost two DB reads. A replica is not a backup: it copies mistakes
  (e.g. a bad DELETE) too.
- **Not built:** automatic failover, backups, replication slots.

## 5. Sharding: Citus, distributed by a `bucket` column
- **Decision:** table distributed by `bucket` (= first character of the key). Claims pick a
  random bucket; lookups derive it from the key.
- **Why a bucket column:** the deck's claim query has no key to route on. Citus rejects
  `FOR UPDATE` on multi-shard queries, so each claim must target one shard.
- **Trade-offs:** an extra column and composite primary key; 36 buckets over 32 shards
  is uneven; buckets drain unevenly, hence the per-bucket top-up job.
- **What sharding buys:** write throughput and storage capacity, not faster single lookups.
- **Not built:** per-worker replicas and failover. A dead worker takes its buckets down.

## 6. Multi-region (design only, not built)
- Each region leads one shard and holds followers of the others. Clients use their own
  region's servers; servers claim keys only from leaders in their region; reads are served
  locally. Cross-region URLs may be briefly stale, which is acceptable.
- Single-writer-per-shard means key claims never conflict across regions.
- Not simulated: real multi-region problems (latency, partitions) can't be reproduced on a laptop.

## 7. Index structure: B-tree vs LSM
- Postgres uses B-trees (in-place updates, good reads). LSM stores (memtable + SSTables)
  favor write-heavy workloads. Our workload is read-heavy, so the B-tree fits.

## 8. Known gaps
- Dev-only shortcuts: trust auth between Citus nodes, fixed test credentials.
- No auth (creator id is client-supplied), no rate limiting, no backups.