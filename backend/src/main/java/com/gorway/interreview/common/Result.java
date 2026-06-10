package com.gorway.interreview.common;

/**
 * 统一 API 响应包装。
 *
 * <p>所有接口都返回 code/message/data/traceId，前端可以用 code 判断业务结果，
 * 用 traceId 和后端日志对应排查问题。</p>
 */
public record Result<T>(int code, String message, T data, String traceId) {

    public static <T> Result<T> ok(T data) {
        return new Result<>(0, "ok", data, TraceContext.currentTraceId());
    }

    public static Result<Void> ok() {
        return ok(null);
    }

    public static <T> Result<T> error(int code, String message) {
        return new Result<>(code, message, null, TraceContext.currentTraceId());
    }
}
