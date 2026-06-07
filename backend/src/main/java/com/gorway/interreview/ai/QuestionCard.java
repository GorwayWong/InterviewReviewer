package com.gorway.interreview.ai;

import java.util.List;

public record QuestionCard(
    String stemMd,
    String answerMd,
    List<String> topics,
    String difficultyLabel,
    boolean needsAnswer
) {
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
