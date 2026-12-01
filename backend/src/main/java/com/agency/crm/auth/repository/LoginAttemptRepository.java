package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.LoginAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

    Page<LoginAttempt> findByOrderByAttemptedAtDesc(Pageable pageable);

    Page<LoginAttempt> findByIdentifierIgnoreCaseOrderByAttemptedAtDesc(String identifier, Pageable pageable);

    Page<LoginAttempt> findBySuccessfulFalseOrderByAttemptedAtDesc(Pageable pageable);

    @Query("""
           select count(a) from LoginAttempt a
           where lower(a.identifier) = lower(:identifier)
             and a.successful = false
             and a.attemptedAt > :since
           """)
    long countRecentFailures(@Param("identifier") String identifier, @Param("since") Instant since);

    @Query("""
           select count(a) from LoginAttempt a
           where a.ipAddress = :ip and a.successful = false and a.attemptedAt > :since
           """)
    long countRecentFailuresByIp(@Param("ip") String ip, @Param("since") Instant since);
}
