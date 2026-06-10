package com.gorway.interreview.question;

import java.util.UUID;

/**
 * 向量召回得到的相似题候选。
 *
 * @param questionId 候选题 id
 * @param stemMd 候选题题面
 * @param answerMd 候选题答案
 * @param distance pgvector 返回的距离，越小越相似
 */
public record SimilarQuestionCandidate(UUID questionId, String stemMd, String answerMd, double distance) {
}
