package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.memberships.entity.TenantRole;
import com.example.reviewsensebackend.users.entity.User;
import com.example.reviewsensebackend.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TenantContextResolver {

    /**
     * Temporary dev fallback while the tenant/membership foundations are not available.
     * Matches the placeholder tenant id used by the existing review controller.
     */
    public static final UUID DEV_DEFAULT_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final UserRepository userRepository;

    public TenantContext current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw ApiException.unauthorized("Authentication is required");
        }

        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .filter(User::isEnabled)
                .orElseThrow(() -> ApiException.unauthorized("Authenticated user no longer exists"));

        // TODO(D-ING-07, D-ING-08, EXT-02, EXT-03): replace this fallback with the verified
        // active-tenant + membership-role contract provided by Omayma/Khalil.
        return new TenantContext(DEV_DEFAULT_TENANT_ID, user.getId(), TenantRole.OWNER);
    }

    public TenantContext requireWriter() {
        TenantContext context = current();
        if (!context.canWrite()) {
            throw ApiException.forbidden("You do not have permission to perform this action");
        }
        return context;
    }
}
