package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.memberships.entity.TenantRole;

import java.util.UUID;

/**
 * Verified tenant context resolved server-side. Never built from client-supplied tenant ids.
 */
public record TenantContext(
        UUID tenantId,
        UUID userId,
        TenantRole role
) {
    public boolean canWrite() {
        return role == TenantRole.OWNER || role == TenantRole.ANALYST;
    }
}
