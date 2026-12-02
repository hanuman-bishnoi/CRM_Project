package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    @Query("select u from User u where lower(u.email) = lower(:identifier) and u.deletedAt is null")
    Optional<User> findByEmail(@Param("identifier") String identifier);

    @Query("select u from User u where u.phone = :identifier and u.deletedAt is null")
    Optional<User> findByPhone(@Param("identifier") String identifier);

    /** Login accepts email or phone (blueprint module 1). */
    @Query("""
           select u from User u
           where (lower(u.email) = lower(:identifier) or u.phone = :identifier)
             and u.deletedAt is null
           """)
    Optional<User> findByEmailOrPhone(@Param("identifier") String identifier);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select u from User u
           where (lower(u.email) = lower(:identifier) or u.phone = :identifier)
             and u.deletedAt is null
           """)
    Optional<User> findByEmailOrPhoneForLogin(@Param("identifier") String identifier);

    Optional<User> findByIdAndDeletedAtIsNull(Long id);

    boolean existsByEmailIgnoreCaseAndDeletedAtIsNull(String email);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    @Query("select u from User u where u.id <> :excludeId and lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<User> findOtherByEmail(@Param("excludeId") Long excludeId, @Param("email") String email);

    @Query("select u from User u where u.id <> :excludeId and u.phone = :phone and u.deletedAt is null")
    Optional<User> findOtherByPhone(@Param("excludeId") Long excludeId, @Param("phone") String phone);

    List<User> findByRoleIdAndDeletedAtIsNull(Long roleId);

    List<User> findByTeamIdAndStatusAndDeletedAtIsNull(Long teamId, User.Status status);

    List<User> findByBranchIdAndDeletedAtIsNull(Long branchId);

    List<User> findByReportingToAndDeletedAtIsNull(Long managerId);

    Page<User> findByDeletedAtIsNull(Pageable pageable);

    long countByRoleIdAndDeletedAtIsNull(Long roleId);

    long countByStatusAndDeletedAtIsNull(User.Status status);

    /** Ids a team leader may see: their own team members. */
    @Query("select u.id from User u where u.teamId = :teamId and u.deletedAt is null")
    List<Long> findIdsByTeam(@Param("teamId") Long teamId);

    @Query("select u.id from User u where u.branchId = :branchId and u.deletedAt is null")
    List<Long> findIdsByBranch(@Param("branchId") Long branchId);

    @Query("select u.id from User u where u.deletedAt is null")
    List<Long> findAllActiveIds();

    @Modifying
    @Query("update User u set u.failedAttempts = 0, u.lockedUntil = null, u.lastLoginAt = :now where u.id = :id")
    void markSuccessfulLogin(@Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query("update User u set u.failedAttempts = u.failedAttempts + 1 where u.id = :id")
    void incrementFailedAttempts(@Param("id") Long id);

    @Modifying
    @Query("update User u set u.lockedUntil = :until, u.failedAttempts = 0 where u.id = :id")
    void lockUntil(@Param("id") Long id, @Param("until") Instant until);

    @Query("""
           select u from User u
           where u.deletedAt is null and u.status = :status
             and u.roleId in (select r.id from Role r where r.code in :roleCodes and r.deletedAt is null)
           """)
    List<User> findByStatusAndRoleCodes(@Param("status") User.Status status,
                                        @Param("roleCodes") List<String> roleCodes);

    default List<User> findActiveByRoleCodes(List<String> roleCodes) {
        return findByStatusAndRoleCodes(User.Status.ACTIVE, roleCodes);
    }
}
