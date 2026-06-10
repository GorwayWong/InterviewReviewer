package com.gorway.interreview.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * 认证接口的请求/响应模型。
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * 注册请求。
     */
    public record RegisterRequest(
        @Email @NotBlank String email,
        @NotBlank @Size(min = 8, max = 80) String password,
        @NotBlank @Size(max = 80) String nickname,
        @NotBlank @Size(min = 6, max = 6) String code
    ) {
    }

    /**
     * 登录请求。
     */
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {
    }

    /**
     * 返回给前端的用户公开信息，不包含密码哈希或状态内部字段。
     */
    public record UserDto(UUID id, String email, String nickname) {
        public static UserDto from(AppUser user) {
            return new UserDto(user.getId(), user.getEmail(), user.getNickname());
        }
    }

    /**
     * 注册成功后返回用户 id。
     */
    public record RegisterResponse(UUID userId) {
    }

    /**
     * 登录/刷新成功后的 access token 和用户信息。
     */
    public record LoginResponse(String accessToken, long expiresIn, UserDto user) {
    }

    /**
     * 图形验证码响应：前端用 imageBase64 展示图片，后续请求带上 captchaToken。
     */
    public record CaptchaResponse(String captchaToken, String imageBase64) {
    }

    /**
     * 发送邮箱验证码请求：需要先通过图形验证码校验。
     */
    public record SendCodeRequest(
        @Email @NotBlank String email,
        @NotBlank String captchaToken,
        @NotBlank String captchaAnswer
    ) {
    }

    /**
     * 发送邮箱验证码成功响应：cooldownSeconds 供前端启动倒计时。
     */
    public record SendCodeResponse(int cooldownSeconds) {
    }

    /**
     * 查询冷却状态响应：0 表示可以发送，>0 表示剩余冷却秒数。
     */
    public record SendCodeCooldownResponse(int cooldownSeconds) {
    }

    /**
     * 修改昵称请求。
     */
    public record UpdateNicknameRequest(@NotBlank @Size(max = 80) String nickname) {
    }

    /**
     * 修改密码请求。
     */
    public record UpdatePasswordRequest(
        @NotBlank String oldPassword,
        @NotBlank @Size(min = 8, max = 80) String newPassword
    ) {
    }

    /**
     * 注销账号响应。
     */
    public record DeleteAccountResponse(java.time.Instant deletedAt) {
    }
}
