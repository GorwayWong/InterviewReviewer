package com.gorway.interreview.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 资料和题目的关联表。
 *
 * <p>它表示“这道题从这份资料中出现过”。同一道题可以关联多份资料，
 * 因此删除资料时不能直接删除题目，必须先判断是否还存在其他来源。</p>
 */
@Entity
@Table(
    name = "source_question",
    uniqueConstraints = @UniqueConstraint(name = "uq_source_question_document_question", columnNames = {"document_id", "question_id"})
)
public class SourceQuestion {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "question_id", nullable = false)
    private UUID questionId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public UUID getQuestionId() {
        return questionId;
    }

    public void setQuestionId(UUID questionId) {
        this.questionId = questionId;
    }
}
