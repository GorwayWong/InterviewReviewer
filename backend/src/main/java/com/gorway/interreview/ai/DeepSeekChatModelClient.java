package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gorway.interreview.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class DeepSeekChatModelClient implements ChatModelClient {

    private final AppProperties appProperties;
    private final AiHttpClient aiHttpClient;

    public DeepSeekChatModelClient(AppProperties appProperties, AiHttpClient aiHttpClient) {
        this.appProperties = appProperties;
        this.aiHttpClient = aiHttpClient;
    }

    @Override
    public boolean isConfigured() {
        return appProperties.getAi().getDeepseek().isEnabled();
    }

    @Override
    public Optional<String> chatJson(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        AppProperties.DeepSeek deepSeek = appProperties.getAi().getDeepseek();
        Map<String, Object> request = Map.of(
            "model", deepSeek.getModel(),
            "temperature", deepSeek.getTemperature(),
            "max_tokens", deepSeek.getMaxTokens(),
            "response_format", Map.of("type", "json_object"),
            "messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
            )
        );
        JsonNode response = aiHttpClient.postJson(deepSeek.getBaseUrl(), "/chat/completions", deepSeek.getApiKey(), request);
        if (response == null) {
            return Optional.empty();
        }
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        return content.isMissingNode() || content.asText().isBlank() ? Optional.empty() : Optional.of(content.asText());
    }
}
