package com.gorway.interreview.question;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 用户题库中的题目主体。
 *
 * <p>题面、答案、难度和状态都存在这里；来源资料、主题、复习卡和向量是围绕题目展开的附属关系。
 * 同一用户内通过 canonicalKey 做精确去重。</p>
 */
@Entity
@Table(
    name = "question",
    uniqueConstraints = @UniqueConstraint(name = "uq_question_user_canonical_key", columnNames = {"user_id", "canonical_key"})
)
public class Question {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /**
     * 题面归一化后的 SHA-256，用于同用户范围内精确去重。
     */
    @Column(name = "canonical_key", nullable = false)
    private String canonicalKey;

    @Column(name = "stem_md", nullable = false, columnDefinition = "text")
    private String stemMd;

    @Column(name = "answer_md", columnDefinition = "text")
    private String answerMd;

    @Column(name = "ai_explanation_md", columnDefinition = "text")
    private String aiExplanationMd;

    /**
     * 这道题在导入资料中出现的次数。重复导入或多份资料命中同题时递增。
     */
    @Column(name = "occurrence_count", nullable = false)
    private int occurrenceCount = 1;

    @Column(name = "difficulty_label")
    private String difficultyLabel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private QuestionStatus status = QuestionStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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

    public String getCanonicalKey() {
        return canonicalKey;
    }

    public void setCanonicalKey(String canonicalKey) {
        this.canonicalKey = canonicalKey;
    }

    public String getStemMd() {
        return stemMd;
    }

    public void setStemMd(String stemMd) {
        this.stemMd = stemMd;
    }

    public String getAnswerMd() {
        return answerMd;
    }

    public void setAnswerMd(String answerMd) {
        this.answerMd = answerMd;
    }

    public String getAiExplanationMd() {
        return aiExplanationMd;
    }

    public void setAiExplanationMd(String aiExplanationMd) {
        this.aiExplanationMd = aiExplanationMd;
    }

    public int getOccurrenceCount() {
        return occurrenceCount;
    }

    public void setOccurrenceCount(int occurrenceCount) {
        this.occurrenceCount = occurrenceCount;
    }

    public String getDifficultyLabel() {
        return difficultyLabel;
    }

    public void setDifficultyLabel(String difficultyLabel) {
        this.difficultyLabel = difficultyLabel;
    }
}
