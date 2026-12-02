package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Meeting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MeetingRepository extends JpaRepository<Meeting, Long> {

    Optional<Meeting> findByIdAndDeletedAtIsNull(Long id);

    /** Calendar view (month, week or day) for the visible organisers. */
    @Query("""
           select m from Meeting m
           where m.deletedAt is null and m.startsAt < :to and m.endsAt > :from
             and (:organizerIds is null or m.organizerId in :organizerIds)
           order by m.startsAt asc
           """)
    List<Meeting> findInRange(@Param("from") Instant from, @Param("to") Instant to,
                              @Param("organizerIds") List<Long> organizerIds);

    /** Double-booking check for one organiser. */
    @Query("""
           select count(m) from Meeting m
           where m.deletedAt is null and m.organizerId = :organizerId and m.status = :scheduled
             and m.startsAt < :to and m.endsAt > :from and (:excludeId is null or m.id <> :excludeId)
           """)
    long countOverlapping(@Param("organizerId") Long organizerId, @Param("from") Instant from,
                          @Param("to") Instant to, @Param("excludeId") Long excludeId,
                          @Param("scheduled") Meeting.Status scheduled);
}
