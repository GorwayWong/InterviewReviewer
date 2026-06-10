package com.gorway.interreview.practice;

import com.gorway.interreview.question.Question;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 用户对某道题的复习状态。
 *
 * <p>{@link com.gorway.interreview.question.Question} 是题目内容，ReviewCard 是这个用户对该题的记忆状态。
 * 同一道题被不同用户拥有时，会各自维护独立的复习卡。</p>
 */
@Entity
@Table(name = "review_card")
public class ReviewCard {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    /**
     * 最近一次复习后的记忆状态；新建卡默认为 NEW。
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "memory_state", nullable = false)
    private MemoryState memoryState = MemoryState.NEW;

    /**
     * 记忆稳定度，数值越高，下次复习间隔越长。
     */
    @Column(nullable = false)
    private double stability = 1.0;

    /**
     * 主观难度，数值越高表示越难记住。
     */
    @Column(nullable = false)
    private double difficulty = 5.0;

    /**
     * 下次应该复习的时间；导入新题时立即到期。
     */
    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "last_review_at")
    private Instant lastReviewAt;

    @Column(name = "fsrs_card_json", columnDefinition = "text")
    private String fsrsCardJson;

    @Column(name = "fsrs_state")
    private String fsrsState;

    @Column(name = "last_rating")
    private String lastRating;

    @Column(name = "review_count", nullable = false)
    private int reviewCount = 0;

    /**
     * 用户选择 FORGOT 的次数，用于衡量反复遗忘的题。
     */
    @Column(name = "lapse_count", nullable = false)
    private int lapseCount = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (dueAt == null) {
            dueAt = now;
        }
        createdAt = now;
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

    public Question getQuestion() {
        return question;
    }

    public void setQuestion(Question question) {
        this.question = question;
    }

    public MemoryState getMemoryState() {
        return memoryState;
    }

    public void setMemoryState(MemoryState memoryState) {
        this.memoryState = memoryState;
    }

    public double getStability() {
        return stability;
    }

    public void setStability(double stability) {
        this.stability = stability;
    }

    public double getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(double difficulty) {
        this.difficulty = difficulty;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public Instant getLastReviewAt() {
        return lastReviewAt;
    }

    public void setLastReviewAt(Instant lastReviewAt) {
        this.lastReviewAt = lastReviewAt;
    }

    public String getFsrsCardJson() {
        return fsrsCardJson;
    }

    public void setFsrsCardJson(String fsrsCardJson) {
        this.fsrsCardJson = fsrsCardJson;
    }

    public String getFsrsState() {
        return fsrsState;
    }

    public void setFsrsState(String fsrsState) {
        this.fsrsState = fsrsState;
    }

    public String getLastRating() {
        return lastRating;
    }

    public void setLastRating(String lastRating) {
        this.lastRating = lastRating;
    }

    public int getReviewCount() {
        return reviewCount;
    }

    public void setReviewCount(int reviewCount) {
        this.reviewCount = reviewCount;
    }

    public int getLapseCount() {
        return lapseCount;
    }

    public void setLapseCount(int lapseCount) {
        this.lapseCount = lapseCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
