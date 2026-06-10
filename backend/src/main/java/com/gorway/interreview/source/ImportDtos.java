package com.gorway.interreview.source;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * 资料导入接口的请求/响应模型。
 *
 * <p>这些 record 是前后端契约，字段名会直接暴露给前端 API 调用。</p>
 */
public final class ImportDtos {

    private ImportDtos() {
    }

    /**
     * 用户提交的一份 Markdown 资料。
     */
    public record ImportTextRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank String markdown
    ) {
    }

    /**
     * 导入提交成功后的任务定位信息。
     */
    public record ImportResponse(UUID jobId, UUID documentId) {
    }

    /**
     * 可轮询的导入任务状态。
     *
     * <p>progress 是展示进度；warning 记录 AI 降级、限流等非致命情况；
     * errorMessage 仅在任务失败时存在。</p>
     */
    public record ImportJobResponse(
        UUID jobId,
        UUID documentId,
        ImportStatus status,
        int progress,
        int totalSegments,
        int processedSegments,
        String errorMessage,
        String warning
    ) {
        static ImportJobResponse from(ImportJob job) {
            return new ImportJobResponse(
                job.getId(),
                job.getDocumentId(),
                job.getStatus(),
                job.getProgress(),
                job.getTotalSegments(),
                job.getProcessedSegments(),
                job.getErrorMessage(),
                job.getWarning()
            );
        }
    }

    /**
     * 资料库列表中的单条资料。
     */
    public record SourceDocumentResponse(
        UUID documentId,
        String title,
        String sourceType,
        ImportStatus importStatus,
        Instant createdAt,
        long questionCount,
        UUID latestJobId
    ) {
        static SourceDocumentResponse from(SourceDocument document, long questionCount, UUID latestJobId) {
            return new SourceDocumentResponse(
                document.getId(),
                document.getTitle(),
                document.getSourceType(),
                document.getImportStatus(),
                document.getCreatedAt(),
                questionCount,
                latestJobId
            );
        }
    }
}
