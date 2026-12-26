package com.example.reviewsensebackend.workspaces.controller;

import com.example.reviewsensebackend.workspaces.dto.WorkspaceRequest;
import com.example.reviewsensebackend.workspaces.dto.WorkspaceResponse;
import com.example.reviewsensebackend.workspaces.service.WorkspaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {
    private final WorkspaceService workspaceService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse create(Authentication auth, @Valid @RequestBody WorkspaceRequest request) {
        return workspaceService.create(auth.getName(), request);
    }

    @GetMapping
    public List<WorkspaceResponse> list(Authentication auth) {
        return workspaceService.list(auth.getName());
    }

    @GetMapping("/{workspaceId}")
    public WorkspaceResponse get(Authentication auth, @PathVariable UUID workspaceId) {
        return workspaceService.get(workspaceId, auth.getName());
    }

    @PutMapping("/{workspaceId}")
    public WorkspaceResponse update(Authentication auth, @PathVariable UUID workspaceId,
                                    @Valid @RequestBody WorkspaceRequest request) {
        return workspaceService.update(workspaceId, auth.getName(), request);
    }

    @DeleteMapping("/{workspaceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @PathVariable UUID workspaceId) {
        workspaceService.delete(workspaceId, auth.getName());
    }
}
