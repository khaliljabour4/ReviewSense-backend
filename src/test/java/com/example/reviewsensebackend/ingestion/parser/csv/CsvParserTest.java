package com.example.reviewsensebackend.ingestion.parser.csv;

import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;
import com.example.reviewsensebackend.ingestion.exception.IngestionFileException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvParserTest {

    private final CsvParser parser = new CsvParser();

    @Test
    void stripsBomAndNormalizesBlankAndDuplicateHeaders() {
        String csv = "\uFEFF review_text , ,review_text,rating\nhello,1,2,3\nworld,4,5,6\n";

        CsvParseResult result = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 20);

        assertEquals(List.of("review_text", "column_2", "review_text_2", "rating"), result.headers());
        assertEquals(2, result.dataRowCount());
        assertEquals(",", result.delimiter());
        assertFalse(result.truncated());
        assertEquals(2, result.sampleRows().size());
        assertEquals(List.of("hello", "1", "2", "3"), result.dataRows().get(0).cells());
        assertEquals(2, result.dataRows().get(0).rowNumber());
        assertEquals(3, result.dataRows().get(1).rowNumber());
    }

    @Test
    void infersColumnTypesFromSampleRows() {
        String csv = "id,score,price,day,at,flag,empty,mixed\n"
                + "1,+2,3.5,2026-11-30,2026-11-30T10:15:00Z,true,,\"5\"\n"
                + "2,-4,.5,2026-12-01,2026-12-01T11:00:00+01:00,FALSE,,\"x\"\n";

        CsvParseResult result = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 20);

        List<String> types = result.columns().stream().map(DetectedColumn::inferredType).toList();
        assertEquals(
                List.of("INTEGER", "INTEGER", "NUMBER", "DATE", "DATETIME", "BOOLEAN", "UNKNOWN", "STRING"),
                types
        );
        List<String> names = result.columns().stream().map(DetectedColumn::name).toList();
        assertEquals(List.of("id", "score", "price", "day", "at", "flag", "empty", "mixed"), names);
        for (int i = 0; i < result.columns().size(); i++) {
            assertEquals(i, result.columns().get(i).index());
        }
    }

    @Test
    void detectsSemicolonAndTabDelimitersOutsideQuotes() {
        String semicolonCsv = "\"a,b\";c;d\n1;2;3\n";
        CsvParseResult semicolon = parser.parse(semicolonCsv.getBytes(StandardCharsets.UTF_8), 20);
        assertEquals(";", semicolon.delimiter());
        assertEquals(List.of("a,b", "c", "d"), semicolon.headers());

        String tabCsv = "a\tb\tc\n1\t2\t3\n";
        CsvParseResult tab = parser.parse(tabCsv.getBytes(StandardCharsets.UTF_8), 20);
        assertEquals("\t", tab.delimiter());
        assertEquals(List.of("a", "b", "c"), tab.headers());
    }

    @Test
    void parsesRfc4180QuotesMultilineFieldsAndCrlf() {
        String csv = "review_text,rating\r\n"
                + "\"Hello, \"\"world\"\"\nsecond line\",5\r\n"
                + "plain,4\r\n";

        CsvParseResult result = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 20);

        assertEquals(2, result.dataRowCount());
        CsvRow first = result.dataRows().get(0);
        assertEquals(2, first.rowNumber());
        assertEquals("Hello, \"world\"\nsecond line", first.cells().get(0));
        assertEquals("5", first.cells().get(1));
        CsvRow second = result.dataRows().get(1);
        assertEquals(4, second.rowNumber());
        assertEquals(List.of("plain", "4"), second.cells());
    }

    @Test
    void skipsBlankLines() {
        String csv = "a,b\n\n1,2\n\n3,4\n";

        CsvParseResult result = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 20);

        assertEquals(2, result.dataRowCount());
        assertEquals(3, result.dataRows().get(0).rowNumber());
        assertEquals(5, result.dataRows().get(1).rowNumber());
    }

    @Test
    void capsSampleRowsAndFlagsTruncation() {
        String csv = "a,b\n1,2\n3,4\n5,6\n";

        CsvParseResult limited = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 2);
        assertEquals(3, limited.dataRowCount());
        assertEquals(2, limited.sampleRows().size());
        assertTrue(limited.truncated());

        CsvParseResult exact = parser.parse(csv.getBytes(StandardCharsets.UTF_8), 3);
        assertEquals(3, exact.sampleRows().size());
        assertFalse(exact.truncated());
    }

    @Test
    void treatsTrailingEmptyFieldWithoutNewline() {
        CsvParseResult result = parser.parse("a,b\n1,".getBytes(StandardCharsets.UTF_8), 20);

        assertEquals(1, result.dataRowCount());
        assertEquals(List.of("1", ""), result.dataRows().get(0).cells());
    }

    @Test
    void keepsSingleColumnRows() {
        CsvParseResult result = parser.parse("text\nhello\nworld\n".getBytes(StandardCharsets.UTF_8), 20);

        assertEquals(1, result.headers().size());
        assertEquals(2, result.dataRowCount());
        assertEquals("STRING", result.columns().get(0).inferredType());
    }

    @Test
    void rejectsEmptyAndHeaderOnlyFiles() {
        assertCode("EMPTY_FILE", () -> parser.parse(new byte[0], 20));
        assertCode("EMPTY_FILE", () -> parser.parse("  \n\r\n".getBytes(StandardCharsets.UTF_8), 20));
        assertCode("EMPTY_FILE", () -> parser.parse("a,b\n".getBytes(StandardCharsets.UTF_8), 20));
    }

    @Test
    void rejectsInvalidUtf8() {
        byte[] invalidUtf8 = new byte[]{'a', ',', 'b', '\n', (byte) 0xC3, (byte) 0x28, ',', '1', '\n'};
        assertCode("UNSUPPORTED_ENCODING", () -> parser.parse(invalidUtf8, 20));
    }

    @Test
    void rejectsMalformedQuoting() {
        assertCode("MALFORMED_CSV", () -> parser.parse("a,b\n\"unclosed,2\n".getBytes(StandardCharsets.UTF_8), 20));
        assertCode("MALFORMED_CSV", () -> parser.parse("a,b\n\"x\"y,2\n".getBytes(StandardCharsets.UTF_8), 20));
    }

    private void assertCode(String expectedCode, Runnable action) {
        IngestionFileException exception = assertThrows(IngestionFileException.class, action::run);
        assertEquals(expectedCode, exception.getErrorCode());
    }
}
