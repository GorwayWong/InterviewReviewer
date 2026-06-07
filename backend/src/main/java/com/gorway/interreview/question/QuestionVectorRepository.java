package com.gorway.interreview.question;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class QuestionVectorRepository {

    private final JdbcTemplate jdbcTemplate;
    private final VectorSql vectorSql;

    public QuestionVectorRepository(JdbcTemplate jdbcTemplate, VectorSql vectorSql) {
        this.jdbcTemplate = jdbcTemplate;
        this.vectorSql = vectorSql;
    }

    public void upsertVector(UUID questionId, List<Double> vector) {
        String vectorLiteral = vectorSql.toVectorLiteral(vector);
        jdbcTemplate.update(
            """
            update question_embedding
            set embedding = ?::vector
            where question_id = ?
            """,
            vectorLiteral,
            questionId
        );
    }

    public List<SimilarQuestionCandidate> findNearest(UUID userId, List<Double> vector, int limit, double maxDistance) {
        String vectorLiteral = vectorSql.toVectorLiteral(vector);
        return jdbcTemplate.query(
            """
            select q.id, q.stem_md, q.answer_md, qe.embedding <=> ?::vector as distance
            from question q
            join question_embedding qe on qe.question_id = q.id
            where q.user_id = ?
              and qe.embedding is not null
              and qe.embedding <=> ?::vector <= ?
            order by qe.embedding <=> ?::vector
            limit ?
            """,
            (rs, rowNum) -> new SimilarQuestionCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("stem_md"),
                rs.getString("answer_md"),
                rs.getDouble("distance")
            ),
            vectorLiteral,
            userId,
            vectorLiteral,
            maxDistance,
            vectorLiteral,
            limit
        );
    }
}
