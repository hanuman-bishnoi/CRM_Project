package com.agency.crm.organization.repository;

import com.agency.crm.organization.entity.TeamMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TeamMemberRepository extends JpaRepository<TeamMember, Long> {

    List<TeamMember> findByTeamIdAndLeftOnIsNullAndDeletedAtIsNull(Long teamId);

    List<TeamMember> findByUserIdAndLeftOnIsNullAndDeletedAtIsNull(Long userId);

    Optional<TeamMember> findByTeamIdAndUserIdAndLeftOnIsNullAndDeletedAtIsNull(Long teamId, Long userId);

    @Query("""
           select m.userId from TeamMember m
           where m.teamId = :teamId and m.leftOn is null and m.deletedAt is null
           order by m.userId
           """)
    List<Long> findActiveMemberIds(@Param("teamId") Long teamId);

    long countByTeamIdAndLeftOnIsNullAndDeletedAtIsNull(Long teamId);
}
