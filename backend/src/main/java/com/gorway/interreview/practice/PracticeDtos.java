package com.gorway.interreview.practice;

import com.gorway.interreview.question.Question;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * 练习接口的请求/响应模型。
 */
public final class PracticeDtos {

    private PracticeDtos() {
    }

    /**
     * 练习页展示的题目内容。
     */
    public record QuestionDto(UUID id, String stemMd, String answerMd, String difficultyLabel) {
        static QuestionDto from(Question question) {
            return new QuestionDto(question.getId(), question.getStemMd(), question.getAnswerMd(), question.getDifficultyLabel());
        }
    }

    /**
     * 练习页展示的记忆状态和调度参数。
     */
    public record ReviewCardDto(
        UUID id,
        MemoryState memoryState,
        double stability,
        double difficulty,
        Instant dueAt,
        String fsrsState,
        String lastRating,
        int reviewCount,
        int lapseCount
    ) {
        static ReviewCardDto from(ReviewCard card) {
            return new ReviewCardDto(
                card.getId(),
                card.getMemoryState(),
                card.getStability(),
                card.getDifficulty(),
                card.getDueAt(),
                card.getFsrsState(),
                card.getLastRating(),
                card.getReviewCount(),
                card.getLapseCount()
            );
        }
    }

    /**
     * 下一张练习卡，附带当前位置和候选总数，方便前端展示进度。
     */
    public record NextCardResponse(ReviewCardDto reviewCard, QuestionDto question, int position, int total) {
        static NextCardResponse from(ReviewCard card, int position, int total) {
            return new NextCardResponse(ReviewCardDto.from(card), QuestionDto.from(card.getQuestion()), position, total);
        }
    }

    /**
     * 用户提交的一次记忆评分。
     */
    public record ReviewRequest(
        @NotNull UUID reviewCardId,
        @NotNull MemoryGrade memoryGrade,
        Long responseMs
    ) {
    }

    public record CreatePlanRequest(
        @NotNull UUID topicId,
        @Min(5) @Max(30) int durationDays
    ) {
    }

    public record ReschedulePlanRequest(
        @Min(5) @Max(30) int durationDays
    ) {
    }

    public record StudyPlanDto(
        UUID id,
        UUID topicId,
        String topicName,
        int durationDays,
        int currentDayNumber,
        LocalDate currentStudyDate,
        StudyPlanStatus status
    ) {
        static StudyPlanDto from(StudyPlan plan, String topicName) {
            return new StudyPlanDto(
                plan.getId(),
                plan.getTopicId(),
                topicName,
                plan.getDurationDays(),
                plan.getCurrentDayNumber(),
                plan.getCurrentStudyDate(),
                plan.getStatus()
            );
        }
    }

    public record StudyPlanItemDto(
        UUID id,
        StudyPlanItemType itemType,
        StudyPlanItemStatus status,
        int position,
        ReviewCardDto reviewCard,
        QuestionDto question
    ) {
        static StudyPlanItemDto from(StudyPlanItem item, ReviewCard card) {
            return new StudyPlanItemDto(
                item.getId(),
                item.getItemType(),
                item.getStatus(),
                item.getPosition(),
                ReviewCardDto.from(card),
                QuestionDto.from(card.getQuestion())
            );
        }
    }

    public record StudySessionResponse(
        StudyPlanDto plan,
        int dayNumber,
        LocalDate studyDate,
        int todayNewQuota,
        long todayNewCompleted,
        long todayNewTotal,
        long duePendingCount,
        long dueBacklogCount,
        long completedCount,
        long totalCount,
        int position,
        boolean completed,
        StudyPlanItemDto currentItem,
        long topicTotalCards,
        long topicReviewedCards
    ) {
        static StudySessionResponse empty() {
            return new StudySessionResponse(null, 0, null, 0, 0, 0, 0, 0, 0, 0, 0, false, null, 0, 0);
        }
    }

    public record ReviewPlanItemRequest(
        @NotNull MemoryGrade memoryGrade,
        Long responseMs
    ) {
    }

    /**
     * 评分后新的到期时间和卡片状态。
     */
    public record ReviewResponse(Instant nextDueAt, ReviewCardDto reviewCard) {
    }

    /**
     * 用户手动修正答案的请求。
     */
    public record UpdateAnswerRequest(@NotBlank String answerMd) {
    }
}
