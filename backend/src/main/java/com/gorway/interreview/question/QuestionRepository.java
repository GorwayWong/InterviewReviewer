package com.gorway.interreview.question;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 题目主体仓库。
 */
public interface QuestionRepository extends JpaRepository<Question, UUID> {

    /**
     * 按用户和 canonical key 查找精确重复题。
     */
    Optional<Question> findByUserIdAndCanonicalKey(UUID userId, String canonicalKey);

    /**
     * 按用户隔离读取题目，避免跨用户访问。
     */
    Optional<Question> findByIdAndUserId(UUID id, UUID userId);
}
