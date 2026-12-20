package com.example.reviewsensebackend.ingestion.repository;

import com.example.reviewsensebackend.ingestion.entity.UploadedFile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UploadedFileRepository extends JpaRepository<UploadedFile, UUID> {

    Optional<UploadedFile> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<UploadedFile> findByTenantIdAndSourceIdAndChecksum(UUID tenantId, UUID sourceId, String checksum);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from UploadedFile f where f.id = :id and f.tenantId = :tenantId")
    Optional<UploadedFile> findByIdAndTenantIdForUpdate(@Param("id") UUID id, @Param("tenantId") UUID tenantId);
}
