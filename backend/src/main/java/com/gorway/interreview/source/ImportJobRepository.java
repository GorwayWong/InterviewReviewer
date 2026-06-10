package com.gorway.interreview.source;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 导入任务仓库。
 */
public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    /**
     * 找到用户最近提交的一次导入任务。
     */
    Optional<ImportJob> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    List<ImportJob> findByDocumentIdOrderByCreatedAtDesc(UUID documentId);

    Optional<ImportJob> findFirstByDocumentIdOrderByCreatedAtDesc(UUID documentId);

    /**
     * 判断资料是否还有运行中的导入任务，用于删除保护。
     */
    boolean existsByDocumentIdAndStatusIn(UUID documentId, Collection<ImportStatus> statuses);

    void deleteByDocumentId(UUID documentId);

    @Query("""
        select j.documentId, j.id from ImportJob j
        where j.documentId in :documentIds
          and j.createdAt = (
              select max(j2.createdAt) from ImportJob j2 where j2.documentId = j.documentId
          )
        """)
    List<Object[]> findLatestJobIdsByDocumentIds(@Param("documentIds") List<UUID> documentIds);
}
