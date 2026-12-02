package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long>,
        JpaSpecificationExecutor<Customer> {

    Optional<Customer> findByIdAndDeletedAtIsNull(Long id);

    Optional<Customer> findByPhoneAndDeletedAtIsNull(String phone);

    Optional<Customer> findByLeadIdAndDeletedAtIsNull(Long leadId);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    List<Customer> findByOwnerIdAndDeletedAtIsNull(Long ownerId);

    long countByActiveTrueAndDeletedAtIsNull();
}
