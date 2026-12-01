package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.LeaveBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {

    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeIdAndYearAndDeletedAtIsNull(
            Long employeeId, Long leaveTypeId, int year);

    /**
     * Row lock while applying or approving leave, so two requests cannot both
     * consume the last available day.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select b from LeaveBalance b
           where b.employeeId = :employeeId and b.leaveTypeId = :leaveTypeId
             and b.year = :year and b.deletedAt is null
           """)
    Optional<LeaveBalance> findForUpdate(@Param("employeeId") Long employeeId,
                                         @Param("leaveTypeId") Long leaveTypeId,
                                         @Param("year") int year);

    List<LeaveBalance> findByEmployeeIdAndYearAndDeletedAtIsNull(Long employeeId, int year);

    List<LeaveBalance> findByYearAndDeletedAtIsNull(int year);
}
