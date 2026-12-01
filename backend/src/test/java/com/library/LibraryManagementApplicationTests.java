package com.library;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Smoke test: starts the full Spring context against H2.
 *
 * <p>Small but load-bearing. Booting the context validates every entity mapping,
 * every bean dependency and the generated schema, so a broken @JoinColumn or a
 * missing dependency fails the build instead of surfacing at runtime.
 *
 * <p>Real unit and integration tests arrive in Phase 5.
 */
@SpringBootTest
class LibraryManagementApplicationTests {

    @Test
    void contextLoads() {
        // Fails if any bean or entity mapping is misconfigured.
    }
}
