package com.gorway.interreview.question;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 题目主题关联仓库。
 */
public interface QuestionTopicRepository extends JpaRepository<QuestionTopic, UUID> {

    /**
     * 防止同一题重复挂载同一主题。
     */
    boolean existsByQuestionIdAndTopicId(UUID questionId, UUID topicId);

    void deleteByQuestionId(UUID questionId);
}
