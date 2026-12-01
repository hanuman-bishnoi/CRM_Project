package com.agency.crm.organization.repository;

import com.agency.crm.organization.entity.Team;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeamRepository extends JpaRepository<Team, Long> {

    Optional<Team> findByIdAndDeletedAtIsNull(Long id);

    List<Team> findByDeletedAtIsNullOrderByNameAsc();

    List<Team> findByBranchIdAndDeletedAtIsNullOrderByNameAsc(Long branchId);

    List<Team> findByTeamTypeAndDeletedAtIsNullOrderByNameAsc(Team.TeamType teamType);

    List<Team> findByAutoAssignEnabledTrueAndActiveTrueAndDeletedAtIsNull();

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
