package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByCodeAndDeletedAtIsNull(String code);

    Optional<Role> findByIdAndDeletedAtIsNull(Long id);

    List<Role> findByDeletedAtIsNullOrderByRankOrderAscNameAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
