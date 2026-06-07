package com.gorway.interreview.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ObjectKeyGeneratorTest {

    @Test
    void generatesUserScopedImageKey() {
        ObjectKeyGenerator generator = new ObjectKeyGenerator(Clock.fixed(Instant.parse("2026-06-06T00:00:00Z"), ZoneOffset.UTC));
        UUID userId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

        String key = generator.imageKey(userId, "diagram.PNG");

        assertThat(key).startsWith("users/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/assets/2026/06/");
        assertThat(key).endsWith(".png");
    }

    @Test
    void rejectsUnsupportedExtensions() {
        ObjectKeyGenerator generator = new ObjectKeyGenerator();

        assertThatThrownBy(() -> generator.imageKey(UUID.randomUUID(), "shell.jsp"))
            .hasMessageContaining("Unsupported image extension");
    }
}
