package com.gorway.interreview.practice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * 今日队列仓库。
 */
public interface StudyPlanItemRepository extends JpaRepository<StudyPlanItem, UUID> {

    List<StudyPlanItem> findByPlanDayIdOrderByPositionAsc(UUID planDayId);

    Optional<StudyPlanItem> findByIdAndPlanId(UUID id, UUID planId);

    boolean existsByPlanDayIdAndReviewCardId(UUID planDayId, UUID reviewCardId);

    long countByPlanDayIdAndStatus(UUID planDayId, StudyPlanItemStatus status);

    long countByPlanDayIdAndItemType(UUID planDayId, StudyPlanItemType itemType);

    long countByPlanDayIdAndItemTypeAndStatus(UUID planDayId, StudyPlanItemType itemType, StudyPlanItemStatus status);

    /** 原子地将 item 从 PENDING 转为 ANSWERED，返回受影响行数（0 表示已被并发处理）。 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE StudyPlanItem si SET si.status = :newStatus, si.answeredAt = :now WHERE si.id = :id AND si.planId = :planId AND si.status = :expectedStatus")
    int transitionToAnswered(UUID id, UUID planId, StudyPlanItemStatus expectedStatus, StudyPlanItemStatus newStatus, java.time.Instant now);

    /** 原子地将 DUE item 从 PENDING 转为 SKIPPED，返回受影响行数（0 表示已被并发处理）。 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE StudyPlanItem si SET si.status = :newStatus, si.skippedAt = :now WHERE si.id = :id AND si.planId = :planId AND si.status = :expectedStatus AND si.itemType = 'DUE'")
    int transitionToSkipped(UUID id, UUID planId, StudyPlanItemStatus expectedStatus, StudyPlanItemStatus newStatus, java.time.Instant now);
}
