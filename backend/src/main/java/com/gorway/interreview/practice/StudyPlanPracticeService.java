package com.gorway.interreview.practice;

import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.practice.PracticeDtos.CreatePlanRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewPlanItemRequest;
import com.gorway.interreview.practice.PracticeDtos.StudyPlanDto;
import com.gorway.interreview.practice.PracticeDtos.StudyPlanItemDto;
import com.gorway.interreview.practice.PracticeDtos.StudySessionResponse;
import com.gorway.interreview.topic.Topic;
import com.gorway.interreview.topic.TopicRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 不背单词式今日计划练习流 —— Study Plan Mode。
 *
 * <h2>业务定位</h2>
 * <p>这是另一个练习模式（区别于 {@link PracticeService} 的自由刷题）。
 * 灵感来自"不背单词"App：用户选择主题和天数（5/10/15/20/25/30），
 * 系统按天数均分新题（new quota），每天先复习到期旧题后学新题。</p>
 *
 * <h2>核心概念</h2>
 * <ul>
 *   <li><b>StudyPlan</b>：一个 plan 对应一组主题，有持续天数和当前进度</li>
 *   <li><b>StudyPlanDay</b>：每一天的逻辑学习日，存储当天的 new_quota（新题配额）</li>
 *   <li><b>StudyPlanItem</b>：今日队列中的一道题，类型为 DUE（到期待复习）或 NEW（新学）</li>
 *   <li><b>newQuota</b> = ceil(剩余新题数 / 剩余天数)，保证每天新题量均匀</li>
 * </ul>
 *
 * <h2>刷题流程</h2>
 * <ol>
 *   <li><b>createPlan</b>：选择主题+天数，创建计划（同时归档旧计划）</li>
 *   <li><b>session()</b>：获取当前 session，按需填充今日队列（到期卡+新题配额卡）</li>
 *   <li><b>reviewItem</b>：对队列中的题提交记忆评分，原子状态转换防止并发</li>
 *   <li><b>skipItem</b>：跳过到期复习题（仅 DUE 类型可跳过）</li>
 *   <li><b>advanceDay</b>：当天所有题完成后进入下一天</li>
 *   <li><b>reschedulePlan/resetPlan</b>：调整计划速率或重置全部复习卡</li>
 * </ol>
 *
 * <h2>队列排序</h2>
 * <p>currentItem 优先返回 DUE（到期复习题），再返回 NEW（新题）。
 * 这确保用户每天先复习旧知识再学新知识。</p>
 *
 * <h2>时区</h2>
 * <p>所有"今天"的概念使用 Asia/Shanghai 时区（北京时间），避免跨天问题。</p>
 */
@Service
public class StudyPlanPracticeService {

    private static final Logger log = LoggerFactory.getLogger(StudyPlanPracticeService.class);

    private static final ZoneId STUDY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<Integer> ALLOWED_DURATIONS = Set.of(5, 10, 15, 20, 25, 30);

    private final StudyPlanRepository studyPlanRepository;
    private final StudyPlanDayRepository studyPlanDayRepository;
    private final StudyPlanItemRepository studyPlanItemRepository;
    private final ReviewCardRepository reviewCardRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final TopicRepository topicRepository;
    private final ReviewScheduler reviewScheduler;

    public StudyPlanPracticeService(
        StudyPlanRepository studyPlanRepository,
        StudyPlanDayRepository studyPlanDayRepository,
        StudyPlanItemRepository studyPlanItemRepository,
        ReviewCardRepository reviewCardRepository,
        ReviewLogRepository reviewLogRepository,
        TopicRepository topicRepository,
        ReviewScheduler reviewScheduler
    ) {
        this.studyPlanRepository = studyPlanRepository;
        this.studyPlanDayRepository = studyPlanDayRepository;
        this.studyPlanItemRepository = studyPlanItemRepository;
        this.reviewCardRepository = reviewCardRepository;
        this.reviewLogRepository = reviewLogRepository;
        this.topicRepository = topicRepository;
        this.reviewScheduler = reviewScheduler;
    }

