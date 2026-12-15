package com.tinyurl.backend.keygen;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KeyGenerationService {
    public static final String BUCKETS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int KEY_LENGTH = 8;

    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();

    public void generate(String bucket, int count) {
        List<String> keys = new ArrayList<>(count);
        for (int i = 0; i < count; i++) keys.add(bucket + randomChars(KEY_LENGTH - 1));

        jdbc.batchUpdate(
                "INSERT INTO url_mappings (bucket, short_url) VALUES (?, ?) ON CONFLICT DO NOTHING",
                keys, 1000, (ps, key) -> { ps.setString(1, bucket); ps.setString(2, key); });
    }

    private String randomChars(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(BUCKETS.charAt(random.nextInt(BUCKETS.length())));
        return sb.toString();
    }
}
