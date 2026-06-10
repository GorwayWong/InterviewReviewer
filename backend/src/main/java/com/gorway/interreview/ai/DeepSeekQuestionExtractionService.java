package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 基于 DeepSeek 的结构化抽题服务。
 *
 * <p>这是导入流程的首选抽题器：让模型把 Markdown 片段转换成题卡 JSON。
 * 为了保证导入可用性，模型不可用、限流、调用失败或解析失败时都会退回
 * {@link RuleBasedQuestionExtractor}。</p>
 */
@Service
public class DeepSeekQuestionExtractionService implements QuestionExtractionService {

    private static final Logger log = LoggerFactory.getLogger(DeepSeekQuestionExtractionService.class);

    private static final String SYSTEM_PROMPT = """
        你是面试题导入清洗器。你必须输出 json，不要输出解释性文本。
        JSON schema:
        {
          "questions": [
            {
              "stemMd": "Markdown 题面",
              "answerMd": "Markdown 答案，没有答案则为空字符串",
              "topics": ["Java"],
              "difficultyLabel": "easy|medium|hard|unknown",
              "needsAnswer": true
            }
          ]
        }
        约束：
        - 不补造事实。
        - 保留代码块、LaTeX、图片链接。
        - topics 只能从 Java、Spring、数据库、Redis、网络、算法、系统设计 中选择。
        - 如果片段没有题目，questions 返回空数组。
        """;

    private final ChatModelClient chatModelClient;
    private final RuleBasedQuestionExtractor fallbackExtractor;
    private final ObjectMapper objectMapper;
    private final AiCallLogRepository aiCallLogRepository;
    private final AppProperties appProperties;
    private final AiResultCache aiResultCache;
    private final RedisRateLimitService rateLimitService;

    public DeepSeekQuestionExtractionService(
        ChatModelClient chatModelClient,
        RuleBasedQuestionExtractor fallbackExtractor,
        ObjectMapper objectMapper,
        AiCallLogRepository aiCallLogRepository,
        AppProperties appProperties,
        AiResultCache aiResultCache,
        RedisRateLimitService rateLimitService
    ) {
        this.chatModelClient = chatModelClient;
        this.fallbackExtractor = fallbackExtractor;
        this.objectMapper = objectMapper;
        this.aiCallLogRepository = aiCallLogRepository;
        this.appProperties = appProperties;
        this.aiResultCache = aiResultCache;
        this.rateLimitService = rateLimitService;
    }

    /**
     * 从一个 Markdown 片段中抽取题卡。
     *
     * <p>结果按模型和片段内容缓存，避免同一资料重复导入时反复消耗模型调用。
     * warning 字段用于告诉上游本次是否发生 AI 降级，但不阻断入库。</p>
     */
    @Override
    public QuestionExtractionResult extract(String segmentMarkdown) {
        if (!chatModelClient.isConfigured()) {
            return new QuestionExtractionResult(fallbackExtractor.extract(segmentMarkdown), "AI_DISABLED");
        }
        String model = appProperties.getAi().getDeepseek().getModel();
        QuestionExtractionResult cached = aiResultCache.getExtraction(model, segmentMarkdown).orElse(null);
        if (cached != null) {
            return cached;
        }
        if (!rateLimitService.isAllowed("ai:extraction:" + model, appProperties.getRateLimit().getAiExtraction())) {
            logCall(segmentMarkdown, "RATE_LIMITED", "AI extraction rate limited");
            return new QuestionExtractionResult(fallbackExtractor.extract(segmentMarkdown), "AI_RATE_LIMITED");
        }
        try {
            String userPrompt = "请从以下 Markdown 片段中抽取面试题，输出 json：\n\n" + segmentMarkdown;
            String content = chatModelClient.chatJson(SYSTEM_PROMPT, userPrompt).orElse("");
            logCall(segmentMarkdown, "OK", null);
            List<QuestionCard> cards = parseCards(content);
            QuestionExtractionResult result;
            if (cards.isEmpty()) {
                result = QuestionExtractionResult.of(fallbackExtractor.extract(segmentMarkdown));
            } else {
                result = QuestionExtractionResult.of(cards);
            }
            aiResultCache.putExtraction(model, segmentMarkdown, result);
            return result;
        } catch (RuntimeException exception) {
            logCall(segmentMarkdown, "FAILED", exception.getMessage());
            return new QuestionExtractionResult(fallbackExtractor.extract(segmentMarkdown), "AI_FALLBACK");
        }
    }

    /**
     * 解析模型返回的 JSON。
     *
     * <p>模型可能返回数组，也可能按约定返回 {"questions": [...]}；无法解析时返回空列表，
     * 让上层走规则兜底。</p>
     */
    private List<QuestionCard> parseCards(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(content);
            JsonNode questionsNode = root.isArray() ? root : root.path("questions");
            if (!questionsNode.isArray()) {
                return List.of();
            }
            List<QuestionCard> cards = new ArrayList<>();
            for (JsonNode node : questionsNode) {
                List<String> topics = new ArrayList<>();
                node.path("topics").forEach(topic -> topics.add(topic.asText()));
                QuestionCard card = new QuestionCard(
                    node.path("stemMd").asText(""),
                    node.path("answerMd").asText(""),
                    topics,
                    node.path("difficultyLabel").asText("unknown"),
                    node.path("needsAnswer").asBoolean(false)
                ).normalized();
                if (!card.stemMd().isBlank()) {
                    cards.add(card);
                }
            }
            return cards;
        } catch (Exception exception) {
            log.warn("Failed to parse AI response as JSON, falling back to rule-based extraction: {}",
                exception.getMessage().length() > 200
                    ? exception.getMessage().substring(0, 200) + "..."
                    : exception.getMessage());
            return List.of();
        }
    }

    /**
     * 记录 AI 调用审计信息。
     *
     * <p>只保存请求 hash 和状态，不保存完整资料内容，减少敏感内容落库。</p>
     */
    private void logCall(String request, String status, String errorMessage) {
        if (aiCallLogRepository == null) {
            return;
        }
        AiCallLog log = new AiCallLog();
        log.setProvider("deepseek");
        log.setModel(appProperties.getAi().getDeepseek().getModel());
        log.setTask("question_extraction");
        log.setRequestHash(Hashing.sha256(request == null ? "" : request));
        log.setResponseStatus(status);
        log.setErrorMessage(errorMessage == null ? null : errorMessage.substring(0, Math.min(errorMessage.length(), 500)));
        aiCallLogRepository.save(log);
    }
}
