package com.gorway.interreview.ai;

import java.util.UUID;

public record QuestionMergeDecision(
    MergeDecision decision,
    UUID targetQuestionId,
    double confidence,
    String reason
) {
    public static QuestionMergeDecision keepSeparate(String reason) {
        return new QuestionMergeDecision(MergeDecision.KEEP_SEPARATE, null, 0.0, reason);
    }

    public static QuestionMergeDecision merge(UUID targetQuestionId, double confidence, String reason) {
        return new QuestionMergeDecision(MergeDecision.MERGE, targetQuestionId, confidence, reason);
    }
}
