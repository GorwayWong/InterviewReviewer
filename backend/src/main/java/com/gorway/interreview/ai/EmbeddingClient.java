package com.gorway.interreview.ai;

import java.util.List;
import java.util.Optional;

/**
 * 题面向量化客户端接口。
 *
 * <p>导入服务只依赖这个接口，因此可以在不改业务流程的情况下替换具体 Embedding 供应商。</p>
 */
public interface EmbeddingClient {

    /**
     * 当前环境是否具备可用配置。
     */
    boolean isConfigured();

    /**
     * 生成输入文本的向量；不可用或限流时返回空。
     */
    Optional<EmbeddingResult> embed(String input);

    /**
     * Embedding 响应的标准格式。
     */
    record EmbeddingResult(String provider, String model, Integer dimension, List<Double> vector) {
    }
}
