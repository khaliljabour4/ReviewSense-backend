package com.example.reviewsensebackend.ingestion.parser.csv;

import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;
import com.example.reviewsensebackend.ingestion.exception.IngestionFileException;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class CsvParser {

    private static final Pattern INTEGER_PATTERN = Pattern.compile("^[+-]?\\d+$");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)$");

    public CsvParseResult parse(byte[] bytes, int sampleLimit) {
        if (bytes == null || bytes.length == 0) {
            throw new IngestionFileException("EMPTY_FILE", "File is empty");
        }

        String text = decodeUtf8(bytes);
        if (text.isBlank()) {
            throw new IngestionFileException("EMPTY_FILE", "File is empty");
        }

        char delimiter = detectDelimiter(text);
        List<RawRecord> records = parseRecords(text, delimiter);
        if (records.isEmpty()) {
            throw new IngestionFileException("EMPTY_FILE", "File is empty");
        }

        RawRecord headerRecord = records.get(0);
        List<String> headers = normalizeHeaders(headerRecord.cells());
        List<CsvRow> dataRows = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            RawRecord record = records.get(i);
            dataRows.add(new CsvRow(record.lineNumber(), List.copyOf(record.cells())));
        }
        if (dataRows.isEmpty()) {
            throw new IngestionFileException("EMPTY_FILE", "File has a header but no data rows");
        }

        int limit = Math.max(0, sampleLimit);
        List<List<String>> sampleRows = dataRows.stream()
                .limit(limit)
                .map(row -> List.copyOf(row.cells()))
                .toList();

        List<DetectedColumn> columns = new ArrayList<>();
        for (int index = 0; index < headers.size(); index++) {
            columns.add(new DetectedColumn(index, headers.get(index), inferType(index, dataRows, limit)));
        }

        return new CsvParseResult(
                List.copyOf(headers),
                List.copyOf(columns),
                List.copyOf(dataRows),
                sampleRows,
                String.valueOf(delimiter),
                dataRows.size() > limit
        );
    }

    private String decodeUtf8(byte[] bytes) {
        int offset = 0;
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset)).toString();
        } catch (CharacterCodingException exception) {
            throw new IngestionFileException("UNSUPPORTED_ENCODING", "File must be valid UTF-8");
        }
    }

    private char detectDelimiter(String text) {
        int comma = 0;
        int semicolon = 0;
        int tab = 0;
        boolean inQuotes = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        i++;
                    } else {
                        inQuotes = false;
                    }
                }
                continue;
            }
            if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                comma++;
            } else if (c == ';') {
                semicolon++;
            } else if (c == '\t') {
                tab++;
            } else if (c == '\n' || c == '\r') {
                break;
            }
        }

        if (comma == 0 && semicolon == 0 && tab == 0) {
            return ',';
        }
        if (comma >= semicolon && comma >= tab) {
            return ',';
        }
        if (semicolon >= comma && semicolon >= tab) {
            return ';';
        }
        return '\t';
    }

    private List<RawRecord> parseRecords(String text, char delimiter) {
        List<RawRecord> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean atFieldStart = true;
        boolean recordHasContent = false;
        int line = 1;
        int recordStartLine = 1;
        int i = 0;
        int n = text.length();

        while (i < n) {
            char c = text.charAt(i);

            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                    } else {
                        inQuotes = false;
                        i++;
                        if (i < n) {
                            char next = text.charAt(i);
                            if (next != delimiter && next != '\r' && next != '\n') {
                                throw new IngestionFileException(
                                        "MALFORMED_CSV",
                                        "Unexpected character after closing quote on line " + line
                                );
                            }
                        }
                    }
                    continue;
                }
                if (c == '\r') {
                    if (i + 1 < n && text.charAt(i + 1) == '\n') {
                        field.append("\r\n");
                        i += 2;
                    } else {
                        field.append('\r');
                        i++;
                    }
                    line++;
                    continue;
                }
                if (c == '\n') {
                    field.append('\n');
                    i++;
                    line++;
                    continue;
                }
                field.append(c);
                i++;
                continue;
            }

            if (atFieldStart && c == '"') {
                inQuotes = true;
                atFieldStart = false;
                recordHasContent = true;
                i++;
                continue;
            }

            if (c == delimiter) {
                fields.add(field.toString());
                field.setLength(0);
                atFieldStart = true;
                recordHasContent = true;
                i++;
                continue;
            }

            if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i += 2;
                } else {
                    i++;
                }
                boolean blankLine = !recordHasContent && fields.isEmpty() && field.length() == 0;
                if (!blankLine) {
                    fields.add(field.toString());
                    field.setLength(0);
                    records.add(new RawRecord(recordStartLine, List.copyOf(fields)));
                    fields.clear();
                } else {
                    field.setLength(0);
                }
                recordHasContent = false;
                atFieldStart = true;
                line++;
                recordStartLine = line;
                continue;
            }

            field.append(c);
            atFieldStart = false;
            recordHasContent = true;
            i++;
        }

        if (inQuotes) {
            throw new IngestionFileException(
                    "MALFORMED_CSV",
                    "Unterminated quoted field starting on line " + recordStartLine
            );
        }

        if (recordHasContent || !fields.isEmpty() || field.length() > 0) {
            fields.add(field.toString());
            records.add(new RawRecord(recordStartLine, List.copyOf(fields)));
        }
        return records;
    }

    private List<String> normalizeHeaders(List<String> rawHeaders) {
        List<String> headers = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int index = 0; index < rawHeaders.size(); index++) {
            String raw = rawHeaders.get(index);
            String base = raw == null ? "" : raw.trim();
            if (base.isEmpty()) {
                base = "column_" + (index + 1);
            }
            String candidate = base;
            int suffix = 2;
            while (!used.add(candidate)) {
                candidate = base + "_" + suffix;
                suffix++;
            }
            headers.add(candidate);
        }
        return headers;
    }

    private String inferType(int columnIndex, List<CsvRow> rows, int sampleLimit) {
        List<String> values = new ArrayList<>();
        int checked = 0;
        for (CsvRow row : rows) {
            if (checked >= sampleLimit) {
                break;
            }
            checked++;
            if (columnIndex >= row.cells().size()) {
                continue;
            }
            String value = row.cells().get(columnIndex);
            if (value != null && !value.trim().isEmpty()) {
                values.add(value.trim());
            }
        }
        if (values.isEmpty()) {
            return "UNKNOWN";
        }
        if (values.stream().allMatch(value -> INTEGER_PATTERN.matcher(value).matches())) {
            return "INTEGER";
        }
        if (values.stream().allMatch(value -> NUMBER_PATTERN.matcher(value).matches())) {
            return "NUMBER";
        }
        if (values.stream().allMatch(CsvParser::isDate)) {
            return "DATE";
        }
        if (values.stream().allMatch(CsvParser::isDateTime)) {
            return "DATETIME";
        }
        if (values.stream().allMatch(value -> value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false"))) {
            return "BOOLEAN";
        }
        return "STRING";
    }

    private static boolean isDate(String value) {
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException exception) {
            return false;
        }
    }

    private static boolean isDateTime(String value) {
        try {
            OffsetDateTime.parse(value);
            return true;
        } catch (DateTimeParseException ignored) {
            // try the other ISO-8601 shapes below
        }
        try {
            Instant.parse(value);
            return true;
        } catch (DateTimeParseException ignored) {
            // try local date-time below
        }
        try {
            LocalDateTime.parse(value);
            return true;
        } catch (DateTimeParseException exception) {
            return false;
        }
    }

    private record RawRecord(int lineNumber, List<String> cells) {
    }
}
