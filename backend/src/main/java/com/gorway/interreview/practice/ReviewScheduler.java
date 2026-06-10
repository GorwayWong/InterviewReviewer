package com.gorway.interreview.practice;

import java.time.Duration;
import java.time.Instant;
import io.github.openspacedrepetition.Card;
import io.github.openspacedrepetition.CardAndReviewLog;
import io.github.openspacedrepetition.Rating;
import io.github.openspacedrepetition.Scheduler;
import io.github.openspacedrepetition.State;
import org.springframework.stereotype.Component;

/**
 * 轻量间隔复习调度器，封装 Java-FSRS 算法库。
 *
 * <h2>业务背景</h2>
 * <p>FSRS（Free Spaced Repetition Scheduler）是一种基于记忆模型的开源间隔复习算法。
 * 与传统 SM-2（如 Anki）相比，FSRS 使用 stability（记忆稳定度）和 difficulty（题目难度）
 * 两个维度建模，能更准确预测用户何时需要复习。</p>
 *
 * <h2>参数说明</h2>
 * <ul>
 *   <li><b>desiredRetention=0.9</b>：希望用户在下一次复习时仍有 90% 概率记住</li>
 *   <li><b>learningSteps/relearningSteps=空</b>：不使用分阶段学习卡片，每次复习直接进入主调度</li>
 *   <li><b>maximumInterval=30 天</b>：最大复习间隔，避免面试备考间隔过长</li>
 *   <li><b>enableFuzzing=false</b>：禁用到期时间微调，保证可预测性</li>
 * </ul>
 *
 * <h2>评分映射</h2>
 * <p>用户 4 级评分 → FSRS Rating：</p>
 * <pre>
 *   AGAIN/FORGOT → AGAIN（完全忘记）
 *   HARD/VAGUE   → HARD（犹豫想起）
 *   GOOD/REMEMBERED → GOOD（顺利想起）
 *   EASY         → EASY（轻松想起）
 * </pre>
 *
 * <h2>数据持久化</h2>
 * <p>调度结果通过 JPA 脏检查自动持久化到 {@link ReviewCard} 的字段中，
 * 同时把 FSRS 的完整 Card 状态序列化为 JSON 快照（fsrsCardJson），
 * 保证下次调度时可以完整恢复算法内部状态。</p>
 */
@Component
public class ReviewScheduler {

    private final Scheduler scheduler = Scheduler.builder()
        .desiredRetention(0.9)
        .learningSteps(new Duration[] {})
        .relearningSteps(new Duration[] {})
        .maximumInterval(30)
        .enableFuzzing(false)
        .build();

    /**
     * 将一次用户评分应用到复习卡上。
     *
     * <h2>调度过程</h2>
     * <ol>
     *   <li>把用户的 4 级评分映射为 FSRS Rating（AGAIN/HARD/GOOD/EASY）</li>
     *   <li>从 ReviewCard 构建 FSRS Card 对象（优先取 fsrsCardJson 快照，缺失则从列重建）</li>
     *   <li>调 FSRS scheduler.reviewCard() → 返回新的 Card 状态</li>
     *   <li>把 FSRS 结果回写到 ReviewCard 的各个列（JPA 脏检查自动持久化）</li>
     * </ol>
     *
     * <p>方法会直接修改传入的 {@link ReviewCard}，调用方依赖 JPA 脏检查持久化这些变化。</p>
     */
    public ScheduleResult apply(ReviewCard card, MemoryGrade grade, Instant now) {
        return apply(card, grade, now, null);
    }

