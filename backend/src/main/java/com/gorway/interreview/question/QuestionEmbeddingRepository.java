package com.gorway.interreview.question;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 题目 Embedding 元数据仓库。
 */
public interface QuestionEmbeddingRepository extends JpaRepository<QuestionEmbedding, UUID> {

    /**
     * 防止同一题重复写入向量元数据。
     */
    boolean existsByQuestionId(UUID questionId);

    void deleteByQuestionId(UUID questionId);
}
