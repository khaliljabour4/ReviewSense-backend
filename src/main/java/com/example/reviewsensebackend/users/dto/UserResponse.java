package com.example.reviewsensebackend.users.dto;

import com.example.reviewsensebackend.users.entity.GlobalRole;
import com.example.reviewsensebackend.users.entity.User;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String fullName,
        boolean enabled,
        GlobalRole globalRole,
        Instant createdAt,
        Instant updatedAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.isEnabled(),
                user.getGlobalRole(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
