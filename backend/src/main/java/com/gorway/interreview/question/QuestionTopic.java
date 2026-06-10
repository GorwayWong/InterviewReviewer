package com.gorway.interreview.question;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 题目和主题的关联关系。
 *
 * <p>一题可以挂多个主题；primaryTopic/confidence 为未来更复杂的主题推荐预留，
 * 当前导入流程会把 AI 返回的主题都作为主主题保存。</p>
 */
@Entity
@Table(name = "question_topic")
public class QuestionTopic {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "question_id", nullable = false)
    private UUID questionId;

    @Column(name = "topic_id", nullable = false)
    private UUID topicId;

    @Column(nullable = false)
    private double confidence = 1.0;

    @Column(name = "is_primary", nullable = false)
    private boolean primaryTopic = true;

    @PrePersist
    void prePersist() {
        if (confidence == 0) {
            confidence = 1.0;
        }
    }

    public UUID getQuestionId() {
        return questionId;
    }

    public void setQuestionId(UUID questionId) {
        this.questionId = questionId;
    }

    public UUID getTopicId() {
        return topicId;
    }

    public void setTopicId(UUID topicId) {
        this.topicId = topicId;
    }

    public boolean isPrimaryTopic() {
        return primaryTopic;
    }

    public void setPrimaryTopic(boolean primaryTopic) {
        this.primaryTopic = primaryTopic;
    }
}
