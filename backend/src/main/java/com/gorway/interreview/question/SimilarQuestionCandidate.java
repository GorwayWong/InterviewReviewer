package com.gorway.interreview.question;

import java.util.UUID;

public record SimilarQuestionCandidate(UUID questionId, String stemMd, String answerMd, double distance) {
}
