package com.agency.crm.inventory.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.inventory.dto.InventoryDtos.CategoryRequest;
import com.agency.crm.inventory.dto.InventoryDtos.ManufacturerRequest;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineListItem;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineRequest;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineResponse;
import com.agency.crm.inventory.dto.InventoryDtos.SaltRequest;
import com.agency.crm.inventory.dto.InventoryDtos.SaltResponse;
import com.agency.crm.inventory.entity.Manufacturer;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.entity.MedicineCategory;
import com.agency.crm.inventory.entity.MedicineSalt;
import com.agency.crm.inventory.entity.Salt;
import com.agency.crm.inventory.entity.StockSummaryView;
import com.agency.crm.inventory.repository.ManufacturerRepository;
import com.agency.crm.inventory.repository.MedicineCategoryRepository;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.inventory.repository.MedicineSaltRepository;
import com.agency.crm.inventory.repository.SaltRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Medicine master, categories, manufacturers, salts and generic alternatives. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class MedicineService {

    private final MedicineRepository medicineRepository;
    private final MedicineCategoryRepository categoryRepository;
    private final ManufacturerRepository manufacturerRepository;
    private final SaltRepository saltRepository;
    private final MedicineSaltRepository medicineSaltRepository;
    private final StockService stockService;
    private final AuditService auditService;

    // ------------------------------------------------------------ queries

    public Page<MedicineListItem> search(String query, Long categoryId, Long manufacturerId,
                                         Medicine.ScheduleType scheduleType, Boolean active,
                                         Pageable pageable) {
        Specification<Medicine> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("brandName")), like),
                        builder.like(builder.lower(root.get("genericName")), like),
                        builder.like(builder.lower(root.get("sku")), like),
                        builder.like(builder.lower(root.get("composition")), like)));
            }
            if (categoryId != null) {
                predicates.add(builder.equal(root.get("categoryId"), categoryId));
            }
            if (manufacturerId != null) {
                predicates.add(builder.equal(root.get("manufacturerId"), manufacturerId));
            }
            if (scheduleType != null) {
                predicates.add(builder.equal(root.get("scheduleType"), scheduleType));
            }
            if (active != null) {
                predicates.add(builder.equal(root.get("active"), active));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return medicineRepository.findAll(specification, pageable).map(this::toListItem);
    }

    public List<MedicineListItem> quickSearch(String term, int limit) {
        if (term == null || term.trim().length() < 2) {
            return List.of();
        }
        return medicineRepository.quickSearch(term.trim(), PageRequest.of(0, Math.min(limit, 50)))
                .stream()
                .map(this::toListItem)
                .toList();
    }

    public Medicine getEntity(Long id) {
        return medicineRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Medicine", id));
    }

    public MedicineResponse get(Long id) {
        return toResponse(getEntity(id));
    }

    /** Same-salt alternatives (blueprint module 13). */
    public List<MedicineListItem> alternatives(Long medicineId) {
        getEntity(medicineId);
        List<Long> saltIds = medicineSaltRepository.findSaltIds(medicineId);
        if (saltIds.isEmpty()) {
            return List.of();
        }
        return medicineRepository.findBySalts(medicineId, saltIds).stream()
                .map(this::toListItem)
                .toList();
    }

    // -------------------------------------------------------------- writes

    @Transactional
    public MedicineResponse create(MedicineRequest request) {
        String sku = request.sku().trim().toUpperCase();
        if (medicineRepository.existsBySkuAndDeletedAtIsNull(sku)) {
            throw new DuplicateException("A medicine with SKU " + sku + " already exists");
        }

        Medicine medicine = new Medicine();
        medicine.setSku(sku);
        apply(medicine, request);

        Medicine saved = medicineRepository.save(medicine);
        replaceSalts(saved.getId(), request.saltIds());

        auditService.record("Medicine", saved.getId(), AuditLog.Action.CREATE,
                "Created medicine " + saved.getBrandName() + " (" + saved.getScheduleType() + ")");
        return toResponse(saved);
    }

    @Transactional
    public MedicineResponse update(Long id, MedicineRequest request) {
        Medicine medicine = getEntity(id);
        String sku = request.sku().trim().toUpperCase();
        if (!medicine.getSku().equals(sku) && medicineRepository.existsBySkuAndDeletedAtIsNull(sku)) {
            throw new DuplicateException("Another medicine already uses SKU " + sku);
        }
        medicine.setSku(sku);
        apply(medicine, request);

        Medicine saved = medicineRepository.save(medicine);
        if (request.saltIds() != null) {
            replaceSalts(id, request.saltIds());
        }
        auditService.record("Medicine", id, AuditLog.Action.UPDATE,
                "Updated medicine " + saved.getBrandName());
        return toResponse(saved);
    }

    @Transactional
    public void deactivate(Long id) {
        Medicine medicine = getEntity(id);
        int available = stockService.availableQuantity(id);
        if (available > 0) {
            throw new BusinessRuleException("STOCK_PRESENT",
                    available + " unit(s) are still in stock. Clear or adjust the stock first.");
        }
        medicine.setActive(false);
        medicineRepository.save(medicine);
        auditService.record("Medicine", id, AuditLog.Action.UPDATE,
                "Deactivated medicine " + medicine.getBrandName());
    }

    private void apply(Medicine medicine, MedicineRequest request) {
        Medicine.ScheduleType scheduleType = parseSchedule(request.scheduleType());

        medicine.setBrandName(request.brandName().trim());
        medicine.setGenericName(blankToNull(request.genericName()));
        medicine.setCategoryId(request.categoryId());
        medicine.setManufacturerId(request.manufacturerId());
        medicine.setComposition(blankToNull(request.composition()));
        medicine.setStrength(blankToNull(request.strength()));
        medicine.setForm(parseForm(request.form()));
        medicine.setPackSize(blankToNull(request.packSize()));
        medicine.setUnitsPerPack(Math.max(1, request.unitsPerPack()));
        medicine.setMrp(orZero(request.mrp()));
        medicine.setSalePrice(orZero(request.salePrice()).signum() == 0
                ? orZero(request.mrp()) : orZero(request.salePrice()));
        medicine.setGstRate(request.gstRate() == null
                ? java.math.BigDecimal.valueOf(12) : request.gstRate());
        medicine.setHsnCode(blankToNull(request.hsnCode()));
        medicine.setScheduleType(scheduleType);
        // A scheduled drug always requires a prescription, whatever the form says.
        medicine.setPrescriptionRequired(request.prescriptionRequired()
                || scheduleType == Medicine.ScheduleType.SCHEDULE_H
                || scheduleType == Medicine.ScheduleType.SCHEDULE_H1
                || scheduleType == Medicine.ScheduleType.SCHEDULE_X
                || scheduleType == Medicine.ScheduleType.NARCOTIC);
        medicine.setColdChain(request.coldChain());
        medicine.setHabitForming(request.habitForming());
        medicine.setStorageInstructions(blankToNull(request.storageInstructions()));
        medicine.setSideEffects(request.sideEffects());
        medicine.setContraindications(request.contraindications());
        medicine.setLowStockThreshold(Math.max(0, request.lowStockThreshold()));
        medicine.setReorderQuantity(Math.max(0, request.reorderQuantity()));
        medicine.setActive(request.active());
    }

    private void replaceSalts(Long medicineId, List<Long> saltIds) {
        if (saltIds == null) {
            return;
        }
        medicineSaltRepository.deleteByMedicineId(medicineId);
        if (saltIds.isEmpty()) {
            return;
        }
        List<MedicineSalt> links = saltIds.stream()
                .distinct()
                .filter(saltId -> saltRepository.findByIdAndDeletedAtIsNull(saltId).isPresent())
                .map(saltId -> MedicineSalt.of(medicineId, saltId, null))
                .toList();
        medicineSaltRepository.saveAll(links);
    }

    // ---------------------------------------------------------- reference

    public List<MedicineCategory> categories() {
        return categoryRepository.findByDeletedAtIsNullOrderByNameAsc();
    }

    @Transactional
    public MedicineCategory createCategory(CategoryRequest request) {
        if (categoryRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A category named " + request.name() + " already exists");
        }
        MedicineCategory category = new MedicineCategory();
        category.setName(request.name().trim());
        category.setParentId(request.parentId());
        category.setDescription(request.description());
        category.setActive(request.active());
        return categoryRepository.save(category);
    }

    public List<Manufacturer> manufacturers() {
        return manufacturerRepository.findByDeletedAtIsNullOrderByNameAsc();
    }

    @Transactional
    public Manufacturer createManufacturer(ManufacturerRequest request) {
        if (manufacturerRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A manufacturer named " + request.name() + " already exists");
        }
        Manufacturer manufacturer = new Manufacturer();
        manufacturer.setName(request.name().trim());
        manufacturer.setCode(request.code());
        manufacturer.setAddress(request.address());
        manufacturer.setCity(request.city());
        manufacturer.setState(request.state());
        manufacturer.setPhone(request.phone());
        manufacturer.setEmail(request.email());
        manufacturer.setLicenseNo(request.licenseNo());
        manufacturer.setActive(request.active());
        return manufacturerRepository.save(manufacturer);
    }

    public List<SaltResponse> salts() {
        return saltRepository.findByDeletedAtIsNullOrderByNameAsc().stream()
                .map(salt -> new SaltResponse(salt.getId(), salt.getName(),
                        salt.getTherapeuticClass(), null))
                .toList();
    }

    @Transactional
    public SaltResponse createSalt(SaltRequest request) {
        saltRepository.findByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())
                .ifPresent(existing -> {
                    throw new DuplicateException("A salt named " + request.name() + " already exists");
                });
        Salt salt = new Salt();
        salt.setName(request.name().trim());
        salt.setTherapeuticClass(request.therapeuticClass());
        salt.setDescription(request.description());
        salt.setActive(request.active());
        Salt saved = saltRepository.save(salt);
        return new SaltResponse(saved.getId(), saved.getName(), saved.getTherapeuticClass(), null);
    }

    /** Salt ids of a medicine, used for the allergy conflict check. */
    public List<Long> saltIdsOf(Long medicineId) {
        return medicineSaltRepository.findSaltIds(medicineId);
    }

    // ------------------------------------------------------------ mapping

    private MedicineListItem toListItem(Medicine medicine) {
        Optional<StockSummaryView> summary = stockService.summaryOf(medicine.getId());
        return new MedicineListItem(medicine.getId(), medicine.getSku(), medicine.getBrandName(),
                medicine.getGenericName(), medicine.getStrength(), medicine.getForm().name(),
                medicine.getScheduleType().name(), medicine.getMrp(), medicine.getGstRate(),
                medicine.requiresPrescription(),
                summary.map(view -> view.getTotalAvailable() == null ? 0 : view.getTotalAvailable())
                        .orElse(0),
                summary.map(StockSummaryView::getStockStatus).orElse("OUT_OF_STOCK"),
                medicine.isActive());
    }

    public MedicineResponse toResponse(Medicine medicine) {
        String categoryName = medicine.getCategoryId() == null ? null
                : categoryRepository.findByIdAndDeletedAtIsNull(medicine.getCategoryId())
                        .map(MedicineCategory::getName).orElse(null);
        String manufacturerName = medicine.getManufacturerId() == null ? null
                : manufacturerRepository.findByIdAndDeletedAtIsNull(medicine.getManufacturerId())
                        .map(Manufacturer::getName).orElse(null);

        List<SaltResponse> salts = medicineSaltRepository
                .findByMedicineIdAndDeletedAtIsNull(medicine.getId()).stream()
                .map(link -> saltRepository.findByIdAndDeletedAtIsNull(link.getSaltId())
                        .map(salt -> new SaltResponse(salt.getId(), salt.getName(),
                                salt.getTherapeuticClass(), link.getStrength()))
                        .orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();

        Optional<StockSummaryView> summary = stockService.summaryOf(medicine.getId());

        return new MedicineResponse(medicine.getId(), medicine.getSku(), medicine.getBrandName(),
                medicine.getGenericName(), medicine.getCategoryId(), categoryName,
                medicine.getManufacturerId(), manufacturerName, medicine.getComposition(),
                medicine.getStrength(), medicine.getForm().name(), medicine.getPackSize(),
                medicine.getUnitsPerPack(), medicine.getMrp(), medicine.getSalePrice(),
                medicine.getGstRate(), medicine.getHsnCode(), medicine.getScheduleType().name(),
                medicine.requiresPrescription(), medicine.isColdChain(), medicine.isHabitForming(),
                medicine.getStorageInstructions(), medicine.getLowStockThreshold(),
                medicine.getReorderQuantity(), salts,
                summary.map(view -> view.getTotalAvailable() == null ? 0 : view.getTotalAvailable())
                        .orElse(0),
                summary.map(StockSummaryView::getStockStatus).orElse("OUT_OF_STOCK"),
                medicine.isActive());
    }

    private Medicine.Form parseForm(String raw) {
        try {
            return Medicine.Form.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_FORM", "Unsupported medicine form: " + raw);
        }
    }

    private Medicine.ScheduleType parseSchedule(String raw) {
        try {
            return Medicine.ScheduleType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_SCHEDULE",
                    "Schedule type must be OTC, SCHEDULE_H, SCHEDULE_H1, SCHEDULE_X, SCHEDULE_G, "
                            + "NARCOTIC, AYURVEDIC or DEVICE");
        }
    }

    private java.math.BigDecimal orZero(java.math.BigDecimal value) {
        return value == null ? java.math.BigDecimal.ZERO : value;
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }
}
