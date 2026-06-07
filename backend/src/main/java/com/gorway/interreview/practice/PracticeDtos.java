package com.gorway.interreview.practice;

import com.gorway.interreview.question.Question;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.UUID;

public final class PracticeDtos {

    private PracticeDtos() {
    }

    public record QuestionDto(UUID id, String stemMd, String answerMd, String difficultyLabel) {
        static QuestionDto from(Question question) {
            return new QuestionDto(question.getId(), question.getStemMd(), question.getAnswerMd(), question.getDifficultyLabel());
        }
    }

    public record ReviewCardDto(
        UUID id,
        MemoryState memoryState,
        double stability,
        double difficulty,
        Instant dueAt,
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
                card.getReviewCount(),
                card.getLapseCount()
            );
        }
    }

    public record NextCardResponse(ReviewCardDto reviewCard, QuestionDto question, int position, int total) {
        static NextCardResponse from(ReviewCard card, int position, int total) {
            return new NextCardResponse(ReviewCardDto.from(card), QuestionDto.from(card.getQuestion()), position, total);
        }
    }

    public record ReviewRequest(
        @NotNull UUID reviewCardId,
        @NotNull MemoryGrade memoryGrade,
        Long responseMs
    ) {
    }

    public record ReviewResponse(Instant nextDueAt, ReviewCardDto reviewCard) {
    }

    public record UpdateAnswerRequest(@NotBlank String answerMd) {
    }
}
