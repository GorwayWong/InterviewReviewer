package com.gorway.interreview.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 一次资料导入任务的进度快照。
 *
 * <p>任务与文档一一关联，负责记录异步处理状态、片段进度、非致命 warning
 * 以及失败错误。前端轮询的状态基本都来自这里或它的 Redis 缓存。</p>
 */
@Entity
@Table(name = "import_job")
public class ImportJob {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportStatus status = ImportStatus.PENDING;

    @Column(nullable = false)
    private int progress = 0;

    @Column(name = "total_segments", nullable = false)
    private int totalSegments = 0;

    @Column(name = "processed_segments", nullable = false)
    private int processedSegments = 0;

    @Column(name = "error_message")
    private String errorMessage;

    @Column
    private String warning;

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

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public ImportStatus getStatus() {
        return status;
    }

    public void setStatus(ImportStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
        this.updatedAt = Instant.now();
    }

    public int getTotalSegments() {
        return totalSegments;
    }

    public void setTotalSegments(int totalSegments) {
        this.totalSegments = totalSegments;
        this.updatedAt = Instant.now();
    }

    public int getProcessedSegments() {
        return processedSegments;
    }

    public void setProcessedSegments(int processedSegments) {
        this.processedSegments = processedSegments;
        this.updatedAt = Instant.now();
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
        this.updatedAt = Instant.now();
    }

    public String getWarning() {
        return warning;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 追加非致命导入告警。
     *
     * <p>例如 AI 未配置、限流、解析失败后走规则兜底，这些情况不应让任务失败，
     * 但需要让前端或排查人员知道导入质量可能受影响。</p>
     */
    public void appendWarning(String warning) {
        if (warning == null || warning.isBlank()) {
            return;
        }
        this.warning = this.warning == null || this.warning.isBlank() ? warning : this.warning + "," + warning;
        this.updatedAt = Instant.now();
    }
}
