package com.example.reviewsensebackend.products.service;

import com.example.reviewsensebackend.products.dto.ProductRequest;
import com.example.reviewsensebackend.products.dto.ProductResponse;
import com.example.reviewsensebackend.products.entity.Product;
import com.example.reviewsensebackend.products.repository.ProductRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import com.example.reviewsensebackend.workspaces.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;
    private final ReviewRepository reviewRepository;
    private final WorkspaceService workspaceService;

    @Transactional(readOnly = true)
    public List<ProductResponse> list(UUID workspaceId, String email) {
        workspaceService.getOwned(workspaceId, email);
        var reviews = reviewRepository.findByTenantId(workspaceId);
        return productRepository.findByWorkspaceIdOrderByNameAsc(workspaceId).stream()
                .map(product -> ProductResponse.from(product, reviews.stream()
                        .filter(review -> product.getName().equalsIgnoreCase(review.getProductName())).count()))
                .toList();
    }

    @Transactional
    public ProductResponse create(UUID workspaceId, String email, ProductRequest request) {
        workspaceService.getOwned(workspaceId, email);
        String normalized = request.name().trim().toLowerCase(Locale.ROOT);
        Product product = productRepository.findByWorkspaceIdAndNormalizedName(workspaceId, normalized)
                .orElseGet(() -> productRepository.save(new Product(workspaceId, request.name())));
        return ProductResponse.from(product, reviewRepository.findByTenantId(workspaceId).stream()
                .filter(review -> product.getName().equalsIgnoreCase(review.getProductName())).count());
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID productId, UUID workspaceId, String email) {
        workspaceService.getOwned(workspaceId, email);
        Product product = productRepository.findById(productId)
                .filter(item -> item.getWorkspaceId().equals(workspaceId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        long count = reviewRepository.findByTenantId(workspaceId).stream()
                .filter(review -> product.getName().equalsIgnoreCase(review.getProductName())).count();
        return ProductResponse.from(product, count);
    }
}
