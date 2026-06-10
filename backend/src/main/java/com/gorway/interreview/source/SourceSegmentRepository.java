package com.gorway.interreview.source;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 资料片段仓库。
 */
public interface SourceSegmentRepository extends JpaRepository<SourceSegment, UUID> {

    /**
     * 删除资料时同步删除切片记录。
     */
    void deleteByDocumentId(UUID documentId);
}
