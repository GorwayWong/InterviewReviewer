package com.gorway.interreview.practice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 一个计划中的逻辑学习日。
 *
 * <p>每个 StudyPlanDay 存储当日的 new_quota（新题配额），
 * 配额公式见 {@link StudyPlanPracticeService#calculateNewQuota}。</p>
 *
 * <p>completedAt 会在当日所有项完成时设置，用于检测跨天切换。</p>
 */
@Entity
@Table(name = "study_plan_day")
public class StudyPlanDay {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Column(name = "study_date", nullable = false)
    private LocalDate studyDate;

    @Column(name = "new_quota", nullable = false)
    private int newQuota;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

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

    public int getDayNumber() {
        return dayNumber;
    }

    public void setDayNumber(int dayNumber) {
        this.dayNumber = dayNumber;
    }

    public LocalDate getStudyDate() {
        return studyDate;
    }

    public void setStudyDate(LocalDate studyDate) {
        this.studyDate = studyDate;
    }

    public int getNewQuota() {
        return newQuota;
    }

    public void setNewQuota(int newQuota) {
        this.newQuota = newQuota;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
