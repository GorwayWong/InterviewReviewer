package com.gorway.interreview.ai;

import java.util.Optional;

/**
 * 聊天模型客户端接口 —— AI 模块的核心抽象。
 *
 * <h2>为什么需要这个接口</h2>
 * <p>抽题（DeepSeekQuestionExtractionService）和合并裁决（QuestionMergeDecisionService）
 * 都依赖大语言模型，但不需要知道模型具体是谁。通过这个接口屏蔽供应商细节，
 * 未来接入 Azure OpenAI、通义千问等只需实现本接口即可，业务流程零修改。</p>
 *
 * <h2>两个方法</h2>
 * <ul>
 *   <li><b>isConfigured()</b> — 模型是否可用（有 API Key）。不可用时导入流程自动降级到规则抽题。</li>
 *   <li><b>chatJson()</b> — 发 system + user prompt，要求模型返回 JSON。返回 Optional 表示可能失败（网络/限流/配置缺失），
 *       调用方负责处理空值。</li>
 * </ul>
 *
 * @see DeepSeekChatModelClient 当前唯一实现
 */
public interface ChatModelClient {

    /**
     * 当前环境是否配置了可调用模型。
     * 返回 false 时调用方应降级（不走 AI，用规则兜底）。
     */
    boolean isConfigured();

    /**
     * 发送 system/user prompt，并返回模型原始 JSON 字符串。
     *
     * @param systemPrompt 系统提示词（角色的行为规范 + 输出格式要求）
     * @param userPrompt   用户提示词（具体的任务输入，如"请从以下 Markdown 片段抽题"）
     * @return 模型的原始 JSON 文本；调用失败/无配置/返回空时返回 Optional.empty()
     */
    Optional<String> chatJson(String systemPrompt, String userPrompt);
}
