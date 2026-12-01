package com.agency.crm.lead.service;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.lead.dto.LeadDtos.ImportErrorItem;
import com.agency.crm.lead.dto.LeadDtos.ImportMappingRequest;
import com.agency.crm.lead.dto.LeadDtos.ImportPreviewResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportResultResponse;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.entity.LeadAssignment;
import com.agency.crm.lead.entity.LeadImportBatch;
import com.agency.crm.lead.entity.LeadImportError;
import com.agency.crm.lead.entity.LeadStatus;
import com.agency.crm.lead.repository.LeadActivityRepository;
import com.agency.crm.lead.repository.LeadImportBatchRepository;
import com.agency.crm.lead.repository.LeadImportErrorRepository;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.lead.repository.LeadSourceRepository;
import com.agency.crm.lead.repository.LeadStatusRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Four-step Excel/CSV lead import (blueprint screens LD-08 to LD-12):
 * upload and preview, map columns, validate, then import with a downloadable
 * error report for the rows that failed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LeadImportService {

    /** Lead fields an uploaded column can be mapped to. */
    private static final Map<String, String> MAPPABLE_FIELDS = Map.ofEntries(
            Map.entry("name", "Name"),
            Map.entry("phone", "Phone"),
            Map.entry("altPhone", "Alternate phone"),
            Map.entry("email", "Email"),
            Map.entry("city", "City"),
            Map.entry("state", "State"),
            Map.entry("pincode", "PIN code"),
            Map.entry("address", "Address"),
            Map.entry("requirement", "Requirement"),
            Map.entry("budget", "Budget"));

    private static final List<String> TEMPLATE_HEADERS = List.of(
            "Name", "Phone", "Alternate Phone", "Email", "City", "State", "PIN Code",
            "Address", "Requirement", "Budget");

    private final LeadRepository leadRepository;
    private final LeadStatusRepository statusRepository;
    private final LeadSourceRepository sourceRepository;
    private final LeadImportBatchRepository batchRepository;
    private final LeadImportErrorRepository errorRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadAssignmentService assignmentService;
    private final ExcelService excelService;
    private final FileService fileService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // -------------------------------------------------- step 1: upload

    @Transactional
    public ImportPreviewResponse upload(MultipartFile file) {
        FileUpload stored = fileService.upload(file, FileUpload.Category.IMPORT, "LEAD_IMPORT", null);

        ExcelService.SheetData sheet;
        try (var content = file.getInputStream()) {
            sheet = excelService.read(content, file.getOriginalFilename());
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "The uploaded file could not be read");
        }

        if (sheet.rows().isEmpty()) {
            throw new BusinessRuleException("FILE_EMPTY", "The file has headers but no data rows");
        }

        LeadImportBatch batch = new LeadImportBatch();
        batch.setFileName(file.getOriginalFilename());
        batch.setFileId(stored.getId());
        batch.setTotalRows(sheet.rowCount());
        batch.setStatus(LeadImportBatch.Status.MAPPING);
        LeadImportBatch saved = batchRepository.save(batch);

        return new ImportPreviewResponse(saved.getId(), batch.getFileName(), sheet.headers(),
                sheet.rows().stream().limit(5).toList(), sheet.rowCount(),
                suggestMapping(sheet.headers()));
    }

    /** Guesses the mapping from common header spellings so most files map themselves. */
    private Map<String, String> suggestMapping(List<String> headers) {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (String header : headers) {
            String normalised = header.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
            String field = switch (normalised) {
                case "name", "fullname", "customername", "leadname", "contactname" -> "name";
                case "phone", "mobile", "mobileno", "phoneno", "contact", "contactno",
                     "phonenumber", "mobilenumber" -> "phone";
                case "altphone", "alternatephone", "phone2", "mobile2", "altmobile" -> "altPhone";
                case "email", "emailid", "emailaddress" -> "email";
                case "city", "town" -> "city";
                case "state" -> "state";
                case "pincode", "pin", "zip", "zipcode", "postalcode" -> "pincode";
                case "address", "fulladdress" -> "address";
                case "requirement", "requirements", "query", "message", "notes", "comment" -> "requirement";
                case "budget", "amount", "value" -> "budget";
                default -> null;
            };
            if (field != null && !mapping.containsValue(field)) {
                mapping.put(header, field);
            }
        }
        return mapping;
    }

    // --------------------------------------- steps 2 to 4: map and import

    @Transactional
    public ImportResultResponse process(ImportMappingRequest request) {
        LeadImportBatch batch = batchRepository.findByIdAndDeletedAtIsNull(request.batchId())
                .orElseThrow(() -> new NotFoundException("Import batch", request.batchId()));

        if (batch.getStatus() == LeadImportBatch.Status.COMPLETED) {
            throw new BusinessRuleException("BATCH_ALREADY_PROCESSED",
                    "This file has already been imported");
        }
        if (!request.columnMapping().containsValue("name") || !request.columnMapping().containsValue("phone")) {
            throw new BusinessRuleException("MAPPING_INCOMPLETE",
                    "Name and Phone must both be mapped before importing");
        }
        if (batch.getFileId() == null) {
            throw new BusinessRuleException("FILE_MISSING", "The uploaded file is no longer available");
        }

        LeadStatus defaultStatus = statusRepository.findFirstByDefaultStatusTrueAndDeletedAtIsNull()
                .orElseThrow(() -> new BusinessRuleException("NO_DEFAULT_STATUS",
                        "No default lead status is configured"));
        Long sourceId = resolveSourceId(request.defaultSourceId());

        batch.setColumnMapping(writeJson(request.columnMapping()));
        batch.setDefaultSourceId(sourceId);
        batch.setAssignToTeamId(request.assignToTeamId());
        batch.setAssignMode(parseAssignMode(request.assignMode()));
        batch.setAssignUserId(request.assignUserId());
        batch.setStatus(LeadImportBatch.Status.PROCESSING);
        batch.setStartedAt(Instant.now());
        batchRepository.save(batch);

        ExcelService.SheetData sheet;
        try (var content = fileService.download(batch.getFileId()).content()) {
            sheet = excelService.read(content, batch.getFileName());
        } catch (IOException ex) {
            batch.setStatus(LeadImportBatch.Status.FAILED);
            batchRepository.save(batch);
            throw new BusinessRuleException("FILE_UNREADABLE", "The stored file could not be read");
        }

        int success = 0;
        int failed = 0;
        int duplicates = 0;
        List<LeadImportError> errors = new ArrayList<>();
        Set<String> phonesInFile = new HashSet<>();

        for (int index = 0; index < sheet.rows().size(); index++) {
            Map<String, String> row = sheet.rows().get(index);
            int rowNumber = index + 2; // +1 for header, +1 for 1-based rows

            try {
                Map<String, String> values = applyMapping(row, request.columnMapping());
                String name = trimmed(values.get("name"));
                String phone = normalisePhone(values.get("phone"));

                if (name == null || name.isEmpty()) {
                    errors.add(error(batch.getId(), rowNumber, "Name", "REQUIRED", "Name is empty", row));
                    failed++;
                    continue;
                }
                if (phone == null) {
                    errors.add(error(batch.getId(), rowNumber, "Phone", "INVALID_PHONE",
                            "Phone must be a 10 digit Indian mobile number starting 6-9", row));
                    failed++;
                    continue;
                }
                if (!phonesInFile.add(phone)) {
                    errors.add(error(batch.getId(), rowNumber, "Phone", "DUPLICATE_IN_FILE",
                            "This phone appears more than once in the file", row));
                    duplicates++;
                    continue;
                }
                if (leadRepository.existsByPhoneAndDeletedAtIsNull(phone)) {
                    if (request.skipDuplicates()) {
                        errors.add(error(batch.getId(), rowNumber, "Phone", "DUPLICATE_EXISTING",
                                "A lead with this phone already exists", row));
                        duplicates++;
                        continue;
                    }
                    duplicates++;
                }

                String email = trimmed(values.get("email"));
                if (email != null && !email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                    errors.add(error(batch.getId(), rowNumber, "Email", "INVALID_EMAIL",
                            "Email format is not valid", row));
                    failed++;
                    continue;
                }

                Lead lead = new Lead();
                lead.setName(name.length() > 120 ? name.substring(0, 120) : name);
                lead.setPhone(phone);
                lead.setAltPhone(normalisePhone(values.get("altPhone")));
                lead.setEmail(email);
                lead.setSourceId(sourceId);
                lead.setStatusId(defaultStatus.getId());
                lead.setCity(limit(values.get("city"), 80));
                lead.setState(limit(values.get("state"), 80));
                lead.setPincode(normalisePincode(values.get("pincode")));
                lead.setAddress(limit(values.get("address"), 300));
                lead.setRequirement(values.get("requirement"));
                lead.setBudget(parseBudget(values.get("budget")));
                lead.setImportBatchId(batch.getId());
                lead.setTeamId(request.assignToTeamId());

                Lead savedLead = leadRepository.save(lead);
                applyImportAssignment(savedLead, batch);
                leadRepository.save(savedLead);

                activityRepository.save(LeadActivity.of(savedLead.getId(),
                        LeadActivity.ActivityType.CREATED,
                        "Imported from " + batch.getFileName(), "Row " + rowNumber));
                success++;
            } catch (RuntimeException ex) {
                log.debug("Import row {} failed: {}", rowNumber, ex.getMessage());
                errors.add(error(batch.getId(), rowNumber, null, "ROW_FAILED",
                        ex.getMessage() == null ? "Row could not be imported" : ex.getMessage(), row));
                failed++;
            }
        }

        if (!errors.isEmpty()) {
            errorRepository.saveAll(errors);
        }

        batch.setTotalRows(sheet.rowCount());
        batch.setSuccessRows(success);
        batch.setFailedRows(failed);
        batch.setDuplicateRows(duplicates);
        batch.setStatus(LeadImportBatch.Status.COMPLETED);
        batch.setFinishedAt(Instant.now());

        if (!errors.isEmpty()) {
            batch.setErrorReportFileId(buildErrorReport(batch, errors));
        }
        batchRepository.save(batch);

        auditService.record("LeadImportBatch", batch.getId(), AuditLog.Action.IMPORT,
                "Imported %d lead(s), %d failed, %d duplicate(s) from %s"
                        .formatted(success, failed, duplicates, batch.getFileName()));

        return toResult(batch, errors);
    }

    private void applyImportAssignment(Lead lead, LeadImportBatch batch) {
        switch (batch.getAssignMode()) {
            case SINGLE_USER -> {
                if (batch.getAssignUserId() != null) {
                    assignmentService.assign(lead, batch.getAssignUserId(),
                            LeadAssignment.Method.IMPORT, "Assigned during import");
                }
            }
            case ROUND_ROBIN -> {
                if (batch.getAssignToTeamId() != null) {
                    assignmentService.nextRoundRobinUser(batch.getAssignToTeamId())
                            .ifPresent(userId -> assignmentService.assign(lead, userId,
                                    LeadAssignment.Method.ROUND_ROBIN, "Round-robin during import"));
                }
            }
            case NONE -> { /* left unassigned on purpose */ }
        }
    }

    private Long buildErrorReport(LeadImportBatch batch, List<LeadImportError> errors) {
        List<ExcelService.Column<LeadImportError>> columns = List.of(
                new ExcelService.Column<>("Row", LeadImportError::getRowNumber),
                new ExcelService.Column<>("Column", LeadImportError::getColumnName),
                new ExcelService.Column<>("Error code", LeadImportError::getErrorCode),
                new ExcelService.Column<>("Message", LeadImportError::getErrorMessage),
                new ExcelService.Column<>("Original row", LeadImportError::getRawRow));

        byte[] content = excelService.write("Errors", columns, errors);
        FileUpload report = fileService.storeGenerated(content,
                "import-errors-" + batch.getId() + ".xlsx", "xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                FileUpload.Category.EXPORT, "LEAD_IMPORT_ERRORS", batch.getId());
        return report.getId();
    }

    // ------------------------------------------------------------- queries

    public Page<LeadImportBatch> history(Pageable pageable) {
        return batchRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable);
    }

    public ImportResultResponse result(Long batchId) {
        LeadImportBatch batch = batchRepository.findByIdAndDeletedAtIsNull(batchId)
                .orElseThrow(() -> new NotFoundException("Import batch", batchId));
        return toResult(batch, errorRepository.findByBatchIdAndDeletedAtIsNullOrderByRowNumberAsc(batchId));
    }

    public byte[] template() {
        return excelService.template(TEMPLATE_HEADERS,
                List.of("Ramesh Kumar", "9876543210", "9123456780", "ramesh@example.com",
                        "Pune", "Maharashtra", "411001", "Flat 12, MG Road",
                        "Diabetes medicines refill", "2500"));
    }

    public Map<String, String> mappableFields() {
        return MAPPABLE_FIELDS;
    }

    // ------------------------------------------------------------- helpers

    private ImportResultResponse toResult(LeadImportBatch batch, List<LeadImportError> errors) {
        List<ImportErrorItem> firstErrors = errors.stream()
                .limit(50)
                .map(error -> new ImportErrorItem(error.getRowNumber(), error.getColumnName(),
                        error.getErrorCode(), error.getErrorMessage()))
                .toList();
        return new ImportResultResponse(batch.getId(), batch.getStatus().name(), batch.getTotalRows(),
                batch.getSuccessRows(), batch.getFailedRows(), batch.getDuplicateRows(),
                batch.getErrorReportFileId(), firstErrors);
    }

    private Map<String, String> applyMapping(Map<String, String> row, Map<String, String> mapping) {
        Map<String, String> values = new LinkedHashMap<>();
        mapping.forEach((column, field) -> {
            if (field != null && !field.isBlank() && MAPPABLE_FIELDS.containsKey(field)) {
                values.put(field, row.get(column));
            }
        });
        return values;
    }

    private LeadImportError error(Long batchId, int rowNumber, String column, String code,
                                  String message, Map<String, String> row) {
        return LeadImportError.of(batchId, rowNumber, column, code, message, writeJson(row));
    }

    private Long resolveSourceId(Long requested) {
        if (requested != null) {
            return sourceRepository.findByIdAndDeletedAtIsNull(requested)
                    .orElseThrow(() -> new NotFoundException("Lead source", requested))
                    .getId();
        }
        return sourceRepository.findByCodeAndDeletedAtIsNull("IMPORT")
                .map(source -> source.getId())
                .orElseGet(() -> sourceRepository.findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc()
                        .stream().findFirst()
                        .map(source -> source.getId())
                        .orElseThrow(() -> new BusinessRuleException("NO_SOURCE",
                                "Create at least one lead source before importing")));
    }

    private LeadImportBatch.AssignMode parseAssignMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return LeadImportBatch.AssignMode.NONE;
        }
        try {
            return LeadImportBatch.AssignMode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_ASSIGN_MODE",
                    "Assign mode must be NONE, ROUND_ROBIN or SINGLE_USER");
        }
    }

    private String normalisePhone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() > 10) {
            digits = digits.substring(digits.length() - 10);
        }
        return digits.matches("^[6-9]\\d{9}$") ? digits : null;
    }

    private String normalisePincode(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return digits.length() == 6 ? digits : null;
    }

    private BigDecimal parseBudget(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw.replaceAll("[^0-9.]", ""));
            return value.signum() < 0 ? null : value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String trimmed(String value) {
        return value == null ? null : value.trim();
    }

    private String limit(String value, int max) {
        String trimmed = trimmed(value);
        if (trimmed == null || trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }
}
