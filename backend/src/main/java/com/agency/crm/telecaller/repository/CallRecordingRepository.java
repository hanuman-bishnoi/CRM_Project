package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CallRecording;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CallRecordingRepository extends JpaRepository<CallRecording, Long> {

    Optional<CallRecording> findByIdAndDeletedAtIsNull(Long id);

    /** Retention job: recordings older than the policy window, not yet archived. */
    @Query("""
           select r from CallRecording r
           where r.deletedAt is null and r.archivedAt is null and r.uploadedAt < :cutoff
           """)
    List<CallRecording> findArchivable(@Param("cutoff") Instant cutoff);

    @Query("select coalesce(sum(r.sizeBytes), 0) from CallRecording r where r.deletedAt is null")
    long totalBytes();
}
