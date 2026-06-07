package com.gorway.interreview.source;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class ImportDtos {

    private ImportDtos() {
    }

    public record ImportTextRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank String markdown
    ) {
    }

    public record ImportResponse(UUID jobId, UUID documentId) {
    }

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
