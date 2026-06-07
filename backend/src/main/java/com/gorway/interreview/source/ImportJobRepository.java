package com.gorway.interreview.source;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    Optional<ImportJob> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    List<ImportJob> findByDocumentIdOrderByCreatedAtDesc(UUID documentId);

    Optional<ImportJob> findFirstByDocumentIdOrderByCreatedAtDesc(UUID documentId);

    boolean existsByDocumentIdAndStatusIn(UUID documentId, Collection<ImportStatus> statuses);

    void deleteByDocumentId(UUID documentId);
}
