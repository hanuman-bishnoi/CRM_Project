package com.agency.crm.order.repository;

import com.agency.crm.order.entity.Coupon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    Optional<Coupon> findByIdAndDeletedAtIsNull(Long id);

    Optional<Coupon> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);

    List<Coupon> findByDeletedAtIsNullOrderByValidTillDesc();

    List<Coupon> findByActiveTrueAndDeletedAtIsNull();

    @Query("""
           select c from Coupon c
           where c.deletedAt is null and c.active = true
             and c.validFrom <= :date and c.validTill >= :date
           order by c.validTill
           """)
    List<Coupon> findUsableOn(@Param("date") LocalDate date);

    boolean existsByCodeIgnoreCaseAndDeletedAtIsNull(String code);
}
