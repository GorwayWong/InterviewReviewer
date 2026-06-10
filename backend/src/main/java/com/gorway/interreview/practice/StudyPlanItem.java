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
 * 今日队列中的一道题。
 *
 * <h2>两种类型</h2>
 * <ul>
 *   <li><b>DUE</b>：到期待复习的旧题，排在队列前面</li>
 *   <li><b>NEW</b>：当天配额分配的新题，排在队列后面</li>
 * </ul>
 *
 * <h2>状态流转</h2>
 * <pre>
 *   PENDING → ANSWERED（用户评分后）
 *   PENDING → SKIPPED（用户跳过到期题）
 * </pre>
 *
 * <p>状态转换通过数据库原子更新实现并发保护（{@code transitionToAnswered}/{@code transitionToSkipped}），
 * 返回 affected rows=0 表示已被其他请求处理。</p>
 */
@Entity
@Table(name = "study_plan_item")
public class StudyPlanItem {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "plan_day_id", nullable = false)
    private UUID planDayId;

    @Column(name = "review_card_id", nullable = false)
    private UUID reviewCardId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false)
    private StudyPlanItemType itemType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StudyPlanItemStatus status = StudyPlanItemStatus.PENDING;

    @Column(nullable = false)
    private int position;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Column(name = "skipped_at")
    private Instant skippedAt;

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlanId() {
        return planId;
    }

    public void setPlanId(UUID planId) {
        this.planId = planId;
    }

    public UUID getPlanDayId() {
        return planDayId;
    }

    public void setPlanDayId(UUID planDayId) {
        this.planDayId = planDayId;
    }

    public UUID getReviewCardId() {
        return reviewCardId;
    }

    public void setReviewCardId(UUID reviewCardId) {
        this.reviewCardId = reviewCardId;
    }

    public StudyPlanItemType getItemType() {
        return itemType;
    }

    public void setItemType(StudyPlanItemType itemType) {
        this.itemType = itemType;
    }

    public StudyPlanItemStatus getStatus() {
        return status;
    }

    public void setStatus(StudyPlanItemStatus status) {
        this.status = status;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public Instant getAnsweredAt() {
        return answeredAt;
    }

    public void setAnsweredAt(Instant answeredAt) {
        this.answeredAt = answeredAt;
    }

    public Instant getSkippedAt() {
        return skippedAt;
    }

    public void setSkippedAt(Instant skippedAt) {
        this.skippedAt = skippedAt;
    }
}
