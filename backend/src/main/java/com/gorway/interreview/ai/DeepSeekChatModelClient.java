package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gorway.interreview.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * DeepSeek Chat Completions 客户端 —— 当前唯一的 ChatModelClient 实现。
 *
 * <h2>调用接口</h2>
 * <p>POST {baseUrl}/chat/completions，标准 OpenAI 兼容格式。</p>
 *
 * <h2>请求体</h2>
 * <pre>
 * {
 *   "model": "deepseek-v4-flash",
 *   "temperature": 0.2,
 *   "max_tokens": 4096,
 *   "response_format": { "type": "json_object" },
 *   "messages": [
 *     { "role": "system", "content": "你是面试题导入清洗器..." },
 *     { "role": "user", "content": "请从以下 Markdown 片段中抽取面试题..." }
 *   ]
 * }
 * </pre>
 *
 * <h2>为什么 temperature=0.2</h2>
 * <p>抽题和合并裁决都需要高确定性输出，不是创意写作。0.2 保证模型在相同输入下输出一致性高，
 * 同时保留一点随机性，不至于卡死。</p>
 *
 * <h2>为什么 response_format=json_object</h2>
 * <p>告诉 DeepSeek 必须输出合法 JSON，防止模型在 JSON 外包 markdown 代码块或解释文本。</p>
 *
 * <h2>isConfigured 判断依据</h2>
 * <p>API Key 非空即为可用，不需要做连通性检查。实际连通性在第一次调用时自然验证。</p>
 *
 * @see AiHttpClient 底层 HTTP 工具（重试、超时、鉴权）
 */
@Component
public class DeepSeekChatModelClient implements ChatModelClient {

    private final AppProperties appProperties;
    private final AiHttpClient aiHttpClient;    // 统一的 AI HTTP 客户端（Bearer 鉴权 + 重试）

    public DeepSeekChatModelClient(AppProperties appProperties, AiHttpClient aiHttpClient) {
        this.appProperties = appProperties;
        this.aiHttpClient = aiHttpClient;
    }

    @Override
    public boolean isConfigured() {
        return appProperties.getAi().getDeepseek().isEnabled();
    }

    /**
     * 调用 DeepSeek Chat Completions 并返回 message.content 字符串。
     *
     * <h2>返回值处理</h2>
     * <pre>
     *   请求成功 + content 非空 → Optional.of(content)
     *   未配置 / 网络失败 / content 为空 → Optional.empty()
     * </pre>
     *
     * @return 模型的 JSON 文本（如 {"questions": [...]}）；失败时 Optional.empty()
     */
    @Override
    public Optional<String> chatJson(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        AppProperties.DeepSeek deepSeek = appProperties.getAi().getDeepseek();

        // 构造 OpenAI 兼容的 Chat Completions 请求体
        Map<String, Object> request = Map.of(
            "model", deepSeek.getModel(),
            "temperature", deepSeek.getTemperature(),
            "max_tokens", deepSeek.getMaxTokens(),
            "response_format", Map.of("type", "json_object"),  // 要求模型输出纯 JSON
            "messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
            )
        );

        // POST {baseUrl}/chat/completions — AiHttpClient 处理 Bearer 鉴权 + 重试 + 超时
        JsonNode response = aiHttpClient.postJson(
            deepSeek.getBaseUrl(), "/chat/completions", deepSeek.getApiKey(), request);
        if (response == null) {
            return Optional.empty();
        }

        // 从 OpenAI 格式响应中提取 message.content：
        // { "choices": [{ "message": { "content": "{\"questions\":[...]}" } }] }
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        return content.isMissingNode() || content.asText().isBlank()
            ? Optional.empty()
            : Optional.of(content.asText());
    }
}
