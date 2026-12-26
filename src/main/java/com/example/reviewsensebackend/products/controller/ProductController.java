package com.example.reviewsensebackend.products.controller;

import com.example.reviewsensebackend.products.dto.ProductRequest;
import com.example.reviewsensebackend.products.dto.ProductResponse;
import com.example.reviewsensebackend.products.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @GetMapping("/workspaces/{workspaceId}/products")
    public List<ProductResponse> list(Authentication auth, @PathVariable UUID workspaceId) {
        return productService.list(workspaceId, auth.getName());
    }

    @PostMapping("/workspaces/{workspaceId}/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(Authentication auth, @PathVariable UUID workspaceId,
                                  @Valid @RequestBody ProductRequest request) {
        return productService.create(workspaceId, auth.getName(), request);
    }

    @GetMapping("/workspaces/{workspaceId}/products/{productId}")
    public ProductResponse get(Authentication auth, @PathVariable UUID workspaceId,
                               @PathVariable UUID productId) {
        return productService.get(productId, workspaceId, auth.getName());
    }
}
