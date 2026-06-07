package com.gorway.interreview.question;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "question_embedding")
public class QuestionEmbedding {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "question_id", nullable = false, unique = true)
    private UUID questionId;

    @Column(nullable = false)
    private String provider;

    @Column(nullable = false)
    private String model;

    @Column
    private Integer dimension;

    @Column(name = "embedding_json", nullable = false, columnDefinition = "text")
    private String embeddingJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
    }

    public void setQuestionId(UUID questionId) {
        this.questionId = questionId;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public void setDimension(Integer dimension) {
        this.dimension = dimension;
    }

    public void setEmbeddingJson(String embeddingJson) {
        this.embeddingJson = embeddingJson;
    }
}
