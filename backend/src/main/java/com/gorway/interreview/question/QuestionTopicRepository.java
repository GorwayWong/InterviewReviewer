package com.gorway.interreview.question;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionTopicRepository extends JpaRepository<QuestionTopic, UUID> {

    boolean existsByQuestionIdAndTopicId(UUID questionId, UUID topicId);

    void deleteByQuestionId(UUID questionId);
}
