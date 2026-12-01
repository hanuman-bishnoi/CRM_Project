package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserSessionRepository extends JpaRepository<UserSession, Long> {

    Optional<UserSession> findByTokenId(String tokenId);

    List<UserSession> findByUserIdAndRevokedAtIsNullOrderByLastActiveAtDesc(Long userId);

    @Modifying
    @Query("update UserSession s set s.revokedAt = :now, s.revokeReason = :reason "
            + "where s.userId = :userId and s.revokedAt is null")
    int revokeAllForUser(@Param("userId") Long userId,
                         @Param("now") Instant now,
                         @Param("reason") String reason);

    @Modifying
    @Query("update UserSession s set s.revokedAt = :now, s.revokeReason = :reason "
            + "where s.tokenId = :tokenId and s.revokedAt is null")
    int revokeByTokenId(@Param("tokenId") String tokenId,
                        @Param("now") Instant now,
                        @Param("reason") String reason);

    @Modifying
    @Query("update UserSession s set s.lastActiveAt = :now where s.tokenId = :tokenId")
    void touch(@Param("tokenId") String tokenId, @Param("now") Instant now);

    @Modifying
    @Query("delete from UserSession s where s.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
