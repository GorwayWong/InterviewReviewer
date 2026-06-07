package com.gorway.interreview.source;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceSegmentRepository extends JpaRepository<SourceSegment, UUID> {

    void deleteByDocumentId(UUID documentId);
}
