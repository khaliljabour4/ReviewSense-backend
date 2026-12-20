package com.example.reviewsensebackend.ingestion.validation;

import com.example.reviewsensebackend.ingestion.config.IngestionProperties;
import com.example.reviewsensebackend.ingestion.entity.TargetField;
import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class RowValidator {

    private static final Pattern LANGUAGE_PATTERN = Pattern.compile("^[a-z]{2}$");

    private final IngestionProperties properties;

    public RowValidationResult validate(
            List<String> cells,
            int expectedColumnCount,
            Map<TargetField, Integer> columnIndexes
    ) {
        if (cells.size() != expectedColumnCount) {
            return RowValidationResult.rejected(
                    RowReasonCode.ROW_FIELD_COUNT_MISMATCH,
                    "Row has " + cells.size() + " fields but the header has " + expectedColumnCount
            );
        }

        String reviewText = cell(cells, columnIndexes.get(TargetField.REVIEW_TEXT));
        if (reviewText == null || reviewText.isBlank()) {
            return RowValidationResult.rejected(RowReasonCode.EMPTY_TEXT, "reviewText is required");
        }
        if (reviewText.length() > properties.getMaxReviewTextLength()) {
            return RowValidationResult.rejected(
                    RowReasonCode.TEXT_TOO_LONG,
                    "reviewText must be at most " + properties.getMaxReviewTextLength() + " characters"
            );
        }

        Integer rating = null;
        String rawRating = trimToNull(cell(cells, columnIndexes.get(TargetField.RATING)));
        if (rawRating != null) {
            try {
                int parsed = Integer.parseInt(rawRating);
                if (parsed < properties.getRatingMin() || parsed > properties.getRatingMax()) {
                    return invalidRating();
                }
                rating = parsed;
            } catch (NumberFormatException exception) {
                return invalidRating();
            }
        }

        OffsetDateTime reviewDate = null;
        String rawDate = trimToNull(cell(cells, columnIndexes.get(TargetField.REVIEW_DATE)));
        if (rawDate != null) {
            reviewDate = parseReviewDate(rawDate);
            if (reviewDate == null) {
                return RowValidationResult.rejected(
                        RowReasonCode.INVALID_REVIEW_DATE,
                        "reviewDate must be a valid ISO-8601 date or date-time"
                );
            }
        }

        String language = null;
        String rawLanguage = trimToNull(cell(cells, columnIndexes.get(TargetField.LANGUAGE)));
        if (rawLanguage != null) {
            language = rawLanguage.toLowerCase(Locale.ROOT);
            if (!LANGUAGE_PATTERN.matcher(language).matches()) {
                return RowValidationResult.rejected(
                        RowReasonCode.INVALID_LANGUAGE,
                        "language must be a 2-letter ISO 639-1 code"
                );
            }
        }

        String externalReviewId = null;
        String rawExternalId = trimToNull(cell(cells, columnIndexes.get(TargetField.EXTERNAL_ID)));
        if (rawExternalId != null) {
            if (rawExternalId.length() > 255) {
                return RowValidationResult.rejected(
                        RowReasonCode.EXTERNAL_ID_TOO_LONG,
                        "externalReviewId must be at most 255 characters"
                );
            }
            externalReviewId = rawExternalId;
        }

        // Adapter boundary: current ReviewImportService signature (D-ING-01..06 pending Adam).
        CanonicalReviewDto dto = new CanonicalReviewDto(
                reviewText,
                rating,
                reviewDate,
                externalReviewId,
                language
        );
        return RowValidationResult.valid(dto);
    }

    private RowValidationResult invalidRating() {
        return RowValidationResult.rejected(
                RowReasonCode.INVALID_RATING,
                "rating must be an integer between "
                        + properties.getRatingMin() + " and " + properties.getRatingMax()
        );
    }

    private OffsetDateTime parseReviewDate(String value) {
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    .withOffsetSameInstant(ZoneOffset.UTC)
                    .truncatedTo(ChronoUnit.SECONDS);
        } catch (DateTimeParseException ignored) {
            // try next shape
        }
        try {
            return Instant.parse(value).atOffset(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        } catch (DateTimeParseException ignored) {
            // try next shape
        }
        try {
            return ZonedDateTime.parse(value, DateTimeFormatter.ISO_ZONED_DATE_TIME)
                    .withZoneSameInstant(ZoneOffset.UTC)
                    .toOffsetDateTime()
                    .truncatedTo(ChronoUnit.SECONDS);
        } catch (DateTimeParseException ignored) {
            // try next shape
        }
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atOffset(ZoneOffset.UTC)
                    .truncatedTo(ChronoUnit.SECONDS);
        } catch (DateTimeParseException ignored) {
            // try next shape
        }
        try {
            return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE)
                    .atStartOfDay()
                    .atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private String cell(List<String> cells, Integer index) {
        if (index == null || index < 0 || index >= cells.size()) {
            return null;
        }
        return cells.get(index);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
