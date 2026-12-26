package com.example.reviewsensebackend.users.service;

import com.example.reviewsensebackend.datasets.repository.DatasetRepository;
import com.example.reviewsensebackend.ingestion.storage.CsvObjectStorage;
import com.example.reviewsensebackend.reviews.repository.ReviewAnalysisRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import com.example.reviewsensebackend.users.dto.UserSummaryResponse;
import com.example.reviewsensebackend.users.repository.UserRepository;
import com.example.reviewsensebackend.workspaces.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserSummaryService {
    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final DatasetRepository datasetRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewAnalysisRepository analysisRepository;
    private final CsvObjectStorage objectStorage;

    @Transactional(readOnly = true)
    public UserSummaryResponse getByEmail(String email) {
        var user = userRepository.findByEmailIgnoreCase(email)
                .filter(com.example.reviewsensebackend.users.entity.User::isEnabled)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        List<UUID> workspaceIds = workspaceRepository.findWorkspaceIdsByOwnerId(user.getId());
        long datasets = 0;
        long reviews = 0;
        long analyses = 0;
        if (!workspaceIds.isEmpty()) {
            datasets = datasetRepository.countByWorkspaceIdIn(workspaceIds);
            reviews = reviewRepository.countByTenantIdIn(workspaceIds);
            analyses = analysisRepository.countForWorkspaceIds(workspaceIds);
        }
        return new UserSummaryResponse(user.getId(), user.getFirstName(), user.getLastName(),
                user.getCompanyName(),
                user.getEmail(), workspaceIds.size(), datasets, reviews, analyses,
                objectStorage.providerName());
    }
}
