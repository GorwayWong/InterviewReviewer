package com.gorway.interreview.practice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReviewSchedulerTest {

    private final ReviewScheduler scheduler = new ReviewScheduler();

    @Test
    void againKeepsCardOutOfTheSameDayQueueAndIncrementsLapse() {
        ReviewCard card = new ReviewCard();
        card.setStability(2.0);
        card.setDifficulty(5.0);

        scheduler.apply(card, MemoryGrade.AGAIN, Instant.parse("2026-06-06T00:00:00Z"));

        assertThat(card.getMemoryState()).isEqualTo(MemoryState.FORGOT);
        assertThat(card.getLastRating()).isEqualTo("AGAIN");
        assertThat(card.getFsrsCardJson()).isNotBlank();
        assertThat(card.getLapseCount()).isEqualTo(1);
        assertThat(card.getDueAt()).isEqualTo(Instant.parse("2026-06-07T00:00:00Z"));
    }

    @Test
    void goodExtendsIntervalButCapsAtThirtyDays() {
        ReviewCard card = new ReviewCard();
        card.setStability(100.0);
        card.setDifficulty(5.0);
        card.setReviewCount(1);
        card.setLastReviewAt(Instant.parse("2026-05-01T00:00:00Z"));

        scheduler.apply(card, MemoryGrade.GOOD, Instant.parse("2026-06-06T00:00:00Z"));

        assertThat(card.getMemoryState()).isEqualTo(MemoryState.REMEMBERED);
        assertThat(card.getDueAt()).isAfter(Instant.parse("2026-06-08T00:00:00Z"));
        assertThat(card.getDueAt()).isBeforeOrEqualTo(Instant.parse("2026-07-06T00:00:00Z"));
        assertThat(card.getLastRating()).isEqualTo("GOOD");
    }
}
