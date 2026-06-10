package com.gorway.interreview.topic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 主题仓库。
 */
public interface TopicRepository extends JpaRepository<Topic, UUID> {

    /**
     * 按用户读取平铺主题列表，服务层再组装成树。
     */
    List<Topic> findByUserIdOrderBySortOrderAscNameAsc(UUID userId);

    Optional<Topic> findByUserIdAndNameIgnoreCase(UUID userId, String name);

    Optional<Topic> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndSlug(UUID userId, String slug);
}
