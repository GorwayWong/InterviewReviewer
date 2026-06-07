package com.gorway.interreview.source;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SourceQuestionRepository extends JpaRepository<SourceQuestion, UUID> {

    boolean existsByDocumentIdAndQuestionId(UUID documentId, UUID questionId);

    long countByDocumentId(UUID documentId);

    long countByQuestionId(UUID questionId);

    void deleteByDocumentId(UUID documentId);

    void deleteByQuestionId(UUID questionId);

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

    @Query("select sq.questionId from SourceQuestion sq where sq.documentId = :documentId")
    List<UUID> findQuestionIdsByDocumentId(@Param("documentId") UUID documentId);
}
