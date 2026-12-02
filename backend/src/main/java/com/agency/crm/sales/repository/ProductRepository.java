package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByIdAndDeletedAtIsNull(Long id);

    boolean existsBySkuAndDeletedAtIsNull(String sku);

    @Query("""
           select p from Product p
           where p.deletedAt is null
             and (:term is null or lower(p.name) like lower(concat('%', :term, '%'))
                  or lower(p.sku) like lower(concat('%', :term, '%')))
             and (:activeOnly = false or p.active = true)
           order by p.name
           """)
    Page<Product> search(@Param("term") String term,
                         @Param("activeOnly") boolean activeOnly,
                         Pageable pageable);
}