    /**
     * 带反应时间的调度（计划模式专用）。
     *
     * @param responseMs 从题面展示到用户评分的时间差（毫秒），可选，FSRS 作为辅助参考
     */
    public ScheduleResult apply(ReviewCard card, MemoryGrade grade, Instant now, Long responseMs) {
        // ── ① 评分映射：用户的 4 级评分 → FSRS Rating ──
        // AGAIN/FORGOT → Rating.AGAIN（完全忘记，间隔归零）
        // HARD/VAGUE   → Rating.HARD  （犹豫想起，间隔微增）
        // GOOD/REMEMBERED → Rating.GOOD（顺利想起，正常增长）
        // EASY         → Rating.EASY  （轻松想起，大幅增长）
        Rating rating = toFsrsRating(grade);

        // ── ② 构建 FSRS Card：优先从 JSON 快照恢复完整状态，否则从列重建 ──
        Card fsrsCard = fsrsCard(card, now);

        // ── ③ 核心调度：FSRS 算法计算新的到期时间/稳定度/难度 ──
        CardAndReviewLog result = scheduler.reviewCard(fsrsCard, rating, now, reviewDuration(responseMs));
        Card updated = result.card();

        // ── ④ 回写 ReviewCard 字段（JPA 脏检查在事务提交时 UPDATE）──
        card.setMemoryState(toMemoryState(grade));      // 本轮记忆状态
        card.setFsrsCardJson(updated.toJson());         // FSRS 完整状态快照（下次恢复用）
        card.setFsrsState(updated.getState().name());   // LEARNING / REVIEW / RELEARNING
        card.setLastRating(rating.name());              // 最近一次评分
        card.setStability(round(updated.getStability()));   // 记忆稳定度（越大越不容易忘）
        card.setDifficulty(round(updated.getDifficulty())); // 主观难度（越大越难）
        if (rating == Rating.AGAIN) {
            card.setLapseCount(card.getLapseCount() + 1);  // 遗忘次数 +1
        }
        card.setReviewCount(card.getReviewCount() + 1);     // 总复习次数 +1
        card.setLastReviewAt(now);                          // 最近复习时间
        card.setDueAt(updated.getDue());                    // 下次到期时间

        // ── ⑤ 返回调度结果（供调用方写日志快照）──
        return new ScheduleResult(
            card.getDueAt(),
            card.getStability(),
            card.getDifficulty(),
            Duration.between(now, card.getDueAt())  // 下次复习间隔
        );
    }

    private Card fsrsCard(ReviewCard reviewCard, Instant now) {
        if (reviewCard.getFsrsCardJson() != null && !reviewCard.getFsrsCardJson().isBlank()) {
            try {
                return Card.fromJson(reviewCard.getFsrsCardJson());
            } catch (RuntimeException ignored) {
                // Fall through and rebuild from legacy columns.
            }
        }
        Card.Builder builder = Card.builder()
            .state(reviewCard.getReviewCount() == 0 ? State.LEARNING : State.REVIEW)
            .due(reviewCard.getDueAt() == null ? now : reviewCard.getDueAt());
        if (reviewCard.getId() != null) {
            builder.cardId(reviewCard.getId().hashCode());
        }
        if (reviewCard.getReviewCount() > 0) {
            builder.stability(Math.max(0.001, reviewCard.getStability()))
                .difficulty(Math.max(1.0, reviewCard.getDifficulty()));
            if (reviewCard.getLastReviewAt() != null) {
                builder.lastReview(reviewCard.getLastReviewAt());
            }
        }
        return builder.build();
    }

    private Rating toFsrsRating(MemoryGrade grade) {
        return switch (grade) {
            case AGAIN, FORGOT -> Rating.AGAIN;
            case HARD, VAGUE -> Rating.HARD;
            case GOOD, REMEMBERED -> Rating.GOOD;
            case EASY -> Rating.EASY;
        };
    }

    private MemoryState toMemoryState(MemoryGrade grade) {
        return switch (grade) {
            case AGAIN, FORGOT -> MemoryState.FORGOT;
            case HARD, VAGUE -> MemoryState.VAGUE;
            case GOOD, EASY, REMEMBERED -> MemoryState.REMEMBERED;
        };
    }

    private Integer reviewDuration(Long responseMs) {
        if (responseMs == null) {
            return null;
        }
        return Math.toIntExact(Math.min(Integer.MAX_VALUE, Math.max(0, responseMs)));
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * 调度后的关键结果，用于返回前端和写入复习日志快照。
     */
    public record ScheduleResult(Instant dueAt, double stability, double difficulty, Duration interval) {
    }
}
