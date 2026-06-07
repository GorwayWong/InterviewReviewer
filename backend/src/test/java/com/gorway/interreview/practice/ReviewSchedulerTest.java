package com.gorway.interreview.practice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReviewSchedulerTest {

    private final ReviewScheduler scheduler = new ReviewScheduler();

    @Test
    void forgotMovesCardSoonerAndIncrementsLapse() {
        ReviewCard card = new ReviewCard();
        card.setStability(2.0);
        card.setDifficulty(5.0);

        scheduler.apply(card, MemoryGrade.FORGOT, Instant.parse("2026-06-06T00:00:00Z"));

        assertThat(card.getMemoryState()).isEqualTo(MemoryState.FORGOT);
        assertThat(card.getLapseCount()).isEqualTo(1);
        assertThat(card.getDueAt()).isEqualTo(Instant.parse("2026-06-06T04:00:00Z"));
        assertThat(card.getStability()).isLessThan(2.0);
    }

    @Test
    void rememberedExtendsInterval() {
        ReviewCard card = new ReviewCard();
        card.setStability(2.0);
        card.setDifficulty(5.0);

        scheduler.apply(card, MemoryGrade.REMEMBERED, Instant.parse("2026-06-06T00:00:00Z"));

        assertThat(card.getMemoryState()).isEqualTo(MemoryState.REMEMBERED);
        assertThat(card.getDueAt()).isAfter(Instant.parse("2026-06-08T00:00:00Z"));
        assertThat(card.getDifficulty()).isLessThan(5.0);
    }
}
