package com.example.reviewsensebackend.analytics.controller;

import com.example.reviewsensebackend.analytics.dto.DashboardOverview;
import com.example.reviewsensebackend.analytics.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping({"/api/v1/dashboard/overview", "/api/v1/workspaces/{workspaceId}/dashboard/overview"})
    public DashboardOverview overview(Authentication auth,
                                      @PathVariable(required = false) UUID workspaceId,
                                      @RequestParam(required = false) UUID workspace) {
        UUID id = workspaceId == null ? workspace : workspaceId;
        if (id == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "workspaceId is required");
        }
        return dashboardService.overview(id, auth.getName());
    }
}
