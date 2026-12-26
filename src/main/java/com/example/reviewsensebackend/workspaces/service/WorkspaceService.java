package com.example.reviewsensebackend.workspaces.service;

import com.example.reviewsensebackend.users.repository.UserRepository;
import com.example.reviewsensebackend.workspaces.dto.WorkspaceRequest;
import com.example.reviewsensebackend.workspaces.dto.WorkspaceResponse;
import com.example.reviewsensebackend.workspaces.entity.Workspace;
import com.example.reviewsensebackend.workspaces.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkspaceService {
    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;

    @Transactional
    public WorkspaceResponse create(String email, WorkspaceRequest request) {
        var owner = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return WorkspaceResponse.from(workspaceRepository.save(
                new Workspace(request.name().trim(), request.description(), owner)));
    }

    @Transactional(readOnly = true)
    public List<WorkspaceResponse> list(String email) {
        return workspaceRepository.findByOwnerEmailIgnoreCaseOrderByCreatedAtDesc(email)
                .stream().map(WorkspaceResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Workspace getOwned(UUID id, String email) {
        return workspaceRepository.findByIdAndOwnerEmailIgnoreCase(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
    }

    @Transactional(readOnly = true)
    public WorkspaceResponse get(UUID id, String email) {
        return WorkspaceResponse.from(getOwned(id, email));
    }

    @Transactional
    public WorkspaceResponse update(UUID id, String email, WorkspaceRequest request) {
        Workspace workspace = getOwned(id, email);
        workspace.setName(request.name().trim());
        workspace.setDescription(request.description());
        return WorkspaceResponse.from(workspace);
    }

    @Transactional
    public void delete(UUID id, String email) {
        workspaceRepository.delete(getOwned(id, email));
    }
}
