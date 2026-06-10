package com.gorway.interreview.common;

import java.util.UUID;

/**
 * 当前线程的 traceId 上下文。
 *
 * <p>过滤器会在请求开始时设置、结束时清理；统一响应从这里读取 traceId。</p>
 */
public final class TraceContext {

    private static final ThreadLocal<String> TRACE_ID = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void setTraceId(String traceId) {
        TRACE_ID.set(traceId);
    }

    public static String currentTraceId() {
        String traceId = TRACE_ID.get();
        return traceId == null || traceId.isBlank() ? "n/a" : traceId;
    }

    public static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static void clear() {
        TRACE_ID.remove();
    }
}
