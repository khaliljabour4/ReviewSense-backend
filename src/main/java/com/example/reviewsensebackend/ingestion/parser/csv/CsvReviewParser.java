package com.example.reviewsensebackend.ingestion.parser.csv;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PushbackReader;
import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Component
public class CsvReviewParser {
    private static final char[] DELIMITERS = {',', ';', '\t', '|'};

    public ParsedCsv parse(String input) {
        if (input == null || input.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded CSV is empty");
        }
        List<Map<String, String>> rows = new ArrayList<>();
        CsvSummary summary = parse(new StringReader(input), rows::add);
        return new ParsedCsv(summary.headers(), rows);
    }

    public CsvSummary parse(Reader input, Consumer<Map<String, String>> rowConsumer) {
        try (PushbackReader reader = withoutBom(input)) {
            char delimiter = detectDelimiter(reader);
            CSVFormat format = CSVFormat.DEFAULT.builder()
                    .setDelimiter(delimiter)
                    .setHeader()
                    .setSkipHeaderRecord(true)
                    .setIgnoreEmptyLines(true)
                    .setTrim(true)
                    .build();

            try (CSVParser parser = CSVParser.parse(reader, format)) {
                List<String> headers = parser.getHeaderNames().stream()
                        .map(String::trim).toList();
                if (headers.isEmpty() || headers.stream().anyMatch(String::isBlank)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CSV headers must be present and non-empty");
                }
                if (headers.stream().distinct().count() != headers.size()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CSV headers must be unique");
                }
                long rowCount = 0;
                for (CSVRecord record : parser) {
                    Map<String, String> row = new LinkedHashMap<>();
                    for (String header : headers) {
                        row.put(header, record.isMapped(header) ? record.get(header).trim() : "");
                    }
                    rowConsumer.accept(row);
                    rowCount++;
                }
                return new CsvSummary(headers, rowCount);
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not parse the CSV file", exception);
        }
    }

    private PushbackReader withoutBom(Reader input) throws IOException {
        PushbackReader reader = new PushbackReader(new BufferedReader(input), 8192);
        int first = reader.read();
        if (first != '\uFEFF' && first != -1) {
            reader.unread(first);
        }
        return reader;
    }

    private char detectDelimiter(PushbackReader reader) throws IOException {
        StringBuilder sample = new StringBuilder(8192);
        while (sample.length() < 8192) {
            int value = reader.read();
            if (value == -1) break;
            char current = (char) value;
            sample.append(current);
            if (current == '\n' || current == '\r') {
                break;
            }
        }
        char[] characters = new char[sample.length()];
        sample.getChars(0, sample.length(), characters, 0);
        reader.unread(characters);

        char best = ',';
        int bestScore = 0;
        for (char candidate : DELIMITERS) {
            int score = 0;
            boolean quoted = false;
            for (int index = 0; index < characters.length; index++) {
                char current = characters[index];
                if (current == '"') {
                    if (quoted && index + 1 < characters.length && characters[index + 1] == '"') {
                        index++;
                    } else {
                        quoted = !quoted;
                    }
                } else if (!quoted && current == candidate) {
                    score++;
                }
            }
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }
}
