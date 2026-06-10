package com.gorway.interreview.practice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 用户针对单个主题创建的刷题计划。
 *
 * <h2>数据关系</h2>
 * <pre>
 * StudyPlan 1 ── N StudyPlanDay  （每一天的配额信息）
 * StudyPlanDay 1 ── N StudyPlanItem （当天的具体题目队列）
 * StudyPlanItem N ── 1 ReviewCard   （指向用户的复习卡）
 * </pre>
 *
 * <h2>生命周期</h2>
 * <ol>
 *   <li><b>ACTIVE</b>：正在进行中，每天通过 session() 获取当日队列</li>
 *   <li><b>ARCHIVED</b>：用户创建新计划时旧计划归档，或手动归档</li>
 * </ol>
 *
 * <h2>currentDayNumber vs currentStudyDate</h2>
 * <p>currentDayNumber 是计划的第 N 天（从 1 开始），currentStudyDate
 * 记录这天的实际学习日期。当发现 completedAt 不为空且日期跨天时，
 * 系统自动推进到下一天。</p>
 */
@Entity
@Table(name = "study_plan")
public class StudyPlan {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "topic_id", nullable = false)
    private UUID topicId;

    @Column(name = "duration_days", nullable = false)
    private int durationDays;

    @Column(name = "current_day_number", nullable = false)
    private int currentDayNumber = 1;

    @Column(name = "current_study_date")
    private LocalDate currentStudyDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StudyPlanStatus status = StudyPlanStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getTopicId() {
        return topicId;
    }

    public void setTopicId(UUID topicId) {
        this.topicId = topicId;
    }

    public int getDurationDays() {
        return durationDays;
    }

    public void setDurationDays(int durationDays) {
        this.durationDays = durationDays;
    }

    public int getCurrentDayNumber() {
        return currentDayNumber;
    }

    public void setCurrentDayNumber(int currentDayNumber) {
        this.currentDayNumber = currentDayNumber;
    }

    public LocalDate getCurrentStudyDate() {
        return currentStudyDate;
    }

    public void setCurrentStudyDate(LocalDate currentStudyDate) {
        this.currentStudyDate = currentStudyDate;
    }

    public StudyPlanStatus getStatus() {
        return status;
    }

    public void setStatus(StudyPlanStatus status) {
        this.status = status;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }
}
