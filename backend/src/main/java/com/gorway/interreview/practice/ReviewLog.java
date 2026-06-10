package com.gorway.interreview.practice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 单次复习日志。
 *
 * <p>ReviewCard 保存当前状态，ReviewLog 保存历史行为。schedulerSnapshotJson 会记录本次评分后
 * 的调度结果，便于之后分析调度策略和用户学习曲线。</p>
 */
@Entity
@Table(name = "review_log")
public class ReviewLog {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "review_card_id", nullable = false)
    private UUID reviewCardId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MemoryGrade grade;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt;

    @Column(name = "response_ms")
    private Long responseMs;

    @Column(name = "scheduler_snapshot_json")
    private String schedulerSnapshotJson;

    @PrePersist
    void prePersist() {
        if (reviewedAt == null) {
            reviewedAt = Instant.now();
        }
    }

    public void setReviewCardId(UUID reviewCardId) {
        this.reviewCardId = reviewCardId;
    }

    public void setGrade(MemoryGrade grade) {
        this.grade = grade;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public void setResponseMs(Long responseMs) {
        this.responseMs = responseMs;
    }

    public void setSchedulerSnapshotJson(String schedulerSnapshotJson) {
        this.schedulerSnapshotJson = schedulerSnapshotJson;
    }
}
