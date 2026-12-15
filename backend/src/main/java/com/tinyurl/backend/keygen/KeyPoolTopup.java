package com.tinyurl.backend.keygen;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.keygen.topup.enabled", havingValue = "true", matchIfMissing = true)
class KeyPoolTopUp {
    private static final long LOCK_BASE = 7_301_000L;   // arbitrary app-wide advisory-lock namespace

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KeyGenerationService keys;

    @Value("${app.keygen.topup.low-water-mark:1000}") private int lowWater;
    @Value("${app.keygen.topup.target:3000}") private int target;

    @Scheduled(
            initialDelayString = "${app.keygen.topup.initial-delay-ms:0}",
            fixedDelayString = "${app.keygen.topup.interval-ms:30000}")
    void run() {
        for (char c : KeyGenerationService.BUCKETS.toCharArray()) {
            try {
                topUp(String.valueOf(c));
            } catch (RuntimeException e) {
                log.warn("Key top-up failed for bucket {}: {}", c, e.toString());
            }
        }
    }

    private void topUp(String bucket) {
        tx.executeWithoutResult(status -> {
            Boolean locked = jdbc.queryForObject(
                    "SELECT pg_try_advisory_xact_lock(?)", Boolean.class, LOCK_BASE + bucket.charAt(0));
            if (!Boolean.TRUE.equals(locked)) return;   // another instance is refilling this bucket

            Integer free = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT 1 FROM url_mappings
                    WHERE bucket = ? AND expiry_time < NOW() LIMIT ?) t
                """, Integer.class, bucket, lowWater);
            if (free == null || free >= lowWater) return;

            keys.generate(bucket, target - free);
            log.info("Topped up bucket {}: {} free -> target {}", bucket, free, target);
        });
    }
}
