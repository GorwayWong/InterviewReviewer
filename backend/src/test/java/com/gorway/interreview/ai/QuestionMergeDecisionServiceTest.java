package com.gorway.interreview.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class QuestionMergeDecisionServiceTest {

    @Test
    void keepsSeparateWhenLlmIsNotConfigured() {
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
        QuestionMergeDecisionService service = new QuestionMergeDecisionService(disabledClient, new ObjectMapper());

        QuestionMergeDecision decision = service.decide(
            new QuestionCard("HashMap 为什么线程不安全？", "", List.of("Java"), "unknown", true),
            List.of()
        );

        assertThat(decision.decision()).isEqualTo(MergeDecision.KEEP_SEPARATE);
        assertThat(decision.targetQuestionId()).isNull();
    }
}
