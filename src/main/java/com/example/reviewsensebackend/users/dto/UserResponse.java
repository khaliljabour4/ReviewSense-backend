package com.example.reviewsensebackend.users.dto;

import com.example.reviewsensebackend.users.entity.User;

import java.util.UUID;

public record UserResponse(
        UUID id,
        String firstName,
        String lastName,
        String companyName,
        String email
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getCompanyName(),
                user.getEmail()
        );
    }
}
