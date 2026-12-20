package com.example.reviewsensebackend.ingestion.repository;

import com.example.reviewsensebackend.ingestion.entity.RejectedRow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface RejectedRowRepository extends JpaRepository<RejectedRow, UUID> {

    Page<RejectedRow> findByTenantIdAndIngestionJobId(UUID tenantId, UUID ingestionJobId, Pageable pageable);

    Page<RejectedRow> findByTenantIdAndIngestionJobIdAndReasonCode(
            UUID tenantId,
            UUID ingestionJobId,
            String reasonCode,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true)
    @Query("delete from RejectedRow r where r.tenantId = :tenantId and r.ingestionJobId = :ingestionJobId")
    void deleteByTenantIdAndIngestionJobId(
            @Param("tenantId") UUID tenantId,
            @Param("ingestionJobId") UUID ingestionJobId
    );
}
