# STUDY — url-shortener

## Headline claims
1. "Cache-aside pattern with Redis fronting Postgres."
2. "Async click counter — redirects don't block on DB write."
3. "Custom slug regex validation + collision check."

## Q&A

**Q1. Walk me through a redirect.**
`GET /xyz1ab2` → `redis.get("slug:xyz1ab2")`. If hit → return 302 + fire async click bump. If miss → `repo.findBySlug` → if found, populate cache with 1h TTL and 302. If not found → 404.

**Q2. Why async click counting?**
Latency budget. The redirect should be sub-50ms. A synchronous DB UPDATE adds ~5-20ms and competes for the connection pool. Async on a daemon thread is "good enough" for analytics. For billing-grade accuracy I'd queue events to Kafka and aggregate downstream.

**Q3. What's wrong with `new Thread(...)`?**
Unbounded thread creation under load. A real implementation uses `@Async` with a `ThreadPoolTaskExecutor`, or better — push the increment to Kafka and let a consumer batch-update.

**Q4. Why TTL 1h on the cache?**
Trade-off: longer TTL = better hit rate but slower invalidation if the target URL changes (which we don't currently support, but might). 1h matches typical web link sharing lifecycle.

**Q5. Slug collisions?**
With 31^7 ≈ 27.5 billion possible slugs and the birthday paradox, at 100M URLs the collision rate is ~0.05%. We handle it by catching duplicate unique-constraint errors and retrying — though in this demo the retry isn't implemented (TODO). For now the random alphabet rarely collides at demo scale.

**Q6. Why not Base62?**
Base62 (alphanumeric mixed-case) is denser per character but allows visually ambiguous chars (`0/O`, `l/I/1`). The lowercase+digits-minus-ambiguous alphabet trades a few bits of density for usability.

**Q7. Postgres + Redis — couldn't I just use Redis?**
Redis as the only store works (it's durable enough with AOF). But:
- We want SQL aggregations later (top slugs, clicks per day) — easier with a relational DB.
- Postgres survives a Redis crash; the cache rebuilds.

**Q8. Cache stampede?**
If a popular slug's cache expires and 1000 requests hit at once, they all miss → 1000 DB lookups. Mitigate with:
- Short randomized TTL jitter
- "Cache aside with mutex" pattern (one thread refills, others wait)
- Or pre-warm hot slugs proactively

## Gaps
- No retry on slug collision.
- `new Thread(...)` for click bumps — should be a bounded executor.
- No URL validation (we'd let `javascript:` URLs through). Need allowlist of `http`/`https`.
- No cache eviction on delete.
