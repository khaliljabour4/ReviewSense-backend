package com.example.reviewsensebackend.ingestion.validation;

import com.example.reviewsensebackend.ingestion.config.IngestionProperties;
import com.example.reviewsensebackend.ingestion.entity.TargetField;
import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RowValidatorTest {

    private RowValidator validator;
    private Map<TargetField, Integer> allIndexes;

    @BeforeEach
    void setUp() {
        validator = new RowValidator(new IngestionProperties());
        allIndexes = Map.of(
                TargetField.REVIEW_TEXT, 0,
                TargetField.RATING, 1,
                TargetField.REVIEW_DATE, 2,
                TargetField.EXTERNAL_ID, 3,
                TargetField.LANGUAGE, 4
        );
    }

    @Test
    void canonicalizesValidRow() {
        RowValidationResult result = validator.validate(
                List.of("  Great product  ", " 5 ", "2026-11-30T18:22:00+02:00", " rev-1001 ", " EN "),
                5,
                allIndexes
        );

        assertTrue(result.valid());
        assertNull(result.reasonCode());
        CanonicalReviewDto dto = result.canonicalReview();
        assertEquals("  Great product  ", dto.reviewText());
        assertEquals(5, dto.rating());
        assertEquals(OffsetDateTime.parse("2026-11-30T16:22:00Z"), dto.reviewDate());
        assertEquals("rev-1001", dto.externalId());
        assertEquals("en", dto.language());
    }

    @Test
    void parsesSupportedReviewDateShapesToUtcSeconds() {
        assertDate("2026-11-30", "2026-11-30T00:00:00Z");
        assertDate("2026-11-30T10:15:30.987Z", "2026-11-30T10:15:30Z");
        assertDate("2026-11-30T10:15:30+01:00", "2026-11-30T09:15:30Z");
        assertDate("2026-11-30T10:15:30", "2026-11-30T10:15:30Z");
    }

    @Test
    void rejectsInvalidReviewDates() {
        assertRejected(RowReasonCode.INVALID_REVIEW_DATE, List.of("text", "5", "2026-02-30", "", ""));
        assertRejected(RowReasonCode.INVALID_REVIEW_DATE, List.of("text", "5", "30/11/2026", "", ""));
        assertRejected(RowReasonCode.INVALID_REVIEW_DATE, List.of("text", "5", "not-a-date", "", ""));
    }

    @Test
    void rejectsBlankOrMissingReviewText() {
        assertRejected(RowReasonCode.EMPTY_TEXT, List.of("   ", "5", "", "", ""));
        assertRejected(RowReasonCode.EMPTY_TEXT, List.of("", "", "", "", ""));
    }

    @Test
    void rejectsReviewTextOverMaximumLength() {
        String maxText = "a".repeat(10_000);
        RowValidationResult ok = validator.validate(List.of(maxText, "", "", "", ""), 5, allIndexes);
        assertTrue(ok.valid());

        String tooLong = "a".repeat(10_001);
        assertRejected(RowReasonCode.TEXT_TOO_LONG, List.of(tooLong, "", "", "", ""));
    }

    @Test
    void validatesRatingAsStrictIntegerInRange() {
        for (String invalid : List.of("5.0", "0", "6", "-1", "five", "4,5")) {
            assertRejected(RowReasonCode.INVALID_RATING, List.of("text", invalid, "", "", ""));
        }
        RowValidationResult one = validator.validate(List.of("text", " 1 ", "", "", ""), 5, allIndexes);
        RowValidationResult five = validator.validate(List.of("text", "5", "", "", ""), 5, allIndexes);
        assertTrue(one.valid());
        assertEquals(1, one.canonicalReview().rating());
        assertTrue(five.valid());
        assertEquals(5, five.canonicalReview().rating());
    }

    @Test
    void treatsBlankOptionalCellsAsNull() {
        RowValidationResult result = validator.validate(List.of("text", " ", "", "  ", ""), 5, allIndexes);

        assertTrue(result.valid());
        CanonicalReviewDto dto = result.canonicalReview();
        assertNull(dto.rating());
        assertNull(dto.reviewDate());
        assertNull(dto.externalId());
        assertNull(dto.language());
    }

    @Test
    void validatesLanguageAsTwoLetterCode() {
        RowValidationResult english = validator.validate(List.of("text", "", "", "", " FR "), 5, allIndexes);
        assertTrue(english.valid());
        assertEquals("fr", english.canonicalReview().language());

        for (String invalid : List.of("eng", "e", "12", "e n", "english")) {
            assertRejected(RowReasonCode.INVALID_LANGUAGE, List.of("text", "", "", "", invalid));
        }
    }

    @Test
    void validatesExternalIdLength() {
        String max = "x".repeat(255);
        RowValidationResult ok = validator.validate(List.of("text", "", "", " " + max + " ", ""), 5, allIndexes);
        assertTrue(ok.valid());
        assertEquals(max, ok.canonicalReview().externalId());

        String tooLong = "x".repeat(256);
        assertRejected(RowReasonCode.EXTERNAL_ID_TOO_LONG, List.of("text", "", "", tooLong, ""));
    }

    @Test
    void rejectsRowsWhoseCellCountDiffersFromHeader() {
        RowValidationResult tooShort = validator.validate(List.of("text", "5", "", ""), 5, allIndexes);
        assertFalse(tooShort.valid());
        assertEquals(RowReasonCode.ROW_FIELD_COUNT_MISMATCH, tooShort.reasonCode());

        RowValidationResult tooLong = validator.validate(List.of("text", "5", "", "", "", "extra"), 5, allIndexes);
        assertFalse(tooLong.valid());
        assertEquals(RowReasonCode.ROW_FIELD_COUNT_MISMATCH, tooLong.reasonCode());
    }

    @Test
    void supportsOnlyReviewTextMapping() {
        RowValidationResult result = validator.validate(List.of("Only text"), 1, Map.of(TargetField.REVIEW_TEXT, 0));

        assertNotNull(result.canonicalReview());
        assertNull(result.canonicalReview().rating());
        assertNull(result.canonicalReview().reviewDate());
        assertNull(result.canonicalReview().externalId());
        assertNull(result.canonicalReview().language());
    }

    private void assertDate(String raw, String expectedUtc) {
        RowValidationResult result = validator.validate(List.of("text", "", raw, "", ""), 5, allIndexes);
        assertTrue(result.valid(), () -> "Expected valid date for " + raw);
        assertEquals(OffsetDateTime.parse(expectedUtc), result.canonicalReview().reviewDate());
    }

    private void assertRejected(RowReasonCode expected, List<String> cells) {
        RowValidationResult result = validator.validate(cells, allIndexes.size(), allIndexes);
        assertFalse(result.valid());
        assertEquals(expected, result.reasonCode());
        assertNull(result.canonicalReview());
        assertNotNull(result.message());
    }
}
