package com.gorway.interreview.practice;

import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.practice.PracticeDtos.NextCardResponse;
import com.gorway.interreview.practice.PracticeDtos.QuestionDto;
import com.gorway.interreview.practice.PracticeDtos.ReviewRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewResponse;
import com.gorway.interreview.practice.PracticeDtos.ReviewCardDto;
import com.gorway.interreview.practice.PracticeDtos.UpdateAnswerRequest;
import com.gorway.interreview.question.Question;
import com.gorway.interreview.question.QuestionEmbeddingRepository;
import com.gorway.interreview.question.QuestionRepository;
import com.gorway.interreview.question.QuestionTopicRepository;
import com.gorway.interreview.source.SourceQuestionRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 练习页的核心业务服务 —— 自由刷题模式。
 *
 * <h2>与计划模式（{@link StudyPlanPracticeService}）的关系</h2>
 * <p>本 Service 负责「自由刷题」：每次请求取下一张到期卡，评分后取下一张。
 * 计划模式是当前主流程，但本 Service 的名字包含的 {@link #next} / {@link #review} 方法仍有保留价值。</p>
 *
 * <h2>三个主要方法</h2>
 * <ol>
 *   <li><b>next()</b> — 选择下一张可练习卡片</li>
 *   <li><b>review()</b> — 记录一次复习结果并更新下次到期时间</li>
 *   <li><b>deleteQuestion()</b> — 从题库中删除一道题（级联清理复习卡和日志）</li>
 * </ol>
 *
 * <h2>候选排序规则</h2>
 * <p>已到期的卡优先（dueAt <= now），同到期时间按记忆状态排：FORGOT > VAGUE > NEW > REMEMBERED，
 * 让最需要复习的卡排前面。</p>
 *
 * @see ReviewScheduler FSRS 调度器，评分时计算新间隔
 * @see ReviewCard 用户的复习卡实体
 */
@Service
public class PracticeService {

    private final ReviewCardRepository reviewCardRepository;        // 复习卡 CRUD
    private final ReviewLogRepository reviewLogRepository;          // 复习日志（审计）
    private final QuestionRepository questionRepository;            // 题目内容
    private final QuestionTopicRepository questionTopicRepository;  // 题目↔主题关联
    private final QuestionEmbeddingRepository questionEmbeddingRepository; // 向量嵌入
    private final SourceQuestionRepository sourceQuestionRepository; // 题目↔来源资料关联
    private final ReviewScheduler reviewScheduler;                  // FSRS 调度器

    public PracticeService(
        ReviewCardRepository reviewCardRepository,
        ReviewLogRepository reviewLogRepository,
        QuestionRepository questionRepository,
        QuestionTopicRepository questionTopicRepository,
        QuestionEmbeddingRepository questionEmbeddingRepository,
        SourceQuestionRepository sourceQuestionRepository,
        ReviewScheduler reviewScheduler
    ) {
        this.reviewCardRepository = reviewCardRepository;
        this.reviewLogRepository = reviewLogRepository;
        this.questionRepository = questionRepository;
        this.questionTopicRepository = questionTopicRepository;
        this.questionEmbeddingRepository = questionEmbeddingRepository;
        this.sourceQuestionRepository = sourceQuestionRepository;
        this.reviewScheduler = reviewScheduler;
    }

    /**
     * 选择下一张可练习卡片。
     *
     * <h2>选择逻辑</h2>
     * <ol>
     *   <li>从 reviewCard 表查用户所有卡片（可选按 topicIds 过滤）</li>
     *   <li>includeNew=false 时过滤掉从未复习过的卡（memoryState == NEW）</li>
     *   <li>按 {@link #practiceComparator} 排序：到期优先 → 状态优先 → 创建时间</li>
     *   <li>根据 offset 在候选列表中定位（前端翻页用）</li>
     * </ol>
     *
     * @param topicIds   可选，按主题过滤（null 或空 = 全部主题）
     * @param includeNew 是否包含从未复习过的新卡
     * @param offset     在候选列表中的偏移量（前端前后翻页）
     * @return 下一张题卡 + 当前位置 + 候选总数；无题可练时返回 null
     */
    @Transactional(readOnly = true)
    public NextCardResponse next(List<UUID> topicIds, boolean includeNew, int offset) {
        UUID userId = SecurityUtils.currentUserId();
        Instant now = Instant.now();

        // ① 查询候选卡：按用户 + 可选主题过滤
        boolean useTopics = topicIds != null && !topicIds.isEmpty();
        List<UUID> safeTopicIds = useTopics ? topicIds : List.of();
        List<ReviewCard> candidates = reviewCardRepository.findPracticeCandidates(userId, safeTopicIds, useTopics);

        // ② 过滤 + 排序
        List<ReviewCard> orderedCandidates = candidates.stream()
            .filter(card -> includeNew || card.getMemoryState() != MemoryState.NEW) // 跳过新卡？
            .sorted(practiceComparator(now)) // 到期 > 状态 > 创建时间
            .toList();

        if (orderedCandidates.isEmpty()) {
            return null; // 无题可练 → 前端展示空态
        }

        // ③ offset 定位：夹在 [0, size-1] 之间
        int selectedIndex = Math.min(Math.max(offset, 0), orderedCandidates.size() - 1);

        // ④ 构造响应：卡信息 + 位置（1-based）+ 总数
        return NextCardResponse.from(orderedCandidates.get(selectedIndex), selectedIndex + 1, orderedCandidates.size());
    }

    /**
     * 记录一次复习结果并更新下次到期时间（自由刷题模式）。
     *
     * <h2>完整流程</h2>
     * <ol>
     *   <li><b>查卡</b>：findByIdAndUserId 确认卡属于当前用户（防跨用户）</li>
     *   <li><b>调度</b>：reviewScheduler.apply(card, grade, now, responseMs)
     *       → FSRS 计算新 dueAt / stability / difficulty</li>
     *   <li><b>写日志</b>：ReviewLog 记录本次评分 + 调度快照 JSON
     *       （{@code {"dueAt":"...","stability":3.14,"difficulty":5.2,"intervalSeconds":86400}}）</li>
     *   <li><b>返回</b>：下次到期时间 + 更新后的卡片状态</li>
     * </ol>
     *
     * <h2>FSRS 调度结果如何落库</h2>
     * <p>{@link ReviewScheduler#apply} 直接修改 ReviewCard 对象的字段（memoryState / stability / difficulty / dueAt / reviewCount 等），
     * JPA 脏检查在事务提交时自动 UPDATE 数据库行。</p>
     *
     * @param request 包含 reviewCardId、memoryGrade（AGAIN/HARD/GOOD/EASY）、responseMs（可选，反应时间）
     * @return 下次到期时间 + 更新后的卡片 DTO
     */
    @Transactional
    public ReviewResponse review(ReviewRequest request) {
        UUID userId = SecurityUtils.currentUserId();

        // ① 查卡 —— userId 过滤，防止操作别人的卡
        ReviewCard card = reviewCardRepository.findByIdAndUserId(request.reviewCardId(), userId)
            .orElseThrow(() -> ApiException.notFound("Review card not found"));

        // ② FSRS 调度 —— 输入：当前卡状态 + 用户评分 + 反应时间
        //                    输出：新 dueAt / stability / difficulty / interval
        ReviewScheduler.ScheduleResult schedule = reviewScheduler.apply(
            card, request.memoryGrade(), Instant.now(), request.responseMs());

        // ③ 写入复习日志 —— 审计 + 调度快照 JSON
        //    快照记录本次评分后的调度结果，便于分析「用户经过几次复习后稳定度变化趋势」
        ReviewLog log = new ReviewLog();
        log.setReviewCardId(card.getId());
        log.setGrade(request.memoryGrade());
        log.setResponseMs(request.responseMs());
        // 调度快照：纯 JSON 文本，不设固定列方便未来调参
        log.setSchedulerSnapshotJson("""
            {"dueAt":"%s","stability":%.2f,"difficulty":%.2f,"intervalSeconds":%d}
            """.formatted(schedule.dueAt(), schedule.stability(), schedule.difficulty(), schedule.interval().toSeconds()).trim());
        reviewLogRepository.save(log);

        // ④ 返回（ReviewCard 的改变由 JPA 脏检查自动持久化）
        return new ReviewResponse(card.getDueAt(), ReviewCardDto.from(card));
    }

    /**
     * 用户手动修改题目答案。
     *
     * <p>先通过复习卡确认题目确实属于当前用户，再更新题目主体，避免跨用户直接猜 questionId。</p>
     */
    @Transactional
    public QuestionDto updateQuestionAnswer(UUID questionId, UpdateAnswerRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        if (!reviewCardRepository.existsByUserIdAndQuestionId(userId, questionId)) {
            throw ApiException.notFound("Question not found");
        }
        Question question = questionRepository.findByIdAndUserId(questionId, userId)
            .orElseThrow(() -> ApiException.notFound("Question not found"));
        question.setAnswerMd(request.answerMd().trim());
        return QuestionDto.from(question);
    }

    /**
     * 从当前用户题库中删除一道题。
     *
     * <p>会先删除用户自己的复习卡、复习日志和来源关联；如果题目已经没有任何复习卡和来源引用，
     * 再彻底删除题目、主题关系和向量。</p>
     */
    @Transactional
    public void deleteQuestion(UUID questionId) {
        UUID userId = SecurityUtils.currentUserId();
        if (!reviewCardRepository.existsByUserIdAndQuestionId(userId, questionId)) {
            throw ApiException.notFound("Question not found");
        }

        List<UUID> reviewCardIds = reviewCardRepository.findIdsByUserIdAndQuestionId(userId, questionId);
        if (!reviewCardIds.isEmpty()) {
            reviewLogRepository.deleteByReviewCardIdIn(reviewCardIds);
        }
        reviewCardRepository.deleteByUserIdAndQuestion_Id(userId, questionId);
        sourceQuestionRepository.deleteByUserIdAndQuestionId(userId, questionId);

        if (reviewCardRepository.countByQuestion_Id(questionId) == 0 && sourceQuestionRepository.countByQuestionId(questionId) == 0) {
            deleteQuestionFully(questionId);
        }
    }

    /**
     * 物理删除题目主体及其附属数据。
     */
    private void deleteQuestionFully(UUID questionId) {
        sourceQuestionRepository.deleteByQuestionId(questionId);
        questionTopicRepository.deleteByQuestionId(questionId);
        questionEmbeddingRepository.deleteByQuestionId(questionId);
        questionRepository.deleteById(questionId);
    }

    /**
     * 练习候选排序器 —— 让最需要复习的卡排最前面。
     *
     * <h2>排序优先级（从前到后）</h2>
     * <ol>
     *   <li><b>到期状态</b>：已到期（dueAt <= now）排前面，未来的排后面</li>
     *   <li><b>到期时间</b>：同到期状态内，更早到期的优先</li>
     *   <li><b>记忆状态</b>：FORGOT(0) > VAGUE(1) > NEW(2) > REMEMBERED(3)
     *       ——忘了的卡插队到最前面，记牢的卡可以往后放</li>
     *   <li><b>创建时间</b>：最后按 id（= 创建顺序）兜底，保证可预测的稳定排序</li>
     * </ol>
     */
    private Comparator<ReviewCard> practiceComparator(Instant now) {
        return Comparator
            .comparing((ReviewCard card) -> card.getDueAt().isAfter(now)) // ① 未到期的排后面
            .thenComparing(ReviewCard::getDueAt)                           // ② 更早到期的优先
            .thenComparingInt(card -> switch (card.getMemoryState()) {     // ③ 忘了的插队
                case FORGOT -> 0;
                case VAGUE -> 1;
                case NEW -> 2;
                case REMEMBERED -> 3;
            })
            .thenComparing(ReviewCard::getId);                             // ④ 兜底
    }
}
