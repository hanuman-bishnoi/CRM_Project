package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One rejected row, so the user can download a precise error report. */
@Entity
@Table(name = "lead_import_errors")
@Getter
@Setter
public class LeadImportError extends TenantEntity {

    @Column(name = "batch_id", nullable = false)
    private Long batchId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "column_name", length = 80)
    private String columnName;

    @Column(name = "error_code", nullable = false, length = 40)
    private String errorCode;

    @Column(name = "error_message", nullable = false, length = 300)
    private String errorMessage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_row", columnDefinition = "jsonb")
    private String rawRow;

    public static LeadImportError of(Long batchId, int rowNumber, String column,
                                     String code, String message, String rawRow) {
        LeadImportError error = new LeadImportError();
        error.setBatchId(batchId);
        error.setRowNumber(rowNumber);
        error.setColumnName(column);
        error.setErrorCode(code);
        error.setErrorMessage(message.length() > 300 ? message.substring(0, 300) : message);
        error.setRawRow(rawRow);
        return error;
    }
}
