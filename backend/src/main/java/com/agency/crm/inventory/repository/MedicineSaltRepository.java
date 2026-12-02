package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.MedicineSalt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MedicineSaltRepository extends JpaRepository<MedicineSalt, Long> {

    List<MedicineSalt> findByMedicineIdAndDeletedAtIsNull(Long medicineId);

    @Query("select ms.saltId from MedicineSalt ms where ms.medicineId = :medicineId and ms.deletedAt is null")
    List<Long> findSaltIds(@Param("medicineId") Long medicineId);

    @Modifying
    @Query("delete from MedicineSalt ms where ms.medicineId = :medicineId")
    void deleteByMedicineId(@Param("medicineId") Long medicineId);

    long countBySaltIdAndDeletedAtIsNull(Long saltId);
}
