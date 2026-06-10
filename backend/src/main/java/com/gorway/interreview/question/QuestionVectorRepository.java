package com.gorway.interreview.question;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * pgvector 专用仓库。
 *
 * <p>Spring Data JPA 对 vector 类型和距离运算支持有限，所以这里直接使用 JdbcTemplate
 * 执行 SQL。它只负责写入向量和召回近邻候选，不负责业务合并决策。</p>
 */
@Repository
public class QuestionVectorRepository {

    private final JdbcTemplate jdbcTemplate;
    private final VectorSql vectorSql;

    public QuestionVectorRepository(JdbcTemplate jdbcTemplate, VectorSql vectorSql) {
        this.jdbcTemplate = jdbcTemplate;
        this.vectorSql = vectorSql;
    }

    /**
     * 将题目向量写入 pgvector 列。
     */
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

    /**
     * 查找当前用户题库中距离足够近的候选题。
     *
     * <p>使用余弦距离运算符 {@code <=>}，返回结果按距离从小到大排序。
     * maxDistance 越小，候选越严格。</p>
     */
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
