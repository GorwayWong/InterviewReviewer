package com.gorway.interreview.ai;

import java.util.UUID;

/**
 * 语义合并裁决结果。
 *
 * @param decision 是否合并
 * @param targetQuestionId 合并到哪道已有题；仅 MERGE 时有值
 * @param confidence 模型给出的置信度
 * @param reason 简短原因，便于排查误合并或未合并
 */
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
