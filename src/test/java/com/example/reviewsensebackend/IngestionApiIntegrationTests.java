package com.example.reviewsensebackend;

import com.example.reviewsensebackend.ingestion.entity.DataSource;
import com.example.reviewsensebackend.ingestion.entity.SourceType;
import com.example.reviewsensebackend.ingestion.repository.DataSourceRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ingestion-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "reviewsense.storage.local.base-dir=target/test-storage"
})
@AutoConfigureMockMvc
class IngestionApiIntegrationTests {

    private static final String PASSWORD = "correct horse battery staple";

    private static final String MIXED_CSV = """
            review_text,rating,review_date,external_id,language
            Great product,5,2026-11-30T18:22:00+02:00,rev-1001,EN
            Slow shipping,2,2026-11-28,rev-1002,en
            ,4,2026-11-27,rev-1003,en
            Another one,4.5,2026-11-26,rev-1004,en
            Bad date,3,not-a-date,rev-1005,en
            Bad lang,4,2026-11-25,rev-1006,english
            Third review,4,2026-11-24,rev-1003fr,fr
            """;

    private static final String FULL_MAPPING_JSON = """
            {
              "mappings": [
                {"sourceColumn": "review_text", "targetField": "REVIEW_TEXT"},
                {"sourceColumn": "rating", "targetField": "RATING"},
                {"sourceColumn": "review_date", "targetField": "REVIEW_DATE"},
                {"sourceColumn": "external_id", "targetField": "EXTERNAL_ID"},
                {"sourceColumn": "language", "targetField": "LANGUAGE"}
              ]
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSourceRepository dataSourceRepository;

    @Test
    void sourcesSupportCreateDuplicateListPaginationAndTenantScoping() throws Exception {
        String token = registerAndLogin();
        String suffix = UUID.randomUUID().toString();
        String firstName = "Google reviews export " + suffix;

        MvcResult created = mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  %s  ","type":"CSV","description":"  Monthly CSV export  "}
                                """.formatted(firstName)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value(firstName))
                .andExpect(jsonPath("$.type").value("CSV"))
                .andExpect(jsonPath("$.description").value("Monthly CSV export"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn();
        String firstId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        assertEquals("/api/v1/sources/" + firstId, created.getResponse().getHeader("Location"));

        mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","type":"CSV"}
                                """.formatted(firstName)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.errorCode").value("SOURCE_NAME_EXISTS"))
                .andExpect(jsonPath("$.path").value("/api/v1/sources"))
                .andExpect(jsonPath("$.fieldErrors").isArray());

        for (String type : List.of("EXTERNAL", "PDF", "csv")) {
            mockMvc.perform(post("/api/v1/sources")
                            .header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"source-%s","type":"%s"}
                                    """.formatted(UUID.randomUUID(), type)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("type"));
        }

        mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   ","type":"CSV"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));

        mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","type":"CSV"}
                                """.formatted("n".repeat(151))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));

        mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","type":"CSV","description":"%s"}
                                """.formatted("desc-" + UUID.randomUUID(), "d".repeat(501))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("description"));

        mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MALFORMED_REQUEST"));

        mockMvc.perform(post("/api/v1/sources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"no-auth-%s","type":"CSV"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());

        MvcResult blankDescription = mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"blank-desc-%s","type":"CSV","description":"   "}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andExpect(jsonPath("$.type").value("CSV"))
                .andReturn();
        String firstSourceWithBlankDescriptionId =
                JsonPath.read(blankDescription.getResponse().getContentAsString(), "$.id");

        String secondId = createSource(token, "Second source " + suffix);

        MvcResult listOne = mockMvc.perform(get("/api/v1/sources")
                        .param("page", "0")
                        .param("size", "1")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(secondId))
                .andExpect(jsonPath("$.totalElements").isNumber())
                .andExpect(jsonPath("$.totalPages").isNumber())
                .andReturn();
        int totalElements = JsonPath.read(listOne.getResponse().getContentAsString(), "$.totalElements");
        assertTrue(totalElements >= 3);

        MvcResult allSources = mockMvc.perform(get("/api/v1/sources")
                        .param("size", "100")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        List<String> ids = JsonPath.read(allSources.getResponse().getContentAsString(), "$.content[*].id");
        List<String> names = JsonPath.read(allSources.getResponse().getContentAsString(), "$.content[*].name");
        assertTrue(ids.contains(firstId));
        assertTrue(ids.contains(firstSourceWithBlankDescriptionId));
        assertTrue(ids.contains(secondId));
        int secondIndex = ids.indexOf(secondId);
        int firstIndex = ids.indexOf(firstId);
        assertTrue(secondIndex < firstIndex, "Sources must be ordered by createdAt DESC");

        String foreignName = "foreign-" + UUID.randomUUID();
        DataSource foreign = new DataSource(UUID.randomUUID(), foreignName, SourceType.CSV, null);
        foreign = dataSourceRepository.saveAndFlush(foreign);
        assertTrue(foreign.getId() != null);
        assertFalse(names.contains(foreignName));

        mockMvc.perform(uploadRequest(token, foreign.getId().toString(), "foreign.csv", "text/csv",
                        "review_text\nhello\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("SOURCE_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/sources")
                        .param("page", "-1")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));

        mockMvc.perform(get("/api/v1/sources")
                        .param("size", "0")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));

        mockMvc.perform(get("/api/v1/sources")
                        .param("size", "101")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));

        mockMvc.perform(get("/api/v1/sources")
                        .param("page", "abc")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/sources"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/sources")
                        .header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void uploadValidatesFilesSupportsIdempotentDuplicatesAndPreviewColumns() throws Exception {
        String token = registerAndLogin();
        String sourceId = createSource(token, "upload-source-" + UUID.randomUUID());
        byte[] mixedBytes = MIXED_CSV.getBytes(StandardCharsets.UTF_8);

        MvcResult uploaded = mockMvc.perform(uploadRequest(token, sourceId, "reviews.csv", "text/csv", mixedBytes))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.sourceId").value(sourceId))
                .andExpect(jsonPath("$.originalFilename").value("reviews.csv"))
                .andExpect(jsonPath("$.mimeType").value("text/csv"))
                .andExpect(jsonPath("$.sizeBytes").value(mixedBytes.length))
                .andExpect(jsonPath("$.checksum").value(matchesPattern("^[0-9a-f]{64}$")))
                .andExpect(jsonPath("$.encoding").value("UTF-8"))
                .andExpect(jsonPath("$.delimiter").value(","))
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.latestJobId").value(nullValue()))
                .andExpect(jsonPath("$.uploadedAt").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn();
        String fileId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
        assertEquals("/api/v1/uploads/" + fileId, uploaded.getResponse().getHeader("Location"));

        // Same bytes, same source -> 200 with the existing resource.
        mockMvc.perform(uploadRequest(token, sourceId, "renamed-copy.csv", "text/csv", mixedBytes))
                .andExpect(status().isOk())
                .andExpect(header().string("Location", "/api/v1/uploads/" + fileId))
                .andExpect(jsonPath("$.id").value(fileId));

        // Same bytes, different source -> new upload.
        String otherSourceId = createSource(token, "upload-source-other-" + UUID.randomUUID());
        MvcResult otherUpload = mockMvc.perform(
                        uploadRequest(token, otherSourceId, "reviews.csv", "text/csv", mixedBytes))
                .andExpect(status().isCreated())
                .andReturn();
        String otherFileId = JsonPath.read(otherUpload.getResponse().getContentAsString(), "$.id");
        assertNotEquals(fileId, otherFileId);

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(fileId))
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.latestJobId").value(nullValue()));

        mockMvc.perform(get("/api/v1/uploads/{fileId}/columns", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileId").value(fileId))
                .andExpect(jsonPath("$.encoding").value("UTF-8"))
                .andExpect(jsonPath("$.delimiter").value(","))
                .andExpect(jsonPath("$.columns.length()").value(5))
                .andExpect(jsonPath("$.columns[0].index").value(0))
                .andExpect(jsonPath("$.columns[0].name").value("review_text"))
                .andExpect(jsonPath("$.columns[0].inferredType").value("STRING"))
                .andExpect(jsonPath("$.columns[1].name").value("rating"))
                .andExpect(jsonPath("$.columns[1].inferredType").value("NUMBER"))
                .andExpect(jsonPath("$.columns[2].name").value("review_date"))
                .andExpect(jsonPath("$.columns[2].inferredType").value("STRING"))
                .andExpect(jsonPath("$.sampleRows.length()").value(7))
                .andExpect(jsonPath("$.sampleRows[0][0]").value("Great product"))
                .andExpect(jsonPath("$.sampleRows[2][0]").value(""))
                .andExpect(jsonPath("$.sampleRowCount").value(7))
                .andExpect(jsonPath("$.sampleLimit").value(20))
                .andExpect(jsonPath("$.truncated").value(false));

        // Preview truncation after 20 data rows.
        StringBuilder manyRows = new StringBuilder("review_text\n");
        for (int i = 1; i <= 23; i++) {
            manyRows.append("review ").append(i).append('\n');
        }
        MvcResult largePreview = mockMvc.perform(uploadRequest(
                        token, sourceId, "many-rows.csv", "text/csv",
                        manyRows.toString().getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String manyRowsFileId = JsonPath.read(largePreview.getResponse().getContentAsString(), "$.id");
        mockMvc.perform(get("/api/v1/uploads/{fileId}/columns", manyRowsFileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns.length()").value(1))
                .andExpect(jsonPath("$.columns[0].name").value("review_text"))
                .andExpect(jsonPath("$.columns[0].inferredType").value("STRING"))
                .andExpect(jsonPath("$.sampleRows.length()").value(20))
                .andExpect(jsonPath("$.sampleRows[0][0]").value("review 1"))
                .andExpect(jsonPath("$.sampleRows[19][0]").value("review 20"))
                .andExpect(jsonPath("$.sampleRowCount").value(20))
                .andExpect(jsonPath("$.sampleLimit").value(20))
                .andExpect(jsonPath("$.truncated").value(true));

        // Directory components and control characters are stripped from the display filename.
        mockMvc.perform(uploadRequest(token, sourceId, "..\\..\\evil name.csv", "text/csv",
                        "review_text\nfilename check\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFilename").value("evil name.csv"));

        // Extension / MIME checks.
        mockMvc.perform(uploadRequest(token, sourceId, "notes.txt", "text/csv",
                        "review_text\nhello\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().is(415))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_FILE_TYPE"));
        mockMvc.perform(uploadRequest(token, sourceId, "notes.csv", "application/pdf",
                        "review_text\nhello\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().is(415))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_FILE_TYPE"));
        mockMvc.perform(uploadRequest(token, sourceId, "notes.csv", "text/plain; charset=UTF-8",
                        "review_text\nhello plain\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated());

        // File content checks.
        mockMvc.perform(uploadRequest(token, sourceId, "empty.csv", "text/csv", new byte[0]))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("EMPTY_FILE"));
        mockMvc.perform(uploadRequest(token, sourceId, "header-only.csv", "text/csv",
                        "review_text,rating\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("EMPTY_FILE"));
        mockMvc.perform(uploadRequest(token, sourceId, "bad-encoding.csv", "text/csv",
                        new byte[]{'a', ',', 'b', '\n', (byte) 0xC3, (byte) 0x28, ',', '1', '\n'}))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_ENCODING"));
        mockMvc.perform(uploadRequest(token, sourceId, "malformed.csv", "text/csv",
                        "a,b\n\"unclosed,2\n".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("MALFORMED_CSV"));

        // Multipart fields and source ownership.
        mockMvc.perform(multipart("/api/v1/uploads")
                        .header("Authorization", bearer(token))
                        .file(new MockMultipartFile("file", "reviews.csv", "text/csv", mixedBytes)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_MULTIPART_FIELD"));
        mockMvc.perform(multipart("/api/v1/uploads")
                        .header("Authorization", bearer(token))
                        .param("sourceId", sourceId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_MULTIPART_FIELD"));
        mockMvc.perform(multipart("/api/v1/uploads")
                        .param("sourceId", sourceId)
                        .file(new MockMultipartFile("file", "reviews.csv", "text/csv", mixedBytes)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(uploadRequest(token, UUID.randomUUID().toString(), "reviews.csv", "text/csv", mixedBytes))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("SOURCE_NOT_FOUND"));

        // Server-side max file size check.
        byte[] tooLarge = new byte[10 * 1024 * 1024 + 1];
        Arrays.fill(tooLarge, (byte) 'a');
        mockMvc.perform(uploadRequest(token, sourceId, "large.csv", "text/csv", tooLarge))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.errorCode").value("FILE_TOO_LARGE"));
    }

    @Test
    void mappingValidationReplacesAtomicallyAndLocksAfterConfirm() throws Exception {
        String token = registerAndLogin();
        String sourceId = createSource(token, "mapping-source-" + UUID.randomUUID());
        String csv = """
                Review text,rating,date,ext,lang
                Good,5,2026-11-30,ext-1,en
                Bad rating,4.5,not-a-date,ext-2,english
                """;
        MvcResult uploaded = mockMvc.perform(uploadRequest(token, sourceId, "mapping.csv", "text/csv",
                        csv.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String fileId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/uploads/{fileId}/columns", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0].name").value("Review text"))
                .andExpect(jsonPath("$.columns[1].inferredType").value("NUMBER"))
                .andExpect(jsonPath("$.columns[2].inferredType").value("STRING"));

        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("MAPPING_REQUIRED"));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.latestJobId").value(nullValue()));

        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"missing","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("COLUMN_NOT_FOUND"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("mappings[0].sourceColumn"));

        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"Review text","targetField":"review_text"}]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("INVALID_TARGET_FIELD"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("mappings[0].targetField"));

        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"rating","targetField":"RATING"}]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("REVIEW_TEXT_REQUIRED"));

        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"Review text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"rating","targetField":"RATING"},
                  {"sourceColumn":"date","targetField":"RATING"}
                ]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_TARGET_FIELD"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("mappings[2].targetField"));

        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"Review text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"Review text","targetField":"RATING"}
                ]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.errorCode").value("COLUMN_ALREADY_MAPPED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("mappings[1].sourceColumn"));

        putMapping(token, fileId, """
                {"mappings":[]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        putMapping(token, fileId, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        putMapping(token, fileId, "{broken")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MALFORMED_REQUEST"));

        // Failed saves never persist a partial mapping.
        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.latestJobId").value(nullValue()));

        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"Review text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"rating","targetField":"RATING"},
                  {"sourceColumn":"date","targetField":"REVIEW_DATE"},
                  {"sourceColumn":"ext","targetField":"EXTERNAL_ID"},
                  {"sourceColumn":"lang","targetField":"LANGUAGE"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileId").value(fileId))
                .andExpect(jsonPath("$.mappings.length()").value(5))
                .andExpect(jsonPath("$.mappings[0].sourceColumn").value("Review text"))
                .andExpect(jsonPath("$.mappings[0].targetField").value("REVIEW_TEXT"))
                .andExpect(jsonPath("$.mappings[0].required").value(true))
                .andExpect(jsonPath("$.mappings[1].targetField").value("RATING"))
                .andExpect(jsonPath("$.mappings[1].required").value(false))
                .andExpect(jsonPath("$.mappings[2].required").value(false))
                .andExpect(jsonPath("$.mappings[3].required").value(false))
                .andExpect(jsonPath("$.mappings[4].required").value(false));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MAPPED"))
                .andExpect(jsonPath("$.latestJobId").value(nullValue()));

        // Replacing replaces the complete set.
        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"Review text","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappings.length()").value(1))
                .andExpect(jsonPath("$.mappings[0].required").value(true));

        putMapping(token, UUID.randomUUID().toString(), """
                {"mappings":[{"sourceColumn":"Review text","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("UPLOAD_NOT_FOUND"));

        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"Review text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"rating","targetField":"RATING"},
                  {"sourceColumn":"date","targetField":"REVIEW_DATE"},
                  {"sourceColumn":"ext","targetField":"EXTERNAL_ID"},
                  {"sourceColumn":"lang","targetField":"LANGUAGE"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappings.length()").value(5));

        MvcResult confirmed = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PARTIALLY_COMPLETED"))
                .andExpect(jsonPath("$.acceptedCount").value(1))
                .andExpect(jsonPath("$.rejectedCount").value(1))
                .andReturn();
        String jobId = JsonPath.read(confirmed.getResponse().getContentAsString(), "$.id");

        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"Review text","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("MAPPING_LOCKED"));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INGESTED"))
                .andExpect(jsonPath("$.latestJobId").value(jobId));
    }

    @Test
    void confirmRunsSynchronouslyReportsRejectionsAndIsIdempotent() throws Exception {
        String token = registerAndLogin();
        String sourceId = createSource(token, "confirm-source-" + UUID.randomUUID());
        MvcResult uploaded = mockMvc.perform(uploadRequest(token, sourceId, "reviews.csv", "text/csv",
                        MIXED_CSV.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String fileId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");

        putMapping(token, fileId, FULL_MAPPING_JSON)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappings.length()").value(5));

        MvcResult confirmed = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.uploadedFileId").value(fileId))
                .andExpect(jsonPath("$.sourceId").value(sourceId))
                .andExpect(jsonPath("$.status").value("PARTIALLY_COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(7))
                .andExpect(jsonPath("$.acceptedCount").value(3))
                .andExpect(jsonPath("$.rejectedCount").value(4))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.errorCode").value(nullValue()))
                .andExpect(jsonPath("$.errorMessage").value(nullValue()))
                .andExpect(jsonPath("$.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn();
        String jobId = JsonPath.read(confirmed.getResponse().getContentAsString(), "$.id");
        assertEquals("/api/v1/ingestion-jobs/" + jobId, confirmed.getResponse().getHeader("Location"));

        // Repeated confirm returns the existing job unchanged (200, no second import).
        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId))
                .andExpect(jsonPath("$.status").value("PARTIALLY_COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(7))
                .andExpect(jsonPath("$.acceptedCount").value(3))
                .andExpect(jsonPath("$.rejectedCount").value(4))
                .andExpect(jsonPath("$.duplicateCount").value(0));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}", jobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId))
                .andExpect(jsonPath("$.status").value("PARTIALLY_COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(7));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content.length()").value(4))
                .andExpect(jsonPath("$.content[0].rowNumber").value(4))
                .andExpect(jsonPath("$.content[0].reasonCode").value("EMPTY_TEXT"))
                .andExpect(jsonPath("$.content[0].rawRow").value("|4|2026-11-27|rev-1003|en"))
                .andExpect(jsonPath("$.content[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.content[1].rowNumber").value(5))
                .andExpect(jsonPath("$.content[1].reasonCode").value("INVALID_RATING"))
                .andExpect(jsonPath("$.content[1].rawRow").value("Another one|4.5|2026-11-26|rev-1004|en"))
                .andExpect(jsonPath("$.content[2].rowNumber").value(6))
                .andExpect(jsonPath("$.content[2].reasonCode").value("INVALID_REVIEW_DATE"))
                .andExpect(jsonPath("$.content[2].reasonMessage").isNotEmpty())
                .andExpect(jsonPath("$.content[3].rowNumber").value(7))
                .andExpect(jsonPath("$.content[3].reasonCode").value("INVALID_LANGUAGE"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .param("reasonCode", "INVALID_RATING")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].rowNumber").value(5));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].rowNumber").value(6))
                .andExpect(jsonPath("$.content[1].rowNumber").value(7));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .param("reasonCode", "NOT_A_CODE")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reasonCode"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .param("page", "-1")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .param("size", "101")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INGESTED"))
                .andExpect(jsonPath("$.latestJobId").value(jobId));

        // Second file on the same source: one duplicate external id, one new review.
        String secondCsv = """
                review_text,rating,review_date,external_id,language
                Great product,5,2026-11-30T16:22:00Z,rev-1001,en
                Brand new review,4,2026-11-20,rev-2000,en
                """;
        MvcResult secondUpload = mockMvc.perform(uploadRequest(token, sourceId, "second.csv", "text/csv",
                        secondCsv.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String secondFileId = JsonPath.read(secondUpload.getResponse().getContentAsString(), "$.id");
        putMapping(token, secondFileId, FULL_MAPPING_JSON).andExpect(status().isOk());

        MvcResult secondConfirm = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", secondFileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(2))
                .andExpect(jsonPath("$.acceptedCount").value(1))
                .andExpect(jsonPath("$.rejectedCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(1))
                .andExpect(jsonPath("$.errorCode").value(nullValue()))
                .andReturn();
        String secondJobId = JsonPath.read(secondConfirm.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", secondJobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", secondFileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondJobId))
                .andExpect(jsonPath("$.acceptedCount").value(1))
                .andExpect(jsonPath("$.duplicateCount").value(1));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", secondFileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INGESTED"))
                .andExpect(jsonPath("$.latestJobId").value(secondJobId));

        // All-duplicate file: rejectedCount == 0, so the job completes even with acceptedCount == 0.
        String duplicatesOnlyCsv = """
                review_text,rating,review_date,external_id,language
                Brand new review,4,2026-11-20,rev-2000,en
                Great product,5,2026-11-30T16:22:00Z,rev-1001,en
                """;
        MvcResult duplicatesUpload = mockMvc.perform(uploadRequest(token, sourceId, "duplicates.csv", "text/csv",
                        duplicatesOnlyCsv.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String duplicatesFileId = JsonPath.read(duplicatesUpload.getResponse().getContentAsString(), "$.id");
        putMapping(token, duplicatesFileId, FULL_MAPPING_JSON).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", duplicatesFileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(2))
                .andExpect(jsonPath("$.acceptedCount").value(0))
                .andExpect(jsonPath("$.rejectedCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(2))
                .andExpect(jsonPath("$.errorCode").value(nullValue()));
    }

    @Test
    void failedJobAllowsMappingFixAndRetriesInPlace() throws Exception {
        String token = registerAndLogin();
        String sourceId = createSource(token, "retry-source-" + UUID.randomUUID());
        String csv = """
                review_text,score
                Retry one,not-a-number
                Retry two,also-bad
                """;
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        MvcResult uploaded = mockMvc.perform(uploadRequest(token, sourceId, "retry.csv", "text/csv", bytes))
                .andExpect(status().isCreated())
                .andReturn();
        String fileId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");

        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"review_text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"score","targetField":"RATING"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappings.length()").value(2));

        MvcResult firstConfirm = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.receivedCount").value(2))
                .andExpect(jsonPath("$.acceptedCount").value(0))
                .andExpect(jsonPath("$.rejectedCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.errorCode").value("IMPORT_FAILED"))
                .andExpect(jsonPath("$.errorMessage").isNotEmpty())
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andReturn();
        String jobId = JsonPath.read(firstConfirm.getResponse().getContentAsString(), "$.id");
        assertEquals("/api/v1/ingestion-jobs/" + jobId, firstConfirm.getResponse().getHeader("Location"));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.latestJobId").value(jobId));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].rowNumber").value(2))
                .andExpect(jsonPath("$.content[0].reasonCode").value("INVALID_RATING"))
                .andExpect(jsonPath("$.content[1].rowNumber").value(3))
                .andExpect(jsonPath("$.content[1].reasonCode").value("INVALID_RATING"));

        // Re-uploading the same bytes returns the existing file, even when its job FAILED.
        mockMvc.perform(uploadRequest(token, sourceId, "retry.csv", "text/csv", bytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(fileId))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.latestJobId").value(jobId));

        // While FAILED the mapping can be edited; confirm then retries the same job in place.
        putMapping(token, fileId, """
                {"mappings":[{"sourceColumn":"review_text","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappings.length()").value(1))
                .andExpect(jsonPath("$.mappings[0].required").value(true));

        MvcResult retried = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(jobId))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(2))
                .andExpect(jsonPath("$.acceptedCount").value(2))
                .andExpect(jsonPath("$.rejectedCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.errorCode").value(nullValue()))
                .andExpect(jsonPath("$.errorMessage").value(nullValue()))
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andReturn();
        String retriedJobId = JsonPath.read(retried.getResponse().getContentAsString(), "$.id");
        assertEquals(jobId, retriedJobId);
        assertEquals("/api/v1/ingestion-jobs/" + jobId, retried.getResponse().getHeader("Location"));

        // Rejected rows from the failed attempt were removed.
        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/v1/uploads/{fileId}", fileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INGESTED"))
                .andExpect(jsonPath("$.latestJobId").value(jobId));

        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.acceptedCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(0));
    }

    @Test
    void fieldCountMismatchRowsAreRejectedWithRawRowText() throws Exception {
        String token = registerAndLogin();
        String sourceId = createSource(token, "fields-source-" + UUID.randomUUID());
        String csv = """
                review_text,rating
                Missing rating
                Extra,5,oops
                Valid row,4
                """;
        MvcResult uploaded = mockMvc.perform(uploadRequest(token, sourceId, "fields.csv", "text/csv",
                        csv.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isCreated())
                .andReturn();
        String fileId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
        putMapping(token, fileId, """
                {"mappings":[
                  {"sourceColumn":"review_text","targetField":"REVIEW_TEXT"},
                  {"sourceColumn":"rating","targetField":"RATING"}
                ]}
                """)
                .andExpect(status().isOk());

        MvcResult confirmed = mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", fileId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PARTIALLY_COMPLETED"))
                .andExpect(jsonPath("$.receivedCount").value(3))
                .andExpect(jsonPath("$.acceptedCount").value(1))
                .andExpect(jsonPath("$.rejectedCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andReturn();
        String jobId = JsonPath.read(confirmed.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", jobId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].rowNumber").value(2))
                .andExpect(jsonPath("$.content[0].reasonCode").value("ROW_FIELD_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.content[0].rawRow").value("Missing rating"))
                .andExpect(jsonPath("$.content[1].rowNumber").value(3))
                .andExpect(jsonPath("$.content[1].reasonCode").value("ROW_FIELD_COUNT_MISMATCH"))
                .andExpect(jsonPath("$.content[1].rawRow").value("Extra|5|oops"));
    }

    @Test
    void unknownTenantScopedResourcesReturnNotFound() throws Exception {
        String token = registerAndLogin();
        String randomId = UUID.randomUUID().toString();

        mockMvc.perform(get("/api/v1/uploads/{fileId}", randomId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("UPLOAD_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/uploads/{fileId}/columns", randomId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("UPLOAD_NOT_FOUND"));

        putMapping(token, randomId, """
                {"mappings":[{"sourceColumn":"review_text","targetField":"REVIEW_TEXT"}]}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("UPLOAD_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/uploads/{fileId}/confirm", randomId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("UPLOAD_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}", randomId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("INGESTION_JOB_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}/rejections", randomId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("INGESTION_JOB_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/uploads/not-a-uuid")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/ingestion-jobs/{jobId}", randomId))
                .andExpect(status().isUnauthorized());
    }

    private String registerAndLogin() throws Exception {
        String email = "ing-" + UUID.randomUUID() + "@example.test";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s",
                                  "fullName": "Ingestion Tester"
                                }
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isCreated());

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        assertNotNull(token);
        return token;
    }

    private String createSource(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/sources")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","type":"CSV","description":"Integration test source"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private ResultActions putMapping(String token, String fileId, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/uploads/{fileId}/mapping", fileId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private MockMultipartHttpServletRequestBuilder uploadRequest(
            String token,
            String sourceId,
            String filename,
            String contentType,
            byte[] content
    ) {
        MockMultipartHttpServletRequestBuilder builder = multipart("/api/v1/uploads");
        if (token != null) {
            builder.header("Authorization", bearer(token));
        }
        if (sourceId != null) {
            builder.param("sourceId", sourceId);
        }
        if (filename != null) {
            builder.file(new MockMultipartFile("file", filename, contentType, content));
        }
        return builder;
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
