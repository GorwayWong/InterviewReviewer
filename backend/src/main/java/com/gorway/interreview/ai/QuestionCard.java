package com.gorway.interreview.ai;

import java.util.List;

/**
 * AI/规则抽题后的标准题卡。
 *
 * @param stemMd 题面 Markdown，必须非空才可能入库
 * @param answerMd 答案 Markdown，可以为空；空答案新题通常会被导入服务过滤
 * @param topics 建议挂载的主题名
 * @param difficultyLabel easy/medium/hard/unknown 等难度标签
 * @param needsAnswer 是否仍需要用户补答案
 */
public record QuestionCard(
    String stemMd,
    String answerMd,
    List<String> topics,
    String difficultyLabel,
    boolean needsAnswer
) {
    /**
     * 清理模型输出中的空白、空主题和 null 值，让导入服务拿到稳定格式。
     */
    public QuestionCard normalized() {
        return new QuestionCard(
            stemMd == null ? "" : stemMd.trim(),
            answerMd == null ? "" : answerMd.trim(),
            topics == null ? List.of() : topics.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).distinct().toList(),
            difficultyLabel == null ? "unknown" : difficultyLabel.trim(),
            needsAnswer
        );
    }
}
