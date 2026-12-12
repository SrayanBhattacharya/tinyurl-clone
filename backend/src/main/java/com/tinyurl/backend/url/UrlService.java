package com.tinyurl.backend.url;

import com.tinyurl.backend.url.dto.UrlTarget;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
class UrlService {
    private final JdbcTemplate jdbc;
    private final UrlCache cache;
    private final UrlReplicaReader replica;

    private static final String BUCKETS = "abcdefghijklmnopqrstuvwxyz0123456789";

    private static final String CLAIM_SQL = """
    WITH candidate AS (
        SELECT bucket, short_url FROM url_mappings
        WHERE bucket = ? AND expiry_time < NOW()
        LIMIT 1
        FOR UPDATE SKIP LOCKED
    )
    UPDATE url_mappings u
    SET expiry_time = NOW() + INTERVAL '1 year', creator_id = ?, long_url = ?
    FROM candidate c
    WHERE u.bucket = ? AND u.bucket = c.bucket AND u.short_url = c.short_url
    RETURNING u.short_url
    """;

    private static final String LOOKUP_SQL = """
    SELECT long_url, expiry_time FROM url_mappings
    WHERE bucket = ? AND short_url = ? AND expiry_time > NOW()
    """;

    private static final List<Character> BUCKET_LIST =
            BUCKETS.chars().mapToObj(c -> (char) c).toList();

    String create(String longUrl, Long creatorId) {
        List<Character> buckets = new ArrayList<>(BUCKET_LIST);
        for (char c : BUCKETS.toCharArray()) buckets.add(c);
        Collections.shuffle(buckets);
        for (char c : buckets) {
            String b = String.valueOf(c);
            List<String> keys = jdbc.queryForList(CLAIM_SQL, String.class, b, creatorId, longUrl, b);
            if (!keys.isEmpty()) return keys.get(0);
        }
        throw new KeyPoolExhaustedException();
    }

    private Optional<UrlTarget> findOnLeader(String key) {
        return jdbc.query(LOOKUP_SQL,
                (rs, i) -> new UrlTarget(rs.getString(1), rs.getTimestamp(2).toInstant()),
                key.substring(0, 1), key).stream().findFirst();
    }

    private Optional<UrlTarget> lookup(String key) {
        try {
            Optional<UrlTarget> fromReplica = replica.findActiveTarget(key);
            if (fromReplica.isPresent()) return fromReplica;
        } catch (RuntimeException e) {
            log.warn("Replica read failed, using leader: {}", e.toString());
        }
        return findOnLeader(key);
    }

    String resolve(String key) {
        return cache.get(key).orElseGet(() -> {
            UrlTarget t = lookup(key).orElseThrow(UrlNotFoundException::new);
            cache.put(key, t.longUrl(), t.expiryTime());
            return t.longUrl();
        });
    }
}
