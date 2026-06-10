package com.gorway.interreview.practice;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 学习计划仓库。
 */
public interface StudyPlanRepository extends JpaRepository<StudyPlan, UUID> {

    Optional<StudyPlan> findFirstByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, StudyPlanStatus status);

    Optional<StudyPlan> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("""
        update StudyPlan plan
        set plan.status = :archivedStatus,
            plan.archivedAt = :archivedAt
        where plan.userId = :userId
          and plan.status = :activeStatus
        """)
    void archiveActivePlans(
        @Param("userId") UUID userId,
        @Param("activeStatus") StudyPlanStatus activeStatus,
        @Param("archivedStatus") StudyPlanStatus archivedStatus,
        @Param("archivedAt") Instant archivedAt
    );
}
