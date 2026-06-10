package com.gorway.interreview.source;

/**
 * 导入任务/资料的处理状态。
 */
public enum ImportStatus {
    /**
     * 任务已创建，尚未开始处理。
     */
    PENDING,

    /**
     * 正在切片、抽题和落库。
     */
    PROCESSING,

    /**
     * 所有片段处理完成。
     */
    COMPLETED,

    /**
     * 异步流程出现致命错误。
     */
    FAILED
}
