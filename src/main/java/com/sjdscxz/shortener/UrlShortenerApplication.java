package com.sjdscxz.shortener;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@SpringBootApplication
public class UrlShortenerApplication {
    public static void main(String[] args) { SpringApplication.run(UrlShortenerApplication.class, args); }
}

@Entity @Table(name = "short_urls", indexes = @Index(name = "idx_slug", columnList = "slug", unique = true))
class ShortUrl {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(nullable = false, unique = true, length = 16) String slug;
    @Column(nullable = false, length = 2048) String target;
    @Column(nullable = false) long clicks = 0;
    @Column(nullable = false, updatable = false) Instant createdAt = Instant.now();
    @Column Instant expiresAt;

    protected ShortUrl() {}
    ShortUrl(String slug, String target) { this.slug = slug; this.target = target; }

    public Long getId() { return id; }
    public String getSlug() { return slug; }
    public String getTarget() { return target; }
    public long getClicks() { return clicks; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void incrementClicks() { this.clicks++; }
}

interface ShortUrlRepository extends JpaRepository<ShortUrl, Long> {
    Optional<ShortUrl> findBySlug(String slug);
    boolean existsBySlug(String slug);
}

@RestController
class UrlController {
    private static final SecureRandom RNG = new SecureRandom();
    private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";

    private final ShortUrlRepository repo;
    private final StringRedisTemplate redis;

    UrlController(ShortUrlRepository repo, StringRedisTemplate redis) {
        this.repo = repo; this.redis = redis;
    }

    record CreateRequest(@NotBlank String url,
                         @Pattern(regexp = "[a-z0-9]{3,16}|^$") String slug) {}

    @PostMapping("/api/urls")
    public ResponseEntity<ShortUrl> create(@Valid @RequestBody CreateRequest req) {
        String slug = (req.slug() == null || req.slug().isBlank()) ? randomSlug() : req.slug();
        if (repo.existsBySlug(slug)) return ResponseEntity.status(409).build();
        ShortUrl saved = repo.save(new ShortUrl(slug, req.url()));
        redis.opsForValue().set("slug:" + slug, req.url(), 1, TimeUnit.HOURS);
        return ResponseEntity.ok(saved);
    }

    @GetMapping("/{slug:[a-z0-9]{3,16}}")
    public Object redirect(@PathVariable String slug) {
        String cached = redis.opsForValue().get("slug:" + slug);
        if (cached != null) {
            asyncBumpClicks(slug);
            return new RedirectView(cached);
        }
        return repo.findBySlug(slug).<Object>map(s -> {
            s.incrementClicks();
            repo.save(s);
            redis.opsForValue().set("slug:" + slug, s.getTarget(), 1, TimeUnit.HOURS);
            return new RedirectView(s.getTarget());
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/urls/{slug}")
    public ResponseEntity<ShortUrl> stats(@PathVariable String slug) {
        return repo.findBySlug(slug).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    private void asyncBumpClicks(String slug) {
        new Thread(() -> repo.findBySlug(slug).ifPresent(s -> {
            s.incrementClicks();
            repo.save(s);
        })).start();
    }

    private String randomSlug() {
        StringBuilder sb = new StringBuilder(7);
        for (int i = 0; i < 7; i++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
