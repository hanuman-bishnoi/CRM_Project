package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.LeaveRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    Optional<LeaveRequest> findByIdAndDeletedAtIsNull(Long id);

    Page<LeaveRequest> findByEmployeeIdAndDeletedAtIsNullOrderByFromDateDesc(
            Long employeeId, Pageable pageable);

    Page<LeaveRequest> findByStatusAndDeletedAtIsNullOrderByFromDateAsc(
            LeaveRequest.Status status, Pageable pageable);

    /** Overlap check: no two live requests on the same dates for one employee. */
    @Query("""
           select r from LeaveRequest r
           where r.deletedAt is null and r.employeeId = :employeeId
             and r.status in :statuses
             and r.fromDate <= :toDate and r.toDate >= :fromDate
           """)
    List<LeaveRequest> findOverlapping(@Param("employeeId") Long employeeId,
                                       @Param("fromDate") LocalDate fromDate,
                                       @Param("toDate") LocalDate toDate,
                                       @Param("statuses") List<LeaveRequest.Status> statuses);

    @Query("""
           select r from LeaveRequest r
           where r.deletedAt is null
             and (:employeeIds is null or r.employeeId in :employeeIds)
             and (:status is null or r.status = :status)
             and r.fromDate <= :toDate and r.toDate >= :fromDate
           order by r.fromDate asc
           """)
    Page<LeaveRequest> search(@Param("employeeIds") List<Long> employeeIds,
                              @Param("status") LeaveRequest.Status status,
                              @Param("fromDate") LocalDate fromDate,
                              @Param("toDate") LocalDate toDate,
                              Pageable pageable);

    /** Approved leave covering a date, used by attendance and payroll. */
    @Query("""
           select r from LeaveRequest r
           where r.deletedAt is null and r.employeeId = :employeeId
             and r.status = :approved
             and r.fromDate <= :date and r.toDate >= :date
           """)
    List<LeaveRequest> findApprovedOn(@Param("employeeId") Long employeeId,
                                      @Param("date") LocalDate date,
                                      @Param("approved") LeaveRequest.Status approved);

    default List<LeaveRequest> findApprovedOn(Long employeeId, LocalDate date) {
        return findApprovedOn(employeeId, date, LeaveRequest.Status.APPROVED);
    }

    @Query("""
           select r from LeaveRequest r
           where r.deletedAt is null and r.employeeId = :employeeId and r.status = :approved
             and r.fromDate <= :to and r.toDate >= :from
           """)
    List<LeaveRequest> findApprovedBetween(@Param("employeeId") Long employeeId,
                                           @Param("from") LocalDate from,
                                           @Param("to") LocalDate to,
                                           @Param("approved") LeaveRequest.Status approved);

    default List<LeaveRequest> findApprovedBetween(Long employeeId, LocalDate from, LocalDate to) {
        return findApprovedBetween(employeeId, from, to, LeaveRequest.Status.APPROVED);
    }

    long countByStatusAndDeletedAtIsNull(LeaveRequest.Status status);

    @Query("""
           select count(r) from LeaveRequest r
           where r.deletedAt is null and r.status = :status
             and (:employeeIds is null or r.employeeId in :employeeIds)
           """)
    long countByStatusForEmployees(@Param("status") LeaveRequest.Status status,
                                   @Param("employeeIds") List<Long> employeeIds);
}
