package com.agency.crm.sales.service;

import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.sales.dto.SalesDtos.ProductRequest;
import com.agency.crm.sales.dto.SalesDtos.ProductResponse;
import com.agency.crm.sales.entity.Product;
import com.agency.crm.sales.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** Product and service catalog for quotations. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;

    public Page<ProductResponse> search(String term, boolean activeOnly, Pageable pageable) {
        return productRepository.search(term == null || term.isBlank() ? null : term.trim(),
                activeOnly, pageable).map(this::toResponse);
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        String sku = request.sku().trim().toUpperCase();
        if (productRepository.existsBySkuAndDeletedAtIsNull(sku)) {
            throw new DuplicateException("A product with SKU " + sku + " already exists");
        }
        Product product = new Product();
        product.setSku(sku);
        apply(product, request);
        return toResponse(productRepository.save(product));
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Product", id));
        apply(product, request);
        return toResponse(productRepository.save(product));
    }

    @Transactional
    public void delete(Long id) {
        Product product = productRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Product", id));
        product.softDelete();
        product.setActive(false);
        productRepository.save(product);
    }

    private void apply(Product product, ProductRequest request) {
        product.setName(request.name().trim());
        product.setProductType(request.productType() == null || request.productType().isBlank()
                ? Product.ProductType.SERVICE
                : Product.ProductType.valueOf(request.productType().trim().toUpperCase()));
        product.setDescription(request.description());
        product.setUnit(request.unit() == null || request.unit().isBlank() ? "NOS" : request.unit());
        product.setPrice(request.price());
        product.setGstRate(request.gstRate() == null ? BigDecimal.ZERO : request.gstRate());
        product.setHsnSac(request.hsnSac());
        product.setActive(request.active());
    }

    private ProductResponse toResponse(Product product) {
        return new ProductResponse(product.getId(), product.getSku(), product.getName(),
                product.getProductType().name(), product.getDescription(), product.getUnit(),
                product.getPrice(), product.getGstRate(), product.getHsnSac(), product.isActive());
    }
}
