package com.gorway.interreview.topic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TopicRepository extends JpaRepository<Topic, UUID> {

    List<Topic> findByUserIdOrderBySortOrderAscNameAsc(UUID userId);

    Optional<Topic> findByUserIdAndNameIgnoreCase(UUID userId, String name);

    boolean existsByUserIdAndSlug(UUID userId, String slug);
}
