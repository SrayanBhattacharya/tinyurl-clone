package com.tinyurl.backend.support;

import org.springframework.jdbc.core.JdbcTemplate;

public final class TestKeys {
    private TestKeys() {}

    public static void seed(JdbcTemplate jdbc, String key) {
        jdbc.update("INSERT INTO url_mappings (bucket, short_url) VALUES (?, ?)",
                key.substring(0, 1), key);
    }
}
