package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.Salt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SaltRepository extends JpaRepository<Salt, Long> {

    Optional<Salt> findByIdAndDeletedAtIsNull(Long id);

    Optional<Salt> findByNameIgnoreCaseAndDeletedAtIsNull(String name);

    List<Salt> findByDeletedAtIsNullOrderByNameAsc();

    List<Salt> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();
}
