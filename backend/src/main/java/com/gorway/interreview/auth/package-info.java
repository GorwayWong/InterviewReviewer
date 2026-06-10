/**
 * 认证与会话边界。
 *
 * <p>本包负责用户注册、登录、短期 access token 签发、长期 refresh token
 * 轮换，以及从 Spring Security 上下文中取出当前用户。业务层只依赖
 * {@link com.gorway.interreview.auth.SecurityUtils#currentUserId()} 判断数据归属，
 * 因此各模块的用户隔离逻辑都从这里开始。</p>
 *
 * <p>refresh token 只以哈希形式落库，并通过 HttpOnly cookie 返回给前端；
 * access token 登出后会按 jti 放入 Redis 拒绝列表，弥补 JWT 本身无法主动撤销的问题。</p>
 */
package com.gorway.interreview.auth;
