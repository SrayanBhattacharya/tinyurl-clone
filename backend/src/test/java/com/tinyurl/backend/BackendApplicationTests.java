package com.tinyurl.backend;

import com.tinyurl.backend.support.ContainersConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = "app.keygen.seed-on-startup=false")
@Import(ContainersConfig.class)
class BackendApplicationTests {

    @Test
    void contextLoads() {
    }
}
