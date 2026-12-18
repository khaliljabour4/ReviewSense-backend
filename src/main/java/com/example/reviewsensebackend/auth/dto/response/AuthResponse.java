package com.example.reviewsensebackend.auth.dto.response;

import com.example.reviewsensebackend.users.dto.UserResponse;

public record AuthResponse(
        String tokenType,
        String accessToken,
        long accessTokenExpiresIn,
        String refreshToken,
        UserResponse user
) {
}
