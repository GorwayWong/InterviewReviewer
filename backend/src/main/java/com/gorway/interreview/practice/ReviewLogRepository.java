package com.gorway.interreview.practice;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewLogRepository extends JpaRepository<ReviewLog, UUID> {

    void deleteByReviewCardIdIn(Collection<UUID> reviewCardIds);
}
