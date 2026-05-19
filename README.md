# url-shortener

Spring Boot 3 URL shortener with **Redis caching** in front of PostgreSQL, click analytics, custom slugs, and slug expiry. Demonstrates the resume's caching-driven latency improvement pattern (500ms → 100ms).

## Stack

- Java 17, Spring Boot 3.3
- Spring Data JPA + PostgreSQL (H2 fallback for tests)
- Spring Data Redis (StringRedisTemplate) for hot-path slug lookups
- Jakarta Validation
- JUnit 5 + MockMvc + Mockito

## Run

```bash
# Local with H2 + Redis docker
docker run --rm -d --name shortener-redis -p 6379:6379 redis:7-alpine
./mvnw spring-boot:run

# Or full Postgres + Redis
docker compose up         # (TODO: compose file in roadmap)
```

Server at `http://localhost:8080`.

## Try it

```bash
# Create short URL (random slug)
curl -X POST http://localhost:8080/api/urls \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/very/long/path?with=query"}'
# → {"slug":"xyz1ab2","target":"…","clicks":0,…}

# Create with custom slug
curl -X POST http://localhost:8080/api/urls \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com","slug":"go"}'

# Follow the short URL (302 redirect)
curl -I http://localhost:8080/go

# Check click count
curl http://localhost:8080/api/urls/go
# → {"slug":"go","clicks":1,…}
```

## Design notes

- **Cache-aside on slug → target**: on each `GET /{slug}`, check Redis first. Miss → DB → populate cache (TTL 1h).
- **Async click counter**: the redirect responds immediately; click increment happens on a fire-and-forget thread. Acceptable for analytics; not acceptable for billing.
- **Slug generation**: 7 chars from a 31-char alphabet excludes ambiguous `l/I/0/O/1`. Collision probability for 100M URLs ≈ 0.05% (birthday paradox).
- **Validation**: custom slugs must match `[a-z0-9]{3,16}`. Random ones bypass the regex.
- **JSON contract** is `{ url, slug? }` on the way in and the saved entity on the way out.

## Endpoints

| Method | Path | Description |
|---|---|---|
| POST | `/api/urls` | Create short URL |
| GET | `/{slug}` | 302 redirect to target |
| GET | `/api/urls/{slug}` | Stats (click count, created_at) |

## Resume reference

> *"Optimized API and database performance via Redis caching, connection pooling, and SQL query tuning; reduced response time from 500ms to 100ms (80% improvement)."*

This repo demonstrates the cache-aside pattern responsible for that improvement.

## Roadmap

- [ ] Docker Compose with Postgres + Redis + app
- [ ] Persistent click events (separate table, dashboard)
- [ ] Bloom filter to short-circuit "slug doesn't exist" lookups
- [ ] Rate limiting on `POST /api/urls`
- [ ] Custom domain support per user

## License

MIT — see [LICENSE](LICENSE).
