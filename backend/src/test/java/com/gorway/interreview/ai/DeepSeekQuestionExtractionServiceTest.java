package com.gorway.interreview.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DeepSeekQuestionExtractionServiceTest {

    @Test
    void usesRuleFallbackWhenDeepSeekIsNotConfigured() {
        ChatModelClient disabledClient = new ChatModelClient() {
            @Override
            public boolean isConfigured() {
                return false;
            }

            @Override
            public Optional<String> chatJson(String systemPrompt, String userPrompt) {
                return Optional.empty();
            }
        };
        DeepSeekQuestionExtractionService service = new DeepSeekQuestionExtractionService(
            disabledClient,
            new RuleBasedQuestionExtractor(),
            new ObjectMapper(),
            null,
            new AppProperties(),
            new AiResultCache(null, new ObjectMapper(), new AppProperties()),
            new RedisRateLimitService(null)
        );

        QuestionExtractionResult result = service.extract("问题：Redis 为什么快？\n答案：内存、IO 多路复用。");

        assertThat(result.warning()).isEqualTo("AI_DISABLED");
        assertThat(result.questions()).hasSize(1);
        assertThat(result.questions().get(0).answerMd()).contains("内存");
    }
}
