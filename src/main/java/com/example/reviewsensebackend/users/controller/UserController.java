package com.example.reviewsensebackend.users.controller;

import com.example.reviewsensebackend.users.dto.UserResponse;
import com.example.reviewsensebackend.users.dto.UserSummaryResponse;
import com.example.reviewsensebackend.users.dto.UpdatePasswordRequest;
import com.example.reviewsensebackend.users.dto.UpdateProfileRequest;
import com.example.reviewsensebackend.users.service.UserService;
import com.example.reviewsensebackend.users.service.UserSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserSummaryService userSummaryService;

    @GetMapping("/me")
    public UserResponse me(Authentication authentication) {
        return userService.getResponseByEmail(authentication.getName());
    }

    @GetMapping("/me/summary")
    public UserSummaryResponse summary(Authentication authentication) {
        return userSummaryService.getByEmail(authentication.getName());
    }

    @PutMapping("/me")
    public UserResponse updateProfile(Authentication authentication,
                                      @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(authentication.getName(), request);
    }

    @PutMapping("/me/password")
    public void updatePassword(Authentication authentication,
                               @Valid @RequestBody UpdatePasswordRequest request) {
        userService.updatePassword(authentication.getName(), request);
    }
}
