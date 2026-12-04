package com.agency.crm.common.excel;

import com.agency.crm.common.exception.BusinessRuleException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Excel and CSV handling with Apache POI: lead import and report export
 * (blueprint section 2).
 *
 * <p>Reads are capped at {@link #MAX_ROWS} rows so one huge upload cannot
 * exhaust heap on a 8 GB VPS. Writes stream through SXSSF for the same reason.
 */
@Service
@Slf4j
public class ExcelService {

    public static final int MAX_ROWS = 50_000;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** One parsed sheet: header names plus rows keyed by header. */
    public record SheetData(List<String> headers, List<Map<String, String>> rows) {
        public int rowCount() {
            return rows.size();
        }
    }

    public SheetData read(InputStream input, String fileName) {
        if (fileName != null && fileName.toLowerCase().endsWith(".csv")) {
            return readCsv(input);
        }
        return readWorkbook(input);
    }

    private SheetData readWorkbook(InputStream input) {
        try (Workbook workbook = WorkbookFactory.create(input)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null || sheet.getPhysicalNumberOfRows() == 0) {
                throw new BusinessRuleException("FILE_EMPTY", "The spreadsheet has no rows");
            }

            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            List<String> headers = new ArrayList<>();
            for (int column = 0; column < headerRow.getLastCellNum(); column++) {
                String value = stringValue(headerRow.getCell(column));
                headers.add(value == null || value.isBlank() ? "column_" + (column + 1) : value.trim());
            }

            List<Map<String, String>> rows = new ArrayList<>();
            for (int rowIndex = sheet.getFirstRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) {
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<>();
                boolean hasValue = false;
                for (int column = 0; column < headers.size(); column++) {
                    String value = stringValue(row.getCell(column));
                    values.put(headers.get(column), value);
                    hasValue = hasValue || (value != null && !value.isBlank());
                }
                if (hasValue) {
                    rows.add(values);
                }
                if (rows.size() >= MAX_ROWS) {
                    log.warn("Import truncated at {} rows", MAX_ROWS);
                    break;
                }
            }
            return new SheetData(headers, rows);
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "The spreadsheet could not be read");
        }
    }

    private SheetData readCsv(InputStream input) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                throw new BusinessRuleException("FILE_EMPTY", "The CSV file has no rows");
            }
            List<String> headers = splitCsvLine(headerLine);

            List<Map<String, String>> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null && rows.size() < MAX_ROWS) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> cells = splitCsvLine(line);
                Map<String, String> values = new LinkedHashMap<>();
                for (int index = 0; index < headers.size(); index++) {
                    values.put(headers.get(index), index < cells.size() ? cells.get(index) : null);
                }
                rows.add(values);
            }
            return new SheetData(headers, rows);
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "The CSV file could not be read");
        }
    }

    /** Handles quoted fields and escaped quotes without pulling in a CSV library. */
    private List<String> splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int index = 0; index < line.length(); index++) {
            char character = line.charAt(index);
            if (character == '"') {
                if (inQuotes && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    current.append('"');
                    index++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (character == ',' && !inQuotes) {
                cells.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }
        cells.add(current.toString().trim());
        return cells;
    }

    private String stringValue(Cell cell) {
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toLocalDate().format(DATE_FORMAT);
                }
                double numeric = cell.getNumericCellValue();
                yield numeric == Math.floor(numeric) && !Double.isInfinite(numeric)
                        ? String.valueOf((long) numeric)
                        : BigDecimal.valueOf(numeric).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue().trim();
                } catch (IllegalStateException ex) {
                    yield String.valueOf(cell.getNumericCellValue());
                }
            }
            case BLANK, _NONE, ERROR -> null;
        };
    }

    // ------------------------------------------------------------- writing

    /** Column definition for an export: header plus how to read the value. */
    public record Column<T>(String header, Function<T, Object> accessor) {
    }

    public <T> byte[] writeCsv(List<Column<T>> columns, Collection<T> rows) {
        StringBuilder result = new StringBuilder("\ufeff");
        appendCsvRow(result, columns.stream().map(Column::header).toList());
        for (T row : rows) {
            appendCsvRow(result, columns.stream().map(column -> column.accessor().apply(row)).toList());
        }
        return result.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void appendCsvRow(StringBuilder result, List<?> values) {
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) result.append(',');
            Object value = values.get(index);
            String text = value == null ? "" : value.toString();
            String trimmed = text.stripLeading();
            if (value instanceof CharSequence && !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) {
                text = "'" + text;
            }
            result.append('"').append(text.replace("\"", "\"\"")).append('"');
        }
        result.append("\r\n");
    }

    public <T> byte[] write(String sheetName, List<Column<T>> columns, Collection<T> rows) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(200);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet(sheetName == null ? "Sheet1" : safeSheetName(sheetName));
            CellStyle headerStyle = headerStyle(workbook);

            Row headerRow = sheet.createRow(0);
            for (int index = 0; index < columns.size(); index++) {
                Cell cell = headerRow.createCell(index);
                cell.setCellValue(columns.get(index).header());
                cell.setCellStyle(headerStyle);
            }

            int rowIndex = 1;
            for (T item : rows) {
                Row row = sheet.createRow(rowIndex++);
                for (int index = 0; index < columns.size(); index++) {
                    Object value = columns.get(index).accessor().apply(item);
                    writeCell(row.createCell(index), value);
                }
            }

            workbook.write(output);
            workbook.dispose();
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Export failed", ex);
        }
    }

    /** Multi-sheet export, used by the MIS and GST reports. */
    public byte[] writeSheets(Map<String, SheetContent> sheets) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(200);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            CellStyle headerStyle = headerStyle(workbook);

            sheets.forEach((name, content) -> {
                Sheet sheet = workbook.createSheet(safeSheetName(name));
                Row headerRow = sheet.createRow(0);
                for (int index = 0; index < content.headers().size(); index++) {
                    Cell cell = headerRow.createCell(index);
                    cell.setCellValue(content.headers().get(index));
                    cell.setCellStyle(headerStyle);
                }
                int rowIndex = 1;
                for (List<Object> values : content.rows()) {
                    Row row = sheet.createRow(rowIndex++);
                    for (int index = 0; index < values.size(); index++) {
                        writeCell(row.createCell(index), values.get(index));
                    }
                }
            });

            workbook.write(output);
            workbook.dispose();
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Export failed", ex);
        }
    }

    public record SheetContent(List<String> headers, List<List<Object>> rows) {
    }

    private void writeCell(Cell cell, Object value) {
        if (value == null) {
            cell.setBlank();
        } else if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof Boolean flag) {
            cell.setCellValue(flag);
        } else {
            String text = String.valueOf(value);
            cell.setCellValue(text.length() > 32_767 ? text.substring(0, 32_767) : text);
        }
    }

    private CellStyle headerStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    private String safeSheetName(String name) {
        String cleaned = name.replaceAll("[\\\\/*?\\[\\]:]", "_");
        return cleaned.length() > 31 ? cleaned.substring(0, 31) : cleaned;
    }

    /** Template with just the headers, for the "download sample" button. */
    public byte[] template(List<String> headers, List<String> sampleRow) {
        List<Column<List<String>>> columns = new ArrayList<>();
        for (int index = 0; index < headers.size(); index++) {
            int position = index;
            columns.add(new Column<>(headers.get(index),
                    row -> position < row.size() ? row.get(position) : null));
        }
        return write("Template", columns,
                sampleRow == null || sampleRow.isEmpty() ? List.of() : List.of(sampleRow));
    }
}
