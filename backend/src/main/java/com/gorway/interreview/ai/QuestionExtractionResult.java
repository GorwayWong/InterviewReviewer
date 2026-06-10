package com.gorway.interreview.ai;

import java.util.List;

/**
 * 一个资料片段的抽题结果。
 *
 * @param questions 片段中识别出的题卡
 * @param warning 非致命告警，如 AI 未启用、限流或兜底抽题
 */
public record QuestionExtractionResult(List<QuestionCard> questions, String warning) {

    public static QuestionExtractionResult of(List<QuestionCard> questions) {
        return new QuestionExtractionResult(questions, null);
    }
}
