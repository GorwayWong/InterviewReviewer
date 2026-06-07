package com.gorway.interreview.practice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewCardRepository extends JpaRepository<ReviewCard, UUID> {

    @Query("select count(c) > 0 from ReviewCard c where c.userId = :userId and c.question.id = :questionId")
    boolean existsByUserIdAndQuestionId(@Param("userId") UUID userId, @Param("questionId") UUID questionId);

    @EntityGraph(attributePaths = "question")
    List<ReviewCard> findByUserId(UUID userId);

    @Query("select c.id from ReviewCard c where c.question.id = :questionId")
    List<UUID> findIdsByQuestionId(@Param("questionId") UUID questionId);

    @Query("select c.id from ReviewCard c where c.userId = :userId and c.question.id = :questionId")
    List<UUID> findIdsByUserIdAndQuestionId(@Param("userId") UUID userId, @Param("questionId") UUID questionId);

    long countByQuestion_Id(UUID questionId);

    void deleteByQuestion_Id(UUID questionId);

    void deleteByUserIdAndQuestion_Id(UUID userId, UUID questionId);

    @Query("""
        select distinct c from ReviewCard c
        join fetch c.question q
        left join QuestionTopic qt on qt.questionId = q.id
        left join Topic t on t.id = qt.topicId and t.userId = :userId
        where c.userId = :userId
          and (:useTopics = false or t.id in :topicIds)
        """)
    List<ReviewCard> findPracticeCandidates(
        @Param("userId") UUID userId,
        @Param("topicIds") List<UUID> topicIds,
        @Param("useTopics") boolean useTopics
    );

    Optional<ReviewCard> findByIdAndUserId(UUID id, UUID userId);
}
