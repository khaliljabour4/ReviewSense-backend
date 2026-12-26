package com.example.reviewsensebackend.reviews.repository;

import com.example.reviewsensebackend.reviews.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID> {
    Optional<Review> findByIdAndTenantId(UUID id, UUID tenantId);
    List<Review> findByTenantIdAndSourceId(UUID tenantId, UUID sourceId);
    List<Review> findByTenantId(UUID tenantId);
    long countByTenantId(UUID tenantId);
    long countByTenantIdIn(Iterable<UUID> tenantIds);
    boolean existsByTenantIdAndSourceIdAndExternalId(UUID tenantId, UUID sourceId, String externalId);
    boolean existsByTenantIdAndSourceIdAndContentHash(UUID tenantId, UUID sourceId, String contentHash);

    @Query("""
        SELECT r FROM Review r
        WHERE r.tenantId = :tenantId
          AND (:sourceId IS NULL OR r.sourceId = :sourceId)
          AND (:language IS NULL OR r.language = :language)
          AND (:minRating IS NULL OR r.rating >= :minRating)
          AND (:maxRating IS NULL OR r.rating <= :maxRating)
        """)
    Page<Review> search(@Param("tenantId") UUID tenantId, @Param("sourceId") UUID sourceId,
                        @Param("language") String language, @Param("minRating") Integer minRating,
                        @Param("maxRating") Integer maxRating, Pageable pageable);
}