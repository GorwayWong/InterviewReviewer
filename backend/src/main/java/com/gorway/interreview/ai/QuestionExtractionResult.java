package com.gorway.interreview.ai;

import java.util.List;

public record QuestionExtractionResult(List<QuestionCard> questions, String warning) {

    public static QuestionExtractionResult of(List<QuestionCard> questions) {
        return new QuestionExtractionResult(questions, null);
    }
}
