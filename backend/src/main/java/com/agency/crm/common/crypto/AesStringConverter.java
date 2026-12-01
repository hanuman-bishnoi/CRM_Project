package com.agency.crm.common.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

/**
 * Transparent AES-256-GCM encryption for a single column.
 *
 * <p>Applied to PII (PAN, Aadhaar, bank details) and to health data
 * (conditions, allergies, diagnosis, consultation notes), per blueprint 7.4 and
 * 7.8. Values are stored as {@code enc:v1:<base64>}, so an already-encrypted or
 * legacy plaintext value is never double-encrypted.
 *
 * <p>Trade-off: an encrypted column cannot be searched or sorted in SQL. That is
 * accepted for these fields; lookups go through the owning entity's id.
 */
@Converter
@Slf4j
public class AesStringConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return attribute;
        }
        return CryptoHolder.service().encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isEmpty()) {
            return dbData;
        }
        return CryptoHolder.service().decrypt(dbData);
    }
}
