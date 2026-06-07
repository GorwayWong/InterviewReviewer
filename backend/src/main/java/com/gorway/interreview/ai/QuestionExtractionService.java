package com.gorway.interreview.ai;

public interface QuestionExtractionService {

    QuestionExtractionResult extract(String segmentMarkdown);
}
