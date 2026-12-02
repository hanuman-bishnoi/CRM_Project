package com.agency.crm.workplace.service;

import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AssetService {
    private static final String ASSET = """
            select id, asset_tag, name, category_id, brand, model, serial_no, imei_no, sim_number,
                   specifications, purchase_date, purchase_cost, vendor_name, invoice_no, warranty_till,
                   amc_till, branch_id, current_holder_employee_id, status, asset_condition, notes
            from assets where tenant_id = :tenant and deleted_at is null
            """;
    private static final String ASSIGNMENT = """
            select id, asset_id, employee_id, assigned_on, assigned_by, accessories, condition_on_assign,
                   acknowledged_at, acknowledgement_note, expected_return_on, returned_on, return_condition,
                   return_received_by, return_notes, recovery_amount
            from asset_assignments where tenant_id = :tenant and deleted_at is null
            """;

    private final JdbcClient jdbc;
    private final BranchRepository branches;
    private final EmployeeRepository employees;
    private final TenantService tenants;
    private final DataScopeResolver scopes;
    private final AuditService audit;

    public List<Category> categories() {
        return sql("select id, name, code, requires_serial, requires_imei, is_active as active"
                + " from asset_categories where tenant_id = :tenant and deleted_at is null order by name")
                .query(Category.class).list();
    }

    @Transactional
    public Category saveCategory(Long id, CategoryRequest request) {
        assertAllScope();
        String columns = " returning id, name, code, requires_serial, requires_imei, is_active as active";
        String statement = id == null ? """
                insert into asset_categories (tenant_id, name, code, requires_serial, requires_imei, is_active, created_by)
                values (:tenant, :name, :code, :serial, :imei, :active, :caller)
                """ : """
                update asset_categories set name = :name, code = :code, requires_serial = :serial, requires_imei = :imei,
                      is_active = :active, updated_by = :caller, updated_at = now(), version = version + 1
                where tenant_id = :tenant and id = :id and deleted_at is null
                """;
        return sql(statement + columns).param("id", id, Types.BIGINT)
                .param("name", request.name().strip()).param("code", request.code())
                .param("serial", request.requiresSerial()).param("imei", request.requiresImei())
                .param("active", request.active()).param("caller", SecurityUtils.requireUserId())
                .query(Category.class).optional().orElseThrow(() -> new NotFoundException("Asset category", id));
    }

    public List<Asset> list(int page, int size) {
        List<Long> owners = scopes.visibleUserIds().orElse(List.of());
        String filter = SecurityUtils.requireUser().getDataScope() == DataScope.ALL ? "" : """
                and current_holder_employee_id in (select id from employees where tenant_id = :tenant
                    and deleted_at is null and user_id in (:owners))
                """;
        Long branch = scopes.restrictedBranchId();
        if (branch != null) {
            filter = " and branch_id = :branch";
        }
        return sql(ASSET + filter + " order by id desc limit :size offset :offset")
                .param("owners", owners).param("branch", branch, Types.BIGINT)
                .param("size", size).param("offset", (long) page * size).query(Asset.class).list();
    }

    public Asset get(Long id) {
        return require(id, false);
    }

    public List<Asset> forEmployee(Long employeeId) {
        var employee = employees.findByIdAndDeletedAtIsNull(employeeId)
                .orElseThrow(() -> new NotFoundException("Employee", employeeId));
        var caller = SecurityUtils.requireUser();
        if (caller.getDataScope() != DataScope.ALL) {
            boolean ownBranch = caller.getDataScope() == DataScope.BRANCH && caller.getBranchId() != null
                    && caller.getBranchId().equals(employee.getBranchId());
            if (!ownBranch && (employee.getUserId() == null || !scopes.canAccessOwner(employee.getUserId()))) {
                throw new AccessDeniedDataScopeException();
            }
        }
        return assetsHeldBy(employeeId);
    }

    public List<Asset> mine() {
        return employees.findByUserIdAndDeletedAtIsNull(SecurityUtils.requireUserId())
                .map(employee -> assetsHeldBy(employee.getId())).orElseGet(List::of);
    }

    private List<Asset> assetsHeldBy(Long employeeId) {
        return sql(ASSET + " and current_holder_employee_id = :employee and status = 'ASSIGNED' order by id")
                .param("employee", employeeId).query(Asset.class).list();
    }

    @Transactional
    public Asset save(Long id, AssetRequest request) {
        assertAllScope();
        Asset current = id == null ? null : require(id, true);
        if (current != null && Status.ASSIGNED.equals(current.status())
                && (request.status() != null && request.status() != Status.ASSIGNED
                    || !java.util.Objects.equals(current.branchId(), request.branchId()))) {
            throw new BusinessRuleException("ASSET_ASSIGNED", "Return the asset before changing its status or branch");
        }
        if (request.status() == Status.ASSIGNED && (current == null || current.status() != Status.ASSIGNED)) {
            throw new BusinessRuleException("ASSET_ASSIGNMENT_REQUIRED", "Use the assignment endpoint to assign an asset");
        }
        Category category = sql("""
                select id, name, code, requires_serial, requires_imei, is_active as active
                from asset_categories where tenant_id = :tenant and id = :id and deleted_at is null
                """).param("id", request.categoryId()).query(Category.class).optional()
                .orElseThrow(() -> new NotFoundException("Asset category", request.categoryId()));
        if (category.requiresSerial() && (request.serialNo() == null || request.serialNo().isBlank())
                || category.requiresImei() && (request.imeiNo() == null || request.imeiNo().isBlank())) {
            throw new BusinessRuleException("ASSET_IDENTIFIER_REQUIRED", "Enter the identifiers required by the asset category");
        }
        if (request.branchId() != null && branches.findByIdAndDeletedAtIsNull(request.branchId()).isEmpty()) {
            throw new NotFoundException("Branch", request.branchId());
        }
        Status status = request.status() != null ? request.status() : current == null ? Status.AVAILABLE : current.status();
        String statement = id == null ? """
                insert into assets (tenant_id, asset_tag, name, category_id, brand, model, serial_no, imei_no, sim_number,
                    specifications, purchase_date, purchase_cost, vendor_name, invoice_no, warranty_till,
                    amc_till, branch_id, status, asset_condition, notes, created_by)
                values (:tenant, :tag, :name, :category, :brand, :model, :serial, :imei, :sim, :specs,
                    :purchaseDate, :cost, :vendor, :invoice, :warranty, :amc, :branch, :status, :condition, :notes, :user)
                """ : """
                update assets set asset_tag = :tag, name = :name, category_id = :category, brand = :brand,
                    model = :model, serial_no = :serial, imei_no = :imei, sim_number = :sim, specifications = :specs,
                    purchase_date = :purchaseDate, purchase_cost = :cost, vendor_name = :vendor, invoice_no = :invoice,
                    warranty_till = :warranty, amc_till = :amc, branch_id = :branch, status = :status,
                    asset_condition = :condition, notes = :notes, updated_by = :user, updated_at = now(), version = version + 1
                where tenant_id = :tenant and id = :id and deleted_at is null
                """;
        long assetId = sql(statement + " returning id").param("id", id, Types.BIGINT)
                .param("tag", request.assetTag().strip()).param("name", request.name().strip())
                .param("category", request.categoryId()).param("brand", request.brand()).param("model", request.model())
                .param("serial", request.serialNo()).param("imei", request.imeiNo()).param("sim", request.simNumber())
                .param("specs", request.specifications()).param("purchaseDate", request.purchaseDate(), Types.DATE)
                .param("cost", request.purchaseCost(), Types.NUMERIC).param("vendor", request.vendorName())
                .param("invoice", request.invoiceNo()).param("warranty", request.warrantyTill(), Types.DATE)
                .param("amc", request.amcTill(), Types.DATE).param("branch", request.branchId(), Types.BIGINT)
                .param("status", status.name()).param("condition", (request.assetCondition() == null
                        ? current == null ? Condition.GOOD : current.assetCondition() : request.assetCondition()).name())
                .param("notes", request.notes()).param("user", SecurityUtils.requireUserId()).query(Long.class).single();
        audit.record("Asset", assetId, id == null ? AuditLog.Action.CREATE : AuditLog.Action.UPDATE, "Saved asset register record");
        return require(assetId, false);
    }

    @Transactional
    public Assignment assign(Long id, AssignRequest request) {
        assertAllScope();
        Asset asset = require(id, true);
        if (asset.status() != Status.AVAILABLE) {
            throw new BusinessRuleException("ASSET_UNAVAILABLE", "Only available assets can be assigned");
        }
        var employee = employees.findByIdAndDeletedAtIsNull(request.employeeId())
                .orElseThrow(() -> new NotFoundException("Employee", request.employeeId()));
        if (asset.branchId() != null && !asset.branchId().equals(employee.getBranchId())) {
            throw new BusinessRuleException("ASSET_BRANCH_MISMATCH", "The employee is in a different branch");
        }
        LocalDate day = today();
        if (request.expectedReturnOn() != null && request.expectedReturnOn().isBefore(day)) {
            throw new BusinessRuleException("ASSET_RETURN_DATE", "Expected return must be today or later");
        }
        long assignmentId = sql("""
                insert into asset_assignments (tenant_id, asset_id, employee_id, assigned_on, assigned_by,
                    accessories, condition_on_assign, expected_return_on, created_by)
                values (:tenant, :asset, :employee, :day, :user, :accessories, :condition, :expected, :user)
                returning id
                """).param("asset", id).param("employee", request.employeeId()).param("day", day)
                .param("user", SecurityUtils.requireUserId()).param("accessories", request.accessories())
                .param("condition", asset.assetCondition().name()).param("expected", request.expectedReturnOn(), Types.DATE)
                .query(Long.class).single();
        setCustody(id, request.employeeId(), Status.ASSIGNED, asset.assetCondition());
        audit.record("Asset", id, AuditLog.Action.UPDATE, "Assigned asset");
        return assignment(assignmentId);
    }

    @Transactional
    public Assignment giveBack(Long id, ReturnRequest request) {
        assertAllScope();
        Asset asset = require(id, true);
        Assignment open = sql(ASSIGNMENT + " and asset_id = :asset and returned_on is null")
                .param("asset", id).query(Assignment.class).optional()
                .orElseThrow(() -> new BusinessRuleException("ASSET_NOT_ASSIGNED", "The asset has no open assignment"));
        sql("""
                update asset_assignments set returned_on = :day, return_condition = :condition,
                    return_received_by = :user, return_notes = :notes, recovery_amount = :recovery,
                    updated_at = now(), updated_by = :user, version = version + 1
                where tenant_id = :tenant and id = :id
                """).param("id", open.id()).param("day", today()).param("condition", request.condition().name())
                .param("user", SecurityUtils.requireUserId()).param("notes", request.notes())
                .param("recovery", request.recoveryAmount() == null ? BigDecimal.ZERO : request.recoveryAmount()).update();
        Status status = switch (request.condition()) {
            case LOST -> Status.LOST;
            case DAMAGED -> Status.UNDER_REPAIR;
            default -> Status.AVAILABLE;
        };
        Condition condition = request.condition() == ReturnCondition.LOST ? asset.assetCondition()
                : Condition.valueOf(request.condition().name());
        setCustody(id, null, status, condition);
        audit.record("Asset", id, AuditLog.Action.UPDATE, "Closed asset assignment");
        return assignment(open.id());
    }

    public List<Assignment> history(Long id) {
        require(id, false);
        long actor = SecurityUtils.requireUserId();
        boolean full = SecurityUtils.requireUser().getDataScope() == DataScope.ALL;
        String filter = full ? "" : " and employee_id in (select id from employees where tenant_id = :tenant and user_id = :actor)";
        return sql(ASSIGNMENT + " and asset_id = :asset" + filter + " order by id desc")
                .param("asset", id).param("actor", actor).query(Assignment.class).list();
    }

    @Transactional
    public Assignment acknowledge(Long id, AcknowledgeRequest request) {
        Assignment entry = assignment(id);
        var employee = employees.findByIdAndDeletedAtIsNull(entry.employeeId())
                .orElseThrow(() -> new NotFoundException("Employee", entry.employeeId()));
        if (!SecurityUtils.requireUserId().equals(employee.getUserId())) {
            throw new AccessDeniedDataScopeException();
        }
        sql("""
                update asset_assignments set acknowledged_at = now(), acknowledgement_note = :note,
                    updated_at = now(), updated_by = :user, version = version + 1
                where tenant_id = :tenant and id = :id and returned_on is null and acknowledged_at is null
                """).param("id", id).param("user", SecurityUtils.requireUserId()).param("note", request.note()).update();
        return assignment(id);
    }

    private void setCustody(Long id, Long employeeId, Status status, Condition condition) {
        sql("""
                update assets set current_holder_employee_id = :employee, status = :status, asset_condition = :condition,
                    updated_at = now(), updated_by = :user, version = version + 1
                where tenant_id = :tenant and id = :id
                """).param("id", id).param("employee", employeeId, Types.BIGINT).param("status", status.name())
                .param("condition", condition.name()).param("user", SecurityUtils.requireUserId()).update();
    }

    private Asset require(Long id, boolean lock) {
        Asset asset = sql(ASSET + " and id = :id" + (lock ? " for update" : ""))
                .param("id", id).query(Asset.class).optional().orElseThrow(() -> new NotFoundException("Asset", id));
        var scope = SecurityUtils.requireUser().getDataScope();
        if (scope == DataScope.ALL) {
            return asset;
        }
        Long branch = scopes.restrictedBranchId();
        if (branch != null && branch.equals(asset.branchId())) {
            return asset;
        }
        if (scope == DataScope.BRANCH && branch != null) {
            throw new AccessDeniedDataScopeException();
        }
        Long holder = asset.currentHolderEmployeeId() == null ? null : employees
                .findByIdAndDeletedAtIsNull(asset.currentHolderEmployeeId()).map(e -> e.getUserId()).orElse(null);
        if (holder == null) {
            throw new AccessDeniedDataScopeException();
        }
        scopes.assertCanAccessOwner(holder);
        return asset;
    }

    private Assignment assignment(Long id) {
        return sql(ASSIGNMENT + " and id = :id").param("id", id)
                .query(Assignment.class).optional().orElseThrow(() -> new NotFoundException("Asset assignment", id));
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of(tenants.getById(TenantContext.require()).getTimezone()));
    }

    private void assertAllScope() {
        if (SecurityUtils.requireUser().getDataScope() != DataScope.ALL) {
            throw new AccessDeniedDataScopeException();
        }
    }

    public enum Status { AVAILABLE, ASSIGNED, UNDER_REPAIR, LOST, RETIRED, SCRAPPED }
    public enum Condition { NEW, GOOD, FAIR, POOR, DAMAGED }
    public enum ReturnCondition { NEW, GOOD, FAIR, POOR, DAMAGED, LOST }

    public record Category(Long id, String name, String code, boolean requiresSerial, boolean requiresImei, boolean active) {}
    public record CategoryRequest(@NotBlank @Size(max = 120) String name, @Size(max = 30) String code,
                                  boolean requiresSerial, boolean requiresImei, boolean active) {}

    public record Asset(Long id, String assetTag, String name, Long categoryId, String brand, String model,
                        String serialNo, String imeiNo, String simNumber, String specifications, LocalDate purchaseDate,
                        BigDecimal purchaseCost, String vendorName, String invoiceNo, LocalDate warrantyTill,
                        LocalDate amcTill, Long branchId, Long currentHolderEmployeeId, Status status,
                        Condition assetCondition, String notes) {}

    public record AssetRequest(@NotBlank @Size(max = 50) String assetTag, @NotBlank @Size(max = 180) String name,
                               @NotNull @Positive Long categoryId, @Size(max = 100) String brand,
                               @Size(max = 120) String model, @Size(max = 120) String serialNo, @Size(max = 30) String imeiNo,
                               @Size(max = 30) String simNumber, @Size(max = 400) String specifications,
                               LocalDate purchaseDate, @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal purchaseCost,
                               @Size(max = 180) String vendorName, @Size(max = 60) String invoiceNo, LocalDate warrantyTill,
                               LocalDate amcTill, @Positive Long branchId, Status status, Condition assetCondition,
                               @Size(max = 400) String notes) {}

    public record Assignment(Long id, Long assetId, Long employeeId, LocalDate assignedOn, Long assignedBy,
            String accessories, String conditionOnAssign, OffsetDateTime acknowledgedAt, String acknowledgementNote,
            LocalDate expectedReturnOn, LocalDate returnedOn, String returnCondition, Long returnReceivedBy,
            String returnNotes, BigDecimal recoveryAmount) {}

    public record AssignRequest(@NotNull @Positive Long employeeId, @Size(max = 400) String accessories,
                                LocalDate expectedReturnOn) {}
    public record ReturnRequest(@NotNull ReturnCondition condition, @Size(max = 400) String notes,
                                @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal recoveryAmount) {}
    public record AcknowledgeRequest(@Size(max = 300) String note) {}
}
