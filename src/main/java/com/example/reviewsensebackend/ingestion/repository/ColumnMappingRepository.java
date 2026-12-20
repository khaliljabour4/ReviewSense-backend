package com.example.reviewsensebackend.ingestion.repository;

import com.example.reviewsensebackend.ingestion.entity.ColumnMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ColumnMappingRepository extends JpaRepository<ColumnMapping, UUID> {

    List<ColumnMapping> findByTenantIdAndUploadedFileId(UUID tenantId, UUID uploadedFileId);

    boolean existsByTenantIdAndUploadedFileId(UUID tenantId, UUID uploadedFileId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ColumnMapping m where m.tenantId = :tenantId and m.uploadedFileId = :uploadedFileId")
    void deleteByTenantIdAndUploadedFileId(@Param("tenantId") UUID tenantId, @Param("uploadedFileId") UUID uploadedFileId);
}
