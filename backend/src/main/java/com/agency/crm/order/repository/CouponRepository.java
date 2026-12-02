package com.agency.crm.order.repository;

import com.agency.crm.order.entity.Coupon;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    Optional<Coupon> findByIdAndDeletedAtIsNull(Long id);

    Optional<Coupon> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);
    Page<Coupon> findByDeletedAtIsNull(Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Coupon c where upper(c.code) = upper(:code) and c.deletedAt is null")
    Optional<Coupon> findForRedemption(@Param("code") String code);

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
