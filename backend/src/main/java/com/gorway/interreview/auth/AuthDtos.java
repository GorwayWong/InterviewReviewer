package com.gorway.interreview.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
        @Email @NotBlank String email,
        @NotBlank @Size(min = 8, max = 80) String password,
        @NotBlank @Size(max = 80) String nickname
    ) {
    }

    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {
    }

    public record UserDto(UUID id, String email, String nickname) {
        public static UserDto from(AppUser user) {
            return new UserDto(user.getId(), user.getEmail(), user.getNickname());
        }
    }

    public record RegisterResponse(UUID userId) {
    }

    public record LoginResponse(String accessToken, long expiresIn, UserDto user) {
    }
}
