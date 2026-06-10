package com.gorway.interreview.practice;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 复习日志仓库。
 */
public interface ReviewLogRepository extends JpaRepository<ReviewLog, UUID> {

    /**
     * 删除复习卡时同步清理它们的历史日志。
     */
    void deleteByReviewCardIdIn(Collection<UUID> reviewCardIds);
}
