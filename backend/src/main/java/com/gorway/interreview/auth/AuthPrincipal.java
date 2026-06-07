package com.gorway.interreview.auth;

import java.util.UUID;

public record AuthPrincipal(UUID userId, String email) {
}
