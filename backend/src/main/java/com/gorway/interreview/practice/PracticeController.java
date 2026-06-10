package com.gorway.interreview.practice;

import com.gorway.interreview.common.Result;
import com.gorway.interreview.practice.PracticeDtos.NextCardResponse;
import com.gorway.interreview.practice.PracticeDtos.QuestionDto;
import com.gorway.interreview.practice.PracticeDtos.CreatePlanRequest;
import com.gorway.interreview.practice.PracticeDtos.ReschedulePlanRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewPlanItemRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewResponse;
import com.gorway.interreview.practice.PracticeDtos.StudySessionResponse;
import com.gorway.interreview.practice.PracticeDtos.UpdateAnswerRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 练习接口 —— 两大刷题模式 + 题目增删改。
 *
 * <h2>两大模式</h2>
 * <table>
 *   <tr><th>模式</th><th>Controller 方法</th><th>Service</th><th>前端调用</th></tr>
 *   <tr>
 *     <td><b>自由刷题</b></td>
 *     <td>next() / review()</td>
 *     <td>{@link PracticeService}</td>
 *     <td>按到期时间排序，一张一张取题评分。已废弃，前端未使用。</td>
 *   </tr>
 *   <tr>
 *     <td><b>计划模式</b></td>
 *     <td>createPlan / session / reviewSessionItem / skipSessionItem / advanceDay / reschedulePlan / resetPlan</td>
 *     <td>{@link StudyPlanPracticeService}</td>
 *     <td>每天先复习到期旧题再学新题。这是当前主流程。</td>
 *   </tr>
 * </table>
 *
 * <h2>计划模式 API 路由一览</h2>
 * <pre>
 *   POST   /api/practice/plans                          → 创建刷题计划
 *   GET    /api/practice/session                         → 获取当日刷题上下文
 *   POST   /api/practice/session/items/{itemId}/review   → 提交当日某题的评分
 *   POST   /api/practice/session/items/{itemId}/skip     → 跳过某到期旧题
 *   POST   /api/practice/plans/{planId}/advance-day      → 当天全部完成后进入下一天
 *   PATCH  /api/practice/plans/{planId}/reschedule       → 调整计划总天数
 *   POST   /api/practice/plans/{planId}/reset            → 重置计划进度
 *   PATCH  /api/practice/questions/{questionId}/answer   → 修改某题答案
 *   DELETE /api/practice/questions/{questionId}          → 删除某题
 * </pre>
 *
 * <p>所有接口都需要 Bearer access token（由 {@code /api/**} 的 SecurityConfig 拦截），
 * Controller 通过 {@link com.gorway.interreview.auth.SecurityUtils#currentUserId()} 获取当前用户。</p>
 */
@RestController
@RequestMapping("/api/practice")
public class PracticeController {

    // ── 两个 Service：自由刷题 vs 计划模式 ──
    private final PracticeService practiceService;               // 自由刷题（按到期时间取下一题）
    private final StudyPlanPracticeService studyPlanPracticeService; // 计划模式（每日队列）

    public PracticeController(PracticeService practiceService, StudyPlanPracticeService studyPlanPracticeService) {
        this.practiceService = practiceService;
        this.studyPlanPracticeService = studyPlanPracticeService;
    }

    // ═══════════════════════════════════════════════════════════════
    // 自由刷题模式（前端未使用，保留作为备选）
    // ═══════════════════════════════════════════════════════════════

    /**
     * 获取下一张待练习的题卡。
     * <p>支持按主题过滤（topicIds）和翻页（offset）。includeNew=false 时跳过未复习的新题。</p>
     * <p>返回 null 表示无题可练。</p>
     */
    @GetMapping("/next")
    public Result<NextCardResponse> next(
        @RequestParam(name = "topicIds", required = false) List<UUID> topicIds,
        @RequestParam(name = "includeNew", defaultValue = "true") boolean includeNew,
        @RequestParam(name = "offset", defaultValue = "0") int offset
    ) {
        return Result.ok(practiceService.next(topicIds, includeNew, offset));
    }

    /**
     * 提交一次记忆评分（自由刷题模式）。
     * <p>请求体：reviewCardId（哪张卡）+ memoryGrade（AGAIN/HARD/GOOD/EASY）+ responseMs（反应时间）</p>
     * <p>返回：下次到期时间 + 更新后的卡片状态</p>
     */
    @PostMapping("/review")
    public Result<ReviewResponse> review(@Valid @RequestBody ReviewRequest request) {
        return Result.ok(practiceService.review(request));
    }

    // ═══════════════════════════════════════════════════════════════
    // 计划模式（Plan Mode）—— 当前主流程
    // ═══════════════════════════════════════════════════════════════

    /**
     * 创建刷题计划。
     * <p>选择主题 + 天数（5/10/15/20/25/30）→ 后端按剩余新题均分到每天 → 返回首个 StudySession。</p>
     * <p>如有旧的 ACTIVE 计划 → 自动归档（status=ARCHIVED）。</p>
     */
    @PostMapping("/plans")
    public Result<StudySessionResponse> createPlan(@Valid @RequestBody CreatePlanRequest request) {
        return Result.ok(studyPlanPracticeService.createPlan(request));
    }

    /**
     * 获取当前计划模式的完整 session。
     *
     * <h2>这是计划模式的核心接口</h2>
     * <p>一次调用返回前端需要的全部数据：</p>
     * <ul>
     *   <li><b>plan</b> ← 计划元数据（topicName, durationDays, currentDayNumber, status）</li>
     *   <li><b>currentItem</b> ← 当前要刷的题目（question 题面 + reviewCard 记忆状态）</li>
     *   <li><b>进度统计</b> ← position/totalCount/dueBacklogCount/todayNewCompleted 等</li>
     *   <li><b>completed</b> ← 今天是否已全部完成（前端据此展示「继续下一天」按钮）</li>
     * </ul>
     *
     * <p>前端在页面挂载、评分后、跳过后都会重新调用。</p>
     */
    @GetMapping("/session")
    public Result<StudySessionResponse> session() {
        return Result.ok(studyPlanPracticeService.session());
    }

    /**
     * 对计划模式队列中的一道题提交评分。
     *
     * <h2>评分后的流程</h2>
     * <ol>
     *   <li>原子地将 item 状态 PENDING → ANSWERED（防并发重复评分）</li>
     *   <li>取 item 对应的 reviewCard → 调 FSRS 调度器计算新 dueAt/stability/difficulty</li>
     *   <li>写入 ReviewLog（审计日志，含调度快照 JSON）</li>
     *   <li>返回更新后的 StudySessionResponse（currentItem = 下一道题）</li>
     * </ol>
     *
     * @param itemId  当日队列项的 UUID（StudyPlanItem.uuid）
     * @param request 包含 memoryGrade（AGAIN/HARD/GOOD/EASY）+ responseMs（反应时间，可选）
     */
    @PostMapping("/session/items/{itemId}/review")
    public Result<StudySessionResponse> reviewSessionItem(
        @PathVariable UUID itemId,
        @Valid @RequestBody ReviewPlanItemRequest request
    ) {
        return Result.ok(studyPlanPracticeService.reviewItem(itemId, request));
    }

    /**
     * 跳过当前到期旧题（仅 DUE 类型可跳过）。
     * <p>NEW 类型（新学）不能跳过——必须评分。后端会校验 itemType == DUE。</p>
     * <p>原子转换 PENDING → SKIPPED，返回更新后的 session。</p>
     */
    @PostMapping("/session/items/{itemId}/skip")
    public Result<StudySessionResponse> skipSessionItem(@PathVariable UUID itemId) {
        return Result.ok(studyPlanPracticeService.skipItem(itemId));
    }

    /**
     * 当天所有题完成后进入下一天。
     * <p>前提：当天没有 PENDING 状态的 item（全部已完成或跳过）。</p>
     * <p>后端：currentDayNumber +1，生成新的 StudyPlanDay 和队列。</p>
     */
    @PostMapping("/plans/{planId}/advance-day")
    public Result<StudySessionResponse> advancePlanDay(@PathVariable UUID planId) {
        return Result.ok(studyPlanPracticeService.advanceDay(planId));
    }

    /**
     * 调整计划总天数（不重置进度，只改变新题分配）。
     * <p>效果：newQuota = ceil(剩余新题数 / 剩余天数)，今天是 5 天计划改成 20 天 → 每天新题变少。</p>
     */
    @PatchMapping("/plans/{planId}/reschedule")
    public Result<StudySessionResponse> reschedulePlan(
        @PathVariable UUID planId,
        @Valid @RequestBody ReschedulePlanRequest request
    ) {
        return Result.ok(studyPlanPracticeService.reschedulePlan(planId, request));
    }

    /**
     * 重置计划进度。
     * <p>所有 reviewCard 的 stability/difficulty/dueAt/reviewCount/lapseCount 回归初始值，
     * 历史 ReviewLog 保留。旧计划归档，创建新计划。</p>
     */
    @PostMapping("/plans/{planId}/reset")
    public Result<StudySessionResponse> resetPlan(@PathVariable UUID planId) {
        return Result.ok(studyPlanPracticeService.resetPlan(planId));
    }

    // ═══════════════════════════════════════════════════════════════
    // 题目编辑
    // ═══════════════════════════════════════════════════════════════

    /**
     * 用户手动修改题目答案。
     * <p>先确认题目属于当前用户（通过 reviewCard 关联校验），再更新 question.answerMd。</p>
     */
    @PatchMapping("/questions/{questionId}/answer")
    public Result<QuestionDto> updateQuestionAnswer(
        @PathVariable UUID questionId,
        @Valid @RequestBody UpdateAnswerRequest request
    ) {
        return Result.ok(practiceService.updateQuestionAnswer(questionId, request));
    }

    /**
     * 从当前用户题库中删除一道题。
     * <p>级联删除：reviewCard → reviewLog → sourceQuestion → question（如无其他引用）。</p>
     */
    @DeleteMapping("/questions/{questionId}")
    public Result<Void> deleteQuestion(@PathVariable UUID questionId) {
        practiceService.deleteQuestion(questionId);
        return Result.ok(null);
    }
}
