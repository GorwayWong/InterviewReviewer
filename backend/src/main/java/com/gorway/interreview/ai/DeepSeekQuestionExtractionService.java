package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class DeepSeekQuestionExtractionService implements QuestionExtractionService {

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
            return List.of();
        }
    }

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
