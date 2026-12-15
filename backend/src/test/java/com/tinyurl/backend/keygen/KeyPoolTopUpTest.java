package com.tinyurl.backend.keygen;

import com.tinyurl.backend.support.ContainersConfig;
import com.tinyurl.backend.support.TestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

// keygen/KeyPoolTopUpTest.java
@SpringBootTest(properties = {
        "app.keygen.topup.enabled=true",
        "app.keygen.topup.initial-delay-ms=3600000",
        "app.keygen.topup.low-water-mark=5",
        "app.keygen.topup.target=20"})
@Import(ContainersConfig.class)
class KeyPoolTopUpTest {

    @Autowired
    KeyPoolTopUp topUp;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void reset() { jdbc.update("DELETE FROM url_mappings"); }

    private int free(String bucket) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM url_mappings WHERE bucket = ? AND expiry_time < NOW()",
                Integer.class, bucket);
    }

    @Test
    void emptyBucketsAreFilledToTarget() {
        topUp.run();
        for (char c : KeyGenerationService.BUCKETS.toCharArray()) {
            assertThat(free(String.valueOf(c))).isEqualTo(20);
        }
    }

    @Test
    void healthyBucketIsLeftAlone() {
        for (int i = 0; i < 10; i++) TestKeys.seed(jdbc, "a000000" + i);
        topUp.run();
        assertThat(free("a")).isEqualTo(10);
    }

    @Test
    void claimedKeysDoNotCountAsFree() {
        for (int i = 0; i < 30; i++) {
            jdbc.update("""
        INSERT INTO url_mappings (bucket, short_url, long_url, expiry_time)
        VALUES ('b', ?, 'https://x.example', NOW() + INTERVAL '1 day')""",
                    String.format("b%07d", i));
        }
        topUp.run();
        assertThat(free("b")).isEqualTo(20);
    }
}
