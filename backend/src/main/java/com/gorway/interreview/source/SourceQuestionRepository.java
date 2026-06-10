package com.gorway.interreview.source;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 资料和题目的关联仓库。
 */
public interface SourceQuestionRepository extends JpaRepository<SourceQuestion, UUID> {

    boolean existsByDocumentIdAndQuestionId(UUID documentId, UUID questionId);

    long countByDocumentId(UUID documentId);

    long countByQuestionId(UUID questionId);

    void deleteByDocumentId(UUID documentId);

    void deleteByQuestionId(UUID questionId);

    /**
     * 删除当前用户资料下对某道题的全部来源引用。
     *
     * <p>用于用户在练习页删除题目时，先断开自己资料中的来源关系。</p>
     */
    @Modifying
    @Query("""
        delete from SourceQuestion sq
        where sq.questionId = :questionId
          and sq.documentId in (
              select sourceDocument.id from SourceDocument sourceDocument
              where sourceDocument.userId = :userId
          )
        """)
    void deleteByUserIdAndQuestionId(@Param("userId") UUID userId, @Param("questionId") UUID questionId);

    /**
     * 找出某份资料抽出的所有题目 id，用于删除资料后的孤儿题清理。
     */
    @Query("select sq.questionId from SourceQuestion sq where sq.documentId = :documentId")
    List<UUID> findQuestionIdsByDocumentId(@Param("documentId") UUID documentId);

    @Query("select sq.documentId, count(sq) from SourceQuestion sq where sq.documentId in :documentIds group by sq.documentId")
    List<Object[]> countGroupedByDocumentIds(@Param("documentIds") List<UUID> documentIds);
}
