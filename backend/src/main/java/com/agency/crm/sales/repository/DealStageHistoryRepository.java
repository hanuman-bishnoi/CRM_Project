package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.DealStageHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DealStageHistoryRepository extends JpaRepository<DealStageHistory, Long> {

    List<DealStageHistory> findByDealIdAndDeletedAtIsNullOrderByChangedAtDesc(Long dealId);

    Optional<DealStageHistory> findFirstByDealIdAndDeletedAtIsNullOrderByChangedAtDesc(Long dealId);
}
