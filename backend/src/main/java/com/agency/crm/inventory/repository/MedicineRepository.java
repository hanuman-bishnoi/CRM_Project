package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.Medicine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MedicineRepository extends JpaRepository<Medicine, Long>,
        JpaSpecificationExecutor<Medicine> {

    Optional<Medicine> findByIdAndDeletedAtIsNull(Long id);

    Optional<Medicine> findBySkuAndDeletedAtIsNull(String sku);

    boolean existsBySkuAndDeletedAtIsNull(String sku);

    Page<Medicine> findByDeletedAtIsNull(Pageable pageable);

    List<Medicine> findByScheduleTypeAndDeletedAtIsNull(Medicine.ScheduleType scheduleType);

    /** Generic alternatives: another medicine sharing the same salt set. */
    @Query("""
           select m from Medicine m
           where m.deletedAt is null and m.active = true and m.id <> :medicineId
             and m.id in (select ms.medicineId from MedicineSalt ms
                          where ms.deletedAt is null and ms.saltId in :saltIds)
           """)
    List<Medicine> findBySalts(@Param("medicineId") Long medicineId,
                               @Param("saltIds") List<Long> saltIds);

    @Query("""
           select m from Medicine m
           where m.deletedAt is null and m.active = true
             and (lower(m.brandName) like lower(concat('%', :term, '%'))
                  or lower(m.genericName) like lower(concat('%', :term, '%'))
                  or lower(m.sku) like lower(concat('%', :term, '%')))
           order by m.brandName
           """)
    List<Medicine> quickSearch(@Param("term") String term, Pageable pageable);

    long countByActiveTrueAndDeletedAtIsNull();
}
