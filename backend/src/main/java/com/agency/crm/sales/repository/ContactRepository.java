package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Contact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, Long> {

    Optional<Contact> findByIdAndDeletedAtIsNull(Long id);

    List<Contact> findByCustomerIdAndDeletedAtIsNullOrderByPrimaryContactDescNameAsc(Long customerId);

    @Modifying
    @Query("update Contact c set c.primaryContact = false where c.customerId = :customerId")
    void clearPrimary(@Param("customerId") Long customerId);
}
