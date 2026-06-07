package com.gorway.interreview.question;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionEmbeddingRepository extends JpaRepository<QuestionEmbedding, UUID> {

    boolean existsByQuestionId(UUID questionId);

    void deleteByQuestionId(UUID questionId);
}
