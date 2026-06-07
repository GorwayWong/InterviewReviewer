package com.gorway.interreview.practice;

import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class ReviewScheduler {

    public ScheduleResult apply(ReviewCard card, MemoryGrade grade, Instant now) {
        double stability = card.getStability();
        double difficulty = card.getDifficulty();
        int lapseCount = card.getLapseCount();
        Duration interval;

        switch (grade) {
            case FORGOT -> {
                stability = Math.max(0.35, stability * 0.45);
                difficulty = Math.min(10.0, difficulty + 1.2);
                lapseCount += 1;
                interval = Duration.ofHours(4);
            }
            case VAGUE -> {
                stability = Math.max(0.75, stability * 1.15);
                difficulty = Math.min(10.0, difficulty + 0.35);
                interval = Duration.ofDays(Math.max(1, Math.round(stability)));
            }
            case REMEMBERED -> {
                stability = Math.max(1.5, stability * 2.35);
                difficulty = Math.max(1.0, difficulty - 0.55);
                interval = Duration.ofDays(Math.max(3, Math.round(stability)));
            }
            default -> throw new IllegalArgumentException("Unsupported grade: " + grade);
        }

        card.setMemoryState(MemoryState.valueOf(grade.name()));
        card.setStability(round(stability));
        card.setDifficulty(round(difficulty));
        card.setLapseCount(lapseCount);
        card.setReviewCount(card.getReviewCount() + 1);
        card.setLastReviewAt(now);
        card.setDueAt(now.plus(interval));

        return new ScheduleResult(card.getDueAt(), card.getStability(), card.getDifficulty(), interval);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public record ScheduleResult(Instant dueAt, double stability, double difficulty, Duration interval) {
    }
}