    /**
     * 创建刷题计划 —— 选择主题 + 天数，开始计划模式。
     *
     * <h2>做了什么</h2>
     * <ol>
     *   <li>校验天数在允许列表 [5, 10, 15, 20, 25, 30]</li>
     *   <li>校验主题存在且属于当前用户</li>
     *   <li>将用户的旧 ACTIVE 计划归档（每个用户同时只有一个活跃计划）</li>
     *   <li>创建新 StudyPlan（currentDayNumber=1, currentStudyDate=今天）</li>
     *   <li>调 sessionFor 生成首个 StudySession（填充当日队列 + 返回第一道题）</li>
     * </ol>
     */
    @Transactional
    public StudySessionResponse createPlan(CreatePlanRequest request) {
        UUID userId = SecurityUtils.currentUserId();

        // ① 校验天数
        if (!ALLOWED_DURATIONS.contains(request.durationDays())) {
            throw ApiException.badRequest("Duration must be one of 5, 10, 15, 20, 25, 30 days");
        }

        // ② 校验主题
        Topic topic = topicRepository.findByIdAndUserId(request.topicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));

        Instant now = Instant.now();

        // ③ 归档旧计划 —— UPDATE study_plan SET status=ARCHIVED, archived_at=now WHERE user_id=? AND status=ACTIVE
        studyPlanRepository.archiveActivePlans(userId, StudyPlanStatus.ACTIVE, StudyPlanStatus.ARCHIVED, now);

        // ④ 创建新计划
        StudyPlan plan = new StudyPlan();
        plan.setUserId(userId);
        plan.setTopicId(topic.getId());
        plan.setDurationDays(request.durationDays());
        plan.setCurrentDayNumber(1);        // 从第 1 天开始
        plan.setCurrentStudyDate(today());  // 今天 = Asia/Shanghai 时区的 LocalDate
        studyPlanRepository.save(plan);

