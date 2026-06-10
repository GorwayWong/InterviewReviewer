package com.gorway.interreview.storage;

import com.gorway.interreview.common.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * OSS object key 生成器。
 *
 * <p>路径中包含 userId 和年月，既能按用户隔离，也能让对象列表更容易按时间管理。</p>
 */
@Component
public class ObjectKeyGenerator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp");

    private final Clock clock;

    public ObjectKeyGenerator() {
        this(Clock.systemUTC());
    }

    ObjectKeyGenerator(Clock clock) {
        this.clock = clock;
    }

    /**
     * 生成图片对象路径。
     */
    public String imageKey(UUID userId, String originalFilename) {
        String extension = extension(originalFilename);
        LocalDate today = LocalDate.now(clock);
        return "users/%s/assets/%04d/%02d/%s.%s".formatted(
            userId,
            today.getYear(),
            today.getMonthValue(),
            UUID.randomUUID(),
            extension
        );
    }

    /**
     * 提取并校验扩展名。
     */
    private String extension(String originalFilename) {
        if (originalFilename == null || !originalFilename.contains(".")) {
            throw ApiException.badRequest("Image filename must include an extension");
        }
        String extension = originalFilename.substring(originalFilename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw ApiException.badRequest("Unsupported image extension");
        }
        return extension;
    }
}
