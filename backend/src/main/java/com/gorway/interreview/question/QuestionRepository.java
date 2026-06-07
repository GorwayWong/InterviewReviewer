package com.gorway.interreview.question;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionRepository extends JpaRepository<Question, UUID> {

    Optional<Question> findByUserIdAndCanonicalKey(UUID userId, String canonicalKey);

    Optional<Question> findByIdAndUserId(UUID id, UUID userId);
}
