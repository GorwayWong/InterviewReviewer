package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.question.SimilarQuestionCandidate;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 语义相似题的合并裁决服务。
 *
 * <p>向量检索只能说明两道题“看起来接近”，不能直接证明它们是同一道题。
 * 本服务把新题和候选题交给模型判断，只有高置信度 MERGE 才允许复用已有题。</p>
 */
@Service
public class QuestionMergeDecisionService {

    private static final String SYSTEM_PROMPT = """
        你是面试题合并裁判。你必须输出 json，不要输出解释性文本。
        你要判断 new_question 和 candidate_question 是否应合并为同一张题卡。
        合并标准：
        - 问题本质一致，只是措辞、顺序、标题包装、代码版本差异，可以 MERGE。
        - 考点不同、答案边界不同、一个是另一个的延伸题，不可以合并。
        输出 JSON:
        {"decision":"MERGE|KEEP_SEPARATE","confidence":0.0,"reason":"简短原因"}
        """;

    private final ChatModelClient chatModelClient;
    private final ObjectMapper objectMapper;
    private final AiResultCache aiResultCache;

    public QuestionMergeDecisionService(ChatModelClient chatModelClient, ObjectMapper objectMapper) {
        this(chatModelClient, objectMapper, null);
    }

    @Autowired
    public QuestionMergeDecisionService(ChatModelClient chatModelClient, ObjectMapper objectMapper, AiResultCache aiResultCache) {
        this.chatModelClient = chatModelClient;
        this.objectMapper = objectMapper;
        this.aiResultCache = aiResultCache;
    }

    /**
     * 从候选列表中寻找可以合并的目标题。
     *
     * <p>候选会按向量距离排序传入；一旦模型确认高置信度合并，就返回目标题 id。
     * 没有模型配置或没有候选时，默认保持分离，宁可多一张题也不误合并。</p>
     */
    public QuestionMergeDecision decide(QuestionCard newQuestion, List<SimilarQuestionCandidate> candidates) {
        if (!chatModelClient.isConfigured() || candidates == null || candidates.isEmpty()) {
            return QuestionMergeDecision.keepSeparate("MERGE_LLM_DISABLED_OR_NO_CANDIDATES");
        }
        for (SimilarQuestionCandidate candidate : candidates) {
            QuestionMergeDecision decision = decideOne(newQuestion, candidate);
            if (decision.decision() == MergeDecision.MERGE && decision.confidence() >= 0.75) {
                return decision;
            }
        }
        return QuestionMergeDecision.keepSeparate("NO_CANDIDATE_CONFIRMED_BY_LLM");
    }

    /**
     * 判断新题和一个候选题是否等价。
     *
     * <p>裁决结果按新题 canonical key 和候选题 id 缓存，避免重复询问模型。</p>
     */
    private QuestionMergeDecision decideOne(QuestionCard newQuestion, SimilarQuestionCandidate candidate) {
        String canonicalKey = canonicalKey(newQuestion.stemMd());
        if (aiResultCache != null) {
            QuestionMergeDecision cached = aiResultCache.getMergeDecision(canonicalKey, candidate.questionId().toString()).orElse(null);
            if (cached != null) {
                return cached;
            }
        }
        String userPrompt = """
            请判断以下两道面试题是否应合并，输出 json。

            new_question:
            {
              "stemMd": %s,
              "answerMd": %s
            }

            candidate_question:
            {
              "id": "%s",
              "stemMd": %s,
              "answerMd": %s,
              "vectorDistance": %.6f
            }
            """.formatted(
            json(newQuestion.stemMd()),
            json(newQuestion.answerMd()),
            candidate.questionId(),
            json(candidate.stemMd()),
            json(candidate.answerMd()),
            candidate.distance()
        );
        try {
            String content = chatModelClient.chatJson(SYSTEM_PROMPT, userPrompt).orElse("");
            JsonNode root = objectMapper.readTree(content);
            MergeDecision decision = MergeDecision.valueOf(root.path("decision").asText("KEEP_SEPARATE"));
            double confidence = root.path("confidence").asDouble(0.0);
            String reason = root.path("reason").asText("");
            if (decision == MergeDecision.MERGE) {
                QuestionMergeDecision mergeDecision = QuestionMergeDecision.merge(candidate.questionId(), confidence, reason);
                cacheDecision(canonicalKey, candidate, mergeDecision);
                return mergeDecision;
            }
            QuestionMergeDecision keepSeparateDecision = QuestionMergeDecision.keepSeparate(reason);
            cacheDecision(canonicalKey, candidate, keepSeparateDecision);
            return keepSeparateDecision;
        } catch (RuntimeException | java.io.IOException exception) {
            return QuestionMergeDecision.keepSeparate("MERGE_DECISION_PARSE_FAILED");
        }
    }

    private void cacheDecision(String canonicalKey, SimilarQuestionCandidate candidate, QuestionMergeDecision decision) {
        if (aiResultCache != null) {
            aiResultCache.putMergeDecision(canonicalKey, candidate.questionId().toString(), decision);
        }
    }

    private String json(String value) {
        try {
            return objectMapper.writeValueAsString(value == null ? "" : value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            return "\"\"";
        }
    }

    /**
     * 生成用于合并裁决缓存的题面 key。
     */
    private String canonicalKey(String stemMd) {
        String normalized = Normalizer.normalize(stemMd == null ? "" : stemMd, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ")
            .trim();
        return Hashing.sha256(normalized);
    }
}
