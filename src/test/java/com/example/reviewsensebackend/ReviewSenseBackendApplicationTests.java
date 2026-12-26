package com.example.reviewsensebackend;

import com.example.reviewsensebackend.datasets.entity.Dataset;
import com.example.reviewsensebackend.datasets.repository.DatasetRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:reviewsense-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "ai.mock=true",
        "app.storage.provider=local",
        "app.storage.local.directory=target/test-uploads"
})
@AutoConfigureMockMvc
class ReviewSenseBackendApplicationTests {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DatasetRepository datasetRepository;

    @Test
    void registrationLoginAndCurrentUserUseAccessTokenContract() throws Exception {
        String email = uniqueEmail();
        String password = "correct horse battery staple";
        MvcResult registration = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","companyName":"ReviewSense",
                                 "firstName":"Mira","lastName":"Example"}
                                """.formatted(email, password)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.firstName").value("Mira"))
                .andExpect(jsonPath("$.user.lastName").value("Example"))
                .andExpect(jsonPath("$.user.companyName").value("ReviewSense"))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String token = JsonPath.read(registration.getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Mira"))
                .andExpect(jsonPath("$.email").value(email));

        mockMvc.perform(get("/api/v1/users/me/summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.firstName").value("Mira"))
                .andExpect(jsonPath("$.lastName").value("Example"))
                .andExpect(jsonPath("$.companyName").value("ReviewSense"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.workspaceCount").value(0))
                .andExpect(jsonPath("$.datasetCount").value(0))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.analysisCount").value(0))
                .andExpect(jsonPath("$.storageProvider").value("local"))
                .andExpect(jsonPath("$.*", hasSize(10)));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.id").isNotEmpty());
    }

    @Test
    void profileAndPasswordCanBeUpdatedWithAuthenticatedRequests() throws Exception {
        String email = uniqueEmail();
        String oldPassword = "correct horse battery staple";
        String token = registerAndGetToken(email);

        mockMvc.perform(put("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Mira","lastName":"Updated","companyName":"New Company"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Mira"))
                .andExpect(jsonPath("$.lastName").value("Updated"))
                .andExpect(jsonPath("$.companyName").value("New Company"));

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"incorrect","newPassword":"a new secure password"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"%s","newPassword":"a new secure password"}
                                """.formatted(oldPassword)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, oldPassword)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"a new secure password"}
                                """.formatted(email)))
                .andExpect(status().isOk());
    }

    @Test
    void workspaceResourcesAreScopedToTheAuthenticatedOwner() throws Exception {
        String token = registerAndGetToken(uniqueEmail());
        String otherToken = registerAndGetToken(uniqueEmail());
        MvcResult created = mockMvc.perform(post("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"My workspace","description":"owned"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("My workspace"))
                .andReturn();
        String workspaceId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void csvUploadProcessingProductsAndDashboardWorkWithMockAi() throws Exception {
        String token = registerAndGetToken(uniqueEmail());
        MvcResult createdWorkspace = mockMvc.perform(post("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Demo\"}"))
                .andExpect(status().isCreated()).andReturn();
        String workspaceId = JsonPath.read(createdWorkspace.getResponse().getContentAsString(), "$.id");

        String csv = "\uFEFFTitle;Priority;Repository_name;Responsable\n"
                + "\"Great; support\";High;repo-A;Alice\n"
                + "\"Great; support\";High;repo-A;Alice\n"
                + "\"Helpful; response\";Medium;repo-B;Bob\n";
        MockMultipartFile file = new MockMultipartFile(
                "file", "reviews.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        MvcResult uploaded = mockMvc.perform(multipart("/api/v1/workspaces/" + workspaceId + "/datasets")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.mapping.Title").value("reviewText"))
                .andExpect(jsonPath("$.mapping.Repository_name").value("productName"))
                .andExpect(jsonPath("$.rowCount").value(3))
                .andReturn();
        String datasetId = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.id");
        Dataset storedDataset = datasetRepository.findById(UUID.fromString(datasetId)).orElseThrow();
        assertNull(storedDataset.getRawCsv());
        assertEquals(workspaceId + "/" + datasetId + ".csv", storedDataset.getObjectKey());

        mockMvc.perform(post("/api/v1/datasets/" + datasetId + "/process")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        String finalStatus = null;
        long deadline = System.currentTimeMillis() + 8_000;
        while (System.currentTimeMillis() < deadline) {
            MvcResult status = mockMvc.perform(get("/api/v1/datasets/" + datasetId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn();
            finalStatus = JsonPath.read(status.getResponse().getContentAsString(), "$.status");
            if ("COMPLETED".equals(finalStatus) || "FAILED".equals(finalStatus)) break;
            Thread.sleep(25);
        }
        assertEquals("COMPLETED", finalStatus);
        mockMvc.perform(get("/api/v1/datasets/" + datasetId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedReviews").value(2))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn();

        mockMvc.perform(get("/api/v1/reviews")
                        .param("workspaceId", workspaceId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].analysis.sentimentLabel").value("POSITIVE"));
        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/products")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("repo-A"));
        mockMvc.perform(get("/api/v1/workspaces/" + workspaceId + "/dashboard/overview")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalReviews").value(2))
                .andExpect(jsonPath("$.analyzedReviews").value(2))
                .andExpect(jsonPath("$.sentimentBreakdown.POSITIVE").value(2));

        mockMvc.perform(get("/api/v1/users/me/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaceCount").value(1))
                .andExpect(jsonPath("$.datasetCount").value(1))
                .andExpect(jsonPath("$.reviewCount").value(2))
                .andExpect(jsonPath("$.analysisCount").value(2))
                .andExpect(jsonPath("$.storageProvider").value("local"));

        mockMvc.perform(post("/api/v1/datasets/" + datasetId + "/process")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
    }

    private String registerAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"correct horse battery staple",
                                 "companyName":"Test Company",
                                 "firstName":"Test","lastName":"Owner"}
                                """.formatted(email)))
                .andExpect(status().isCreated()).andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        assertNotNull(token);
        return token;
    }

    private String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
