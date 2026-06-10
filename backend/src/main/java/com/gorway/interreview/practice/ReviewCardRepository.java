package com.gorway.interreview.practice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 复习卡仓库。
 *
 * <h2>关键查询说明</h2>
 * <ul>
 *   <li><b>findPracticeCandidates</b>：自由刷题用的候选卡查询，支持按主题过滤</li>
 *   <li><b>findDueReviewedByTopic</b>：计划模式下查询到期待复习卡（reviewCount>0 && dueAt<=now）</li>
 *   <li><b>findNewByTopic</b>：计划模式下查询未学卡（reviewCount=0），按创建时间排序</li>
 *   <li><b>countNewByTopic / countByTopic</b>：用于计算新题配额</li>
 *   <li><b>bulkResetByUserAndTopic</b>：重置计划时批量清零所有复习卡状态</li>
 * </ul>
 */
public interface ReviewCardRepository extends JpaRepository<ReviewCard, UUID> {

    @Query("select count(c) > 0 from ReviewCard c where c.userId = :userId and c.question.id = :questionId")
    boolean existsByUserIdAndQuestionId(@Param("userId") UUID userId, @Param("questionId") UUID questionId);

    /**
     * 读取用户全部复习卡，并提前加载题目，避免练习页遍历时 N+1 查询。
     */
    @EntityGraph(attributePaths = "question")
    List<ReviewCard> findByUserId(UUID userId);

    @Query("select c.id from ReviewCard c where c.question.id = :questionId")
    List<UUID> findIdsByQuestionId(@Param("questionId") UUID questionId);

    @Query("select c.id from ReviewCard c where c.userId = :userId and c.question.id = :questionId")
    List<UUID> findIdsByUserIdAndQuestionId(@Param("userId") UUID userId, @Param("questionId") UUID questionId);

    long countByQuestion_Id(UUID questionId);

    void deleteByQuestion_Id(UUID questionId);

    void deleteByUserIdAndQuestion_Id(UUID userId, UUID questionId);

    /**
     * 练习页候选卡查询。
     *
     * <p>当 useTopics=true 时，只返回命中指定主题的卡；否则返回该用户全部卡。
     * 查询会 join fetch 题目，保证返回 DTO 时题面和答案可用。</p>
     */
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

    @Query("""
        select distinct c from ReviewCard c
        join fetch c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
          and c.reviewCount > 0
          and c.dueAt <= :now
        order by c.dueAt asc, c.id asc
        """)
    List<ReviewCard> findDueReviewedByTopic(
        @Param("userId") UUID userId,
        @Param("topicId") UUID topicId,
        @Param("now") Instant now
    );

    @Query("""
        select distinct c from ReviewCard c
        join fetch c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
          and c.reviewCount = 0
        order by c.createdAt asc, c.id asc
        """)
    List<ReviewCard> findNewByTopic(
        @Param("userId") UUID userId,
        @Param("topicId") UUID topicId
    );

    @Query("""
        select distinct c from ReviewCard c
        join fetch c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
        order by c.createdAt asc, c.id asc
        """)
    List<ReviewCard> findByUserIdAndTopic(
        @Param("userId") UUID userId,
        @Param("topicId") UUID topicId
    );

    @Query("""
        select count(distinct c.id) from ReviewCard c
        join c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
          and c.reviewCount = 0
        """)
    long countNewByTopic(@Param("userId") UUID userId, @Param("topicId") UUID topicId);

    @Query("""
        select count(distinct c.id) from ReviewCard c
        join c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
        """)
    long countByTopic(@Param("userId") UUID userId, @Param("topicId") UUID topicId);

    @Query("""
        select count(distinct c.id) from ReviewCard c
        join c.question q
        join QuestionTopic qt on qt.questionId = q.id
        where c.userId = :userId
          and qt.topicId = :topicId
          and c.reviewCount > 0
          and c.dueAt <= :now
        """)
    long countDueReviewedByTopic(
        @Param("userId") UUID userId,
        @Param("topicId") UUID topicId,
        @Param("now") Instant now
    );

    /**
     * 按用户隔离读取一张复习卡。
     */
    Optional<ReviewCard> findByIdAndUserId(UUID id, UUID userId);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("""
        update ReviewCard c set
            c.memoryState = com.gorway.interreview.practice.MemoryState.NEW,
            c.stability = 1.0,
            c.difficulty = 5.0,
            c.dueAt = :now,
            c.lastReviewAt = null,
            c.fsrsCardJson = null,
            c.fsrsState = null,
            c.lastRating = null,
            c.reviewCount = 0,
            c.lapseCount = 0
        where c.userId = :userId
          and c.question.id in (
              select qt.questionId from com.gorway.interreview.question.QuestionTopic qt
              where qt.topicId = :topicId
          )
        """)
    int bulkResetByUserAndTopic(@Param("userId") UUID userId, @Param("topicId") UUID topicId, @Param("now") Instant now);
}