        // ⑤ 生成首个 session → 当日队列（DUE 到期卡 + NEW 新题）+ 第一道题
        return sessionFor(plan, topic, now);
    }

    /**
     * 获取当前计划 session —— 计划模式的核心入口。
     *
     * <h2>返回值 StudySessionResponse 包含什么</h2>
     * <pre>
     *   plan               — 计划元数据（topicName, durationDays, currentDayNumber, status）
     *   dayNumber          — 今天是计划的第几天
     *   studyDate          — 今天的日期（Asia/Shanghai 时区）
     *   todayNewQuota      — 今天的新题配额
     *   todayNewCompleted  — 今天已完成的新题数
     *   todayNewTotal      — 今天总新题数
     *   duePendingCount    — 未完成的到期题数
     *   dueBacklogCount    — 该主题下还未进入队列的到期卡数量
     *   completedCount     — 已完成的总数
     *   totalCount         — 队列总条目数
     *   position           — 当前题在队列中的位置（1-based）
     *   completed          — 今天是否全部完成（true → 前端展示「继续下一天」）
     *   currentItem        — 当前题（studyPlanItem → reviewCard → question）
     *   topicTotalCards    — 该主题总题数
     *   topicReviewedCards — 该主题已复习题数
     * </pre>
     *
     * <p>没有活跃计划时返回 empty()（所有字段为默认值）。</p>
     */
    @Transactional
    public StudySessionResponse session() {
        UUID userId = SecurityUtils.currentUserId();
        // 查用户最新的 ACTIVE 计划（同时只有一个）
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .map(plan -> {
                Topic topic = topicRepository.findByIdAndUserId(plan.getTopicId(), userId)
                    .orElseThrow(() -> ApiException.notFound("Topic not found"));
                // 获取当日队列 → 填充 DUE/NEW → 返回当前题目
                return sessionFor(plan, topic, Instant.now());
            })
            .orElseGet(StudySessionResponse::empty); // 无计划 → 返回空 session
    }

    /**
     * 对计划模式队列中的一道题提交评分。
     *
     * <h2>核心流程（4 步）</h2>
     * <ol>
     *   <li><b>原子状态转换</b>：UPDATE study_plan_item SET status=ANSWERED
     *       WHERE id=? AND plan_id=? AND status=PENDING。
     *       返回 affected rows=0 表示已被其他并发请求处理 → 跳过（防重复评分）</li>
     *   <li><b>FSRS 调度</b>：取 item 对应的 reviewCard → reviewScheduler.apply(card, grade, now, responseMs)
     *       → 更新 stability / difficulty / dueAt / memoryState / reviewCount / lapseCount</li>
     *   <li><b>写 ReviewLog</b>：审计日志 + 调度快照 JSON（含 rating，比自由刷题多一个字段）</li>
     *   <li><b>返回新 session</b>：重新计算当前队列状态 → currentItem = 下一道未处理的题</li>
     * </ol>
     */
    @Transactional
    public StudySessionResponse reviewItem(UUID itemId, ReviewPlanItemRequest request) {
        UUID userId = SecurityUtils.currentUserId();

        // ① 获取当前活跃计划
        StudyPlan plan = activePlan(userId);
        Topic topic = topicRepository.findByIdAndUserId(plan.getTopicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));

        // ② 获取队列项 —— 通过 planId 双重校验，防止跨计划操作
        StudyPlanItem item = studyPlanItemRepository.findByIdAndPlanId(itemId, plan.getId())
            .orElseThrow(() -> ApiException.notFound("Study item not found"));

        Instant now = Instant.now();

        // ③ 原子状态转换：PENDING → ANSWERED
        //    SQL: UPDATE study_plan_item SET status=ANSWERED, answered_at=now
        //         WHERE id=? AND plan_id=? AND status=PENDING
        //    affectedRows = 0 → 已被其他请求处理（并发评分同一道题）
        int updated = studyPlanItemRepository.transitionToAnswered(
            item.getId(), plan.getId(), StudyPlanItemStatus.PENDING, StudyPlanItemStatus.ANSWERED, now);
        if (updated == 0) {
            log.warn("Duplicate review detected for item {} (plan {}), item already processed by another request", itemId, plan.getId());
            return sessionFor(plan, topic, now); // 不重复调度，返回最新 session
        }

        // ④ 查复习卡（userId 过滤）
        ReviewCard card = reviewCardRepository.findByIdAndUserId(item.getReviewCardId(), userId)
            .orElseThrow(() -> ApiException.notFound("Review card not found"));

        // ⑤ FSRS 调度 + 写复习日志
        ReviewScheduler.ScheduleResult schedule = reviewScheduler.apply(card, request.memoryGrade(), now, request.responseMs());
        ReviewLog log = new ReviewLog();
        log.setReviewCardId(card.getId());
        log.setGrade(request.memoryGrade());
        log.setResponseMs(request.responseMs());
        // 计划模式的快照比自由刷题多一个 rating 字段
        log.setSchedulerSnapshotJson("""
            {"dueAt":"%s","stability":%.2f,"difficulty":%.2f,"intervalSeconds":%d,"rating":"%s"}
            """.formatted(
                schedule.dueAt(), schedule.stability(), schedule.difficulty(),
                schedule.interval().toSeconds(), card.getLastRating()
            ).trim());
        reviewLogRepository.save(log);

        // ⑥ 返回新 session（重新计算队列状态）
        return sessionFor(plan, topic, now);
    }

    @Transactional
    public StudySessionResponse skipItem(UUID itemId) {
        UUID userId = SecurityUtils.currentUserId();
        StudyPlan plan = activePlan(userId);
        Topic topic = topicRepository.findByIdAndUserId(plan.getTopicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));
        StudyPlanItem item = studyPlanItemRepository.findByIdAndPlanId(itemId, plan.getId())
            .orElseThrow(() -> ApiException.notFound("Study item not found"));
        if (item.getStatus() != StudyPlanItemStatus.PENDING) {
            throw ApiException.badRequest("Study item is already finished");
        }
        if (item.getItemType() != StudyPlanItemType.DUE) {
            throw ApiException.badRequest("Only due review items can be skipped");
        }

        Instant now = Instant.now();
        // 原子地将 DUE item 从 PENDING 转为 SKIPPED，防止并发重复处理。
        int updated = studyPlanItemRepository.transitionToSkipped(
            item.getId(), plan.getId(), StudyPlanItemStatus.PENDING, StudyPlanItemStatus.SKIPPED, now);
        if (updated == 0) {
            log.warn("Duplicate skip detected for item {} (plan {}), item already processed by another request", itemId, plan.getId());
            return sessionFor(plan, topic, now);
        }
        return sessionFor(plan, topic, now);
    }

    @Transactional
    public StudySessionResponse advanceDay(UUID planId) {
        UUID userId = SecurityUtils.currentUserId();
        StudyPlan plan = activePlan(userId, planId);
        Topic topic = topicRepository.findByIdAndUserId(plan.getTopicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));
        StudyPlanDay currentDay = ensureDay(plan, Instant.now());
        ensureDayItems(plan, currentDay, Instant.now());
        if (studyPlanItemRepository.countByPlanDayIdAndStatus(currentDay.getId(), StudyPlanItemStatus.PENDING) > 0) {
            throw ApiException.badRequest("Finish or skip today's items before continuing");
        }
        plan.setCurrentDayNumber(plan.getCurrentDayNumber() + 1);
        plan.setCurrentStudyDate(today());
        return sessionFor(plan, topic, Instant.now());
    }

    @Transactional
    public StudySessionResponse reschedulePlan(UUID planId, PracticeDtos.ReschedulePlanRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        if (!ALLOWED_DURATIONS.contains(request.durationDays())) {
            throw ApiException.badRequest("Duration must be one of 5, 10, 15, 20, 25, 30 days");
        }
        StudyPlan plan = activePlan(userId, planId);
        Topic topic = topicRepository.findByIdAndUserId(plan.getTopicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));
        plan.setDurationDays(request.durationDays());
        Instant now = Instant.now();
        StudyPlanDay day = ensureDay(plan, now);
        day.setNewQuota(calculateNewQuota(plan));
        return sessionFor(plan, topic, now);
    }

    @Transactional
    public StudySessionResponse resetPlan(UUID planId) {
        UUID userId = SecurityUtils.currentUserId();
        StudyPlan oldPlan = activePlan(userId, planId);
        Topic topic = topicRepository.findByIdAndUserId(oldPlan.getTopicId(), userId)
            .orElseThrow(() -> ApiException.notFound("Topic not found"));
        Instant now = Instant.now();

        reviewCardRepository.bulkResetByUserAndTopic(userId, oldPlan.getTopicId(), now);

        oldPlan.setStatus(StudyPlanStatus.ARCHIVED);
        oldPlan.setArchivedAt(now);
        studyPlanRepository.saveAndFlush(oldPlan);

        StudyPlan newPlan = new StudyPlan();
        newPlan.setUserId(userId);
        newPlan.setTopicId(topic.getId());
        newPlan.setDurationDays(oldPlan.getDurationDays());
        newPlan.setCurrentDayNumber(1);
        newPlan.setCurrentStudyDate(today());
        studyPlanRepository.save(newPlan);
        return sessionFor(newPlan, topic, now);
    }

    /**
     * 构造 StudySessionResponse —— 获取/填充当日队列 + 汇总统计。
     *
     * <p>这是计划模式最核心的数据聚合方法，被 createPlan / session / reviewItem / skipItem / advanceDay 等共用。</p>
     *
     * <h2>内部流程</h2>
     * <ol>
     *   <li>{@link #ensureDay} —— 确保今天有 StudyPlanDay 记录（跨天自动推进）</li>
     *   <li>{@link #ensureDayItems} —— 填充当日队列（DUE 到期卡 + NEW 新题）</li>
     *   <li>查所有 StudyPlanItem —— 按 position 排序</li>
     *   <li>{@link #currentItem} —— 找到第一个 PENDING 的 DUE（没有则取 NEW）</li>
     *   <li>统计：completedCount / duePendingCount / dueBacklogCount / newTotal / newCompleted / topicTotalCards</li>
     * </ol>
     */
    private StudySessionResponse sessionFor(StudyPlan plan, Topic topic, Instant now) {
        // ① 确保今天有 StudyPlanDay
        StudyPlanDay day = ensureDay(plan, now);

        // ② 填充今日队列（DUE + NEW）
        ensureDayItems(plan, day, now);

        // ③ 查所有队列项，按 position 排序
        List<StudyPlanItem> items = studyPlanItemRepository.findByPlanDayIdOrderByPositionAsc(day.getId());

        // ④ 找当前应该展示的题（DUE 优先，然后 NEW）
        StudyPlanItem currentItem = currentItem(items);

        // ⑤ 如果无题可做且 day 未完成 → 标记 completedAt
        if (currentItem == null && day.getCompletedAt() == null) {
            day.setCompletedAt(now);
        }

        // ⑥ 统计汇总
        long completedCount = items.stream()
            .filter(item -> item.getStatus() != StudyPlanItemStatus.PENDING)
            .count();
        long duePendingCount = items.stream()
            .filter(item -> item.getItemType() == StudyPlanItemType.DUE)
            .filter(item -> item.getStatus() == StudyPlanItemStatus.PENDING)
            .count();
        long newTotal = items.stream()
            .filter(item -> item.getItemType() == StudyPlanItemType.NEW)
            .count();
        long newCompleted = items.stream()
            .filter(item -> item.getItemType() == StudyPlanItemType.NEW)
            .filter(item -> item.getStatus() == StudyPlanItemStatus.ANSWERED)
            .count();
        long dueBacklogCount = reviewCardRepository.countDueReviewedByTopic(plan.getUserId(), plan.getTopicId(), now);
        long topicTotalCards = reviewCardRepository.countByTopic(plan.getUserId(), plan.getTopicId());
        long topicNewCards = reviewCardRepository.countNewByTopic(plan.getUserId(), plan.getTopicId());

        // ⑦ 构造 DTO
        StudyPlanItemDto currentDto = currentItem == null ? null : itemDto(plan.getUserId(), currentItem);
        int position = currentItem == null ? (int) completedCount : (int) completedCount + 1;

        return new StudySessionResponse(
            StudyPlanDto.from(plan, topic.getName()),
            day.getDayNumber(),
            day.getStudyDate(),
            day.getNewQuota(),
            newCompleted,
            newTotal,
            duePendingCount,
            dueBacklogCount,
            completedCount,
            items.size(),
            position,
            currentItem == null,
            currentDto,
            topicTotalCards,
            topicTotalCards - topicNewCards  // topicReviewedCards = 总数 - 新题
        );
    }

    /**
     * 确保今天有 StudyPlanDay 记录。自动处理跨天逻辑。
     *
     * <h2>三种情况</h2>
     * <ol>
     *   <li><b>day 已存在且未完成</b>：直接返回（同一天内刷题）</li>
     *   <li><b>day 已完成但跨天了</b>：自动推进到下一天 → 创建新 day</li>
     *   <li><b>day 不存在</b>：新计划第一天 → 创建 day</li>
     * </ol>
     */
    private StudyPlanDay ensureDay(StudyPlan plan, Instant now) {
        LocalDate today = today();

        // 初始化 studyDate（新计划的第一个调用）
        if (plan.getCurrentStudyDate() == null) {
            plan.setCurrentStudyDate(today);
        }

        // 查当前 dayNumber 对应的 StudyPlanDay
        StudyPlanDay day = studyPlanDayRepository
            .findByPlanIdAndDayNumber(plan.getId(), plan.getCurrentDayNumber())
            .orElse(null);

        // 已经完成 + 日期跨天 → 自动推进
        if (day != null && day.getCompletedAt() != null && plan.getCurrentStudyDate().isBefore(today)) {
            plan.setCurrentDayNumber(plan.getCurrentDayNumber() + 1);
            plan.setCurrentStudyDate(today);
            day = null; // 触发新建
        }

        // 已有有效 day → 直接返回
        if (day != null) {
            return day;
        }

        // 创建新 day
        StudyPlanDay newDay = new StudyPlanDay();
        newDay.setPlanId(plan.getId());
        newDay.setDayNumber(plan.getCurrentDayNumber());
        newDay.setStudyDate(plan.getCurrentStudyDate());
        newDay.setNewQuota(calculateNewQuota(plan)); // 计算今天新题配额
        return studyPlanDayRepository.save(newDay);
    }

    /**
     * 填充当日队列的题目项。
     *
     * <p>先收集到期的复习卡（reviewCount>0 && dueAt<=now），
     * 再按当日剩余新题配额填充未学卡（reviewCount=0）。</p>
     *
     * <p><b>注意：</b>此方法未加并发锁。如果同一用户同时发起两个 session() 请求，
     * 可能创建重复的 StudyPlanItem。调用方依赖原子状态转换（transitionToAnswered）
     * 来防止重复处理，但不会阻止重复记录的创建。</p>
     */
    private void ensureDayItems(StudyPlan plan, StudyPlanDay day, Instant now) {
        List<StudyPlanItem> existing = studyPlanItemRepository.findByPlanDayIdOrderByPositionAsc(day.getId());
        Set<UUID> existingCardIds = existing.stream()
            .map(StudyPlanItem::getReviewCardId)
            .collect(Collectors.toSet());
        int nextPosition = existing.stream()
            .map(StudyPlanItem::getPosition)
            .max(Comparator.naturalOrder())
            .orElse(0) + 1;

        for (ReviewCard dueCard : reviewCardRepository.findDueReviewedByTopic(plan.getUserId(), plan.getTopicId(), now)) {
            if (existingCardIds.add(dueCard.getId())) {
                studyPlanItemRepository.save(item(plan, day, dueCard, StudyPlanItemType.DUE, nextPosition++));
            }
        }

        long existingNewCount = existing.stream()
            .filter(item -> item.getItemType() == StudyPlanItemType.NEW)
            .count();
        long slots = Math.max(0, day.getNewQuota() - existingNewCount);
        if (slots == 0) {
            return;
        }
        for (ReviewCard newCard : reviewCardRepository.findNewByTopic(plan.getUserId(), plan.getTopicId())) {
            if (slots == 0) {
                break;
            }
            if (existingCardIds.add(newCard.getId())) {
                studyPlanItemRepository.save(item(plan, day, newCard, StudyPlanItemType.NEW, nextPosition++));
                slots--;
            }
        }
    }

    private StudyPlanItem item(StudyPlan plan, StudyPlanDay day, ReviewCard card, StudyPlanItemType type, int position) {
        StudyPlanItem item = new StudyPlanItem();
        item.setPlanId(plan.getId());
        item.setPlanDayId(day.getId());
        item.setReviewCardId(card.getId());
        item.setItemType(type);
        item.setPosition(position);
        return item;
    }

    /**
     * 计算当天新题配额。
     *
     * <h2>公式</h2>
     * <pre>newQuota = ceil(remainingNewCards / remainingDays)</pre>
     *
     * <p>例如：主题有 100 道新题，10 天计划，第 1 天配额 = ceil(100/10) = 10 道。
     * 第 5 天已经学了 42 道，剩余 58 道，剩余 6 天 → ceil(58/6) = 10 道。
     * 最后一天必然 remainingNew == remainingDays → 刚好学完。</p>
     */
    private int calculateNewQuota(StudyPlan plan) {
        long remainingNew = reviewCardRepository.countNewByTopic(plan.getUserId(), plan.getTopicId());
        if (remainingNew == 0) {
            return 0;
        }
        int remainingDays = Math.max(1, plan.getDurationDays() - plan.getCurrentDayNumber() + 1);
        return (int) Math.ceil(remainingNew / (double) remainingDays);
    }

    /**
     * 找到当前应该展示的题。
     *
     * <h2>优先级</h2>
     * <ol>
     *   <li>DUE（到期复习题）中第一个 PENDING → 优先复习</li>
     *   <li>NEW（新题）中第一个 PENDING → DUE 全部完成后才学新题</li>
     *   <li>都不存在 → null（今天全部完成）</li>
     * </ol>
     */
    private StudyPlanItem currentItem(List<StudyPlanItem> items) {
        return items.stream()
            .filter(item -> item.getStatus() == StudyPlanItemStatus.PENDING)
            .filter(item -> item.getItemType() == StudyPlanItemType.DUE)
            .findFirst()
            .orElseGet(() -> items.stream()
                .filter(item -> item.getStatus() == StudyPlanItemStatus.PENDING)
                .filter(item -> item.getItemType() == StudyPlanItemType.NEW)
                .findFirst()
                .orElse(null));
    }

    private StudyPlanItemDto itemDto(UUID userId, StudyPlanItem item) {
        ReviewCard card = reviewCardRepository.findByIdAndUserId(item.getReviewCardId(), userId)
            .orElseThrow(() -> ApiException.notFound("Review card not found"));
        return StudyPlanItemDto.from(item, card);
    }

    private StudyPlan activePlan(UUID userId) {
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .orElseThrow(() -> ApiException.notFound("Active study plan not found"));
    }

    private StudyPlan activePlan(UUID userId, UUID planId) {
        StudyPlan plan = studyPlanRepository.findByIdAndUserId(planId, userId)
            .orElseThrow(() -> ApiException.notFound("Study plan not found"));
        if (plan.getStatus() != StudyPlanStatus.ACTIVE) {
            throw ApiException.badRequest("Study plan is not active");
        }
        return plan;
    }

    private LocalDate today() {
        return LocalDate.now(STUDY_ZONE);
    }
}
