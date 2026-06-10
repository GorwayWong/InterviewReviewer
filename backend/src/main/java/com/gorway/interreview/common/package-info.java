/**
 * 后端公共基础设施。
 *
 * <p>本包提供统一响应结构、业务异常、traceId 贯穿、全局异常处理和 Redis
 * token bucket 限流。公共层的目标是让业务模块只表达业务规则，
 * 把 HTTP 状态码、链路追踪和限流细节集中处理。</p>
 */
package com.gorway.interreview.common;
