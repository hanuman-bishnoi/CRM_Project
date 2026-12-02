package com.agency.crm.system.repository;

import com.agency.crm.system.entity.FileUpload;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FileUploadRepository extends JpaRepository<FileUpload, Long> {

    Optional<FileUpload> findByIdAndDeletedAtIsNull(Long id);

    List<FileUpload> findByRefTypeAndRefIdAndDeletedAtIsNull(String refType, Long refId);

    Page<FileUpload> findByCategoryAndDeletedAtIsNull(FileUpload.Category category, Pageable pageable);

    Page<FileUpload> findByDeletedAtIsNull(Pageable pageable);

    List<FileUpload> findByPurgeAfterBeforeAndDeletedAtIsNull(LocalDate date);

    List<FileUpload> findTop50ByCategoryAndEncryptedFalseAndIdGreaterThanOrderById(
            FileUpload.Category category, Long lastId);

    @Query("select coalesce(sum(f.sizeBytes), 0) from FileUpload f where f.deletedAt is null")
    long totalStorageBytes();

    @Modifying
    @Query("update FileUpload f set f.downloadCount = f.downloadCount + 1 where f.id = :id")
    void incrementDownloadCount(@Param("id") Long id);
}
