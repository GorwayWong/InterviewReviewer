package com.gorway.interreview.ai;

/**
 * 语义合并裁决类型。
 */
public enum MergeDecision {
    /**
     * 新题与候选题本质一致，可以更新并复用候选题。
     */
    MERGE,

    /**
     * 两题不应合并，导入服务会保留新题路径。
     */
    KEEP_SEPARATE
}
