package com.gorway.interreview.source;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 原始资料仓库。
 */
public interface SourceDocumentRepository extends JpaRepository<SourceDocument, UUID> {

    /**
     * 按创建时间倒序列出用户资料库。
     */
    List<SourceDocument> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
