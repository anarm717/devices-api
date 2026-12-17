package com.anarmammadov.devices.integration;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.persistence.DeviceRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end tests on a real PostgreSQL; also checks that the Flyway schema matches the entity. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class DeviceApiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DeviceRepository repository;

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
    }

    private String create(String name, String brand, DeviceState state) throws Exception {
        String body = mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "brand": "%s", "state": "%s"}""".formatted(name, brand, state)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void fullLifecycle() throws Exception {
        String id = create("Pixel 9", "Google", DeviceState.AVAILABLE);
        String creationTime = JsonPath.read(
                mvc.perform(get("/api/v1/devices/{id}", id)).andReturn().getResponse().getContentAsString(),
                "$.creationTime");

        mvc.perform(put("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9 Pro", "brand": "Google", "state": "IN_USE"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pixel 9 Pro"))
                .andExpect(jsonPath("$.creationTime").value(creationTime));

        // In use: rename and delete are refused, a state change is allowed.
        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"brand": "Samsung"}"""))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/devices/{id}", id)).andExpect(status().isConflict());
        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"state": "AVAILABLE"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AVAILABLE"))
                .andExpect(jsonPath("$.brand").value("Google"));

        mvc.perform(delete("/api/v1/devices/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/devices/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void creationTimeIsNotChangedByUpdatesAndIsStoredInDatabase() throws Exception {
        String createResponse = mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google"}"""))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(createResponse, "$.id");
        Instant stored = repository.findById(UUID.fromString(id)).orElseThrow().getCreationTime();
        assertThat(Instant.parse(JsonPath.read(createResponse, "$.creationTime")))
                .as("POST returns the creation time exactly as stored")
                .isEqualTo(stored);

        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"creationTime": "2000-01-01T00:00:00Z"}"""))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Renamed", "state": "INACTIVE"}"""))
                .andExpect(status().isOk());

        assertThat(repository.findById(UUID.fromString(id)).orElseThrow().getCreationTime()).isEqualTo(stored);
    }

    @Test
    void filtersByBrandCaseInsensitivelyAndByState() throws Exception {
        create("Pixel 9", "Google", DeviceState.AVAILABLE);
        create("Pixel 8", "Google", DeviceState.IN_USE);
        create("Galaxy S25", "Samsung", DeviceState.AVAILABLE);

        mvc.perform(get("/api/v1/devices"))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mvc.perform(get("/api/v1/devices").param("brand", "google"))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get("/api/v1/devices").param("state", "AVAILABLE"))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get("/api/v1/devices").param("brand", "GOOGLE").param("state", "IN_USE"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Pixel 8"));
    }

    @Test
    void paginatesAndSorts() throws Exception {
        for (int i = 0; i < 5; i++) {
            create("Device " + i, "Acme", DeviceState.AVAILABLE);
        }

        mvc.perform(get("/api/v1/devices").param("size", "2").param("page", "1").param("sort", "name,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Device 2"))
                .andExpect(jsonPath("$.page.totalPages").value(3));
        mvc.perform(get("/api/v1/devices").param("sort", "doesNotExist"))
                .andExpect(status().isBadRequest());
    }

    /** Regenerate with: UPDATE_OPENAPI=true ./gradlew test --tests '*committedOpenApiSpec*' */
    @Test
    void committedOpenApiSpecMatchesTheCode() throws Exception {
        String generated = mvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Path committed = Path.of("docs/openapi.yaml");
        if ("true".equals(System.getenv("UPDATE_OPENAPI"))) {
            Files.createDirectories(committed.getParent());
            Files.writeString(committed, generated);
        }

        assertThat(committed).hasContent(generated);
    }

    @Test
    void storesTrimmedNameAndBrandSoTheBrandFilterFindsThem() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "  Pixel 9 ", "brand": " Google "}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Pixel 9"))
                .andExpect(jsonPath("$.brand").value("Google"));

        mvc.perform(get("/api/v1/devices").param("brand", "google"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void rejectsControlCharactersInNameAndBrand() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel\\n9", "brand": "Google"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("must not contain control characters"));

        String id = create("Pixel 9", "Google", DeviceState.AVAILABLE);
        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"brand": "Goo\\tgle"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.brand").value("must not contain control characters"));
    }

    @Test
    void rejectsUnsupportedSortPropertiesAndTooLongBrandFilter() throws Exception {
        mvc.perform(get("/api/v1/devices").param("sort", "version"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/devices").param("sort", "brand,desc"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/devices").param("brand", "x".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.brand").exists());
    }

    @Test
    void pagesNeitherRepeatNorSkipDevicesWhenSortValuesAreEqual() throws Exception {
        DeviceState[] states = DeviceState.values();
        for (int i = 0; i < 40; i++) {
            create("Device " + i, i % 2 == 0 ? "Acme" : "Zeta", states[i % states.length]);
        }

        assertThat(idsAcrossPages(null, "brand,asc")).hasSize(40).doesNotHaveDuplicates();
        assertThat(idsAcrossPages(null, "state,desc")).hasSize(40).doesNotHaveDuplicates();
        assertThat(idsAcrossPages(null, null)).hasSize(40).doesNotHaveDuplicates();
        assertThat(idsAcrossPages("acme", "state,asc")).hasSize(20).doesNotHaveDuplicates();
    }

    private List<String> idsAcrossPages(String brand, String sort) throws Exception {
        List<String> ids = new ArrayList<>();
        for (int page = 0; page < 7; page++) {
            var request = get("/api/v1/devices").param("size", "7").param("page", String.valueOf(page));
            if (brand != null) {
                request.param("brand", brand);
            }
            if (sort != null) {
                request.param("sort", sort);
            }
            String body = mvc.perform(request).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            ids.addAll(JsonPath.read(body, "$.content[*].id"));
        }
        return ids;
    }

    @Test
    void ifMatchRejectsAWriteBasedOnAnOldRead() throws Exception {
        String id = create("Pixel 9", "Google", DeviceState.AVAILABLE);
        String etag = mvc.perform(get("/api/v1/devices/{id}", id))
                .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(patch("/api/v1/devices/{id}", id).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "First writer"}"""))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

        mvc.perform(patch("/api/v1/devices/{id}", id).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Second writer"}"""))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(delete("/api/v1/devices/{id}", id).header(HttpHeaders.IF_MATCH, etag))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(get("/api/v1/devices/{id}", id)).andExpect(jsonPath("$.name").value("First writer"));
    }

    @Test
    void retriedCreateWithSameIdempotencyKeyReturnsTheSameDevice() throws Exception {
        String body = """
                {"name": "Pixel 9", "brand": "Google"}""";
        String first = mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "retry-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "retry-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));

        mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "retry-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Other", "brand": "Google"}"""))
                .andExpect(status().isUnprocessableContent());
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void concurrentCreatesWithSameIdempotencyKeyMakeOneDevice() throws Exception {
        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            calls.add(() -> {
                start.await();
                String response = mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "race-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"name": "Pixel 9", "brand": "Google"}"""))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString();
                return JsonPath.read(response, "$.id");
            });
        }

        Set<String> ids = new HashSet<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            List<Future<String>> futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            for (Future<String> future : futures) {
                ids.add(future.get());
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void staleWriteIsRejectedByOptimisticLocking() throws Exception {
        UUID id = UUID.fromString(create("Pixel 9", "Google", DeviceState.AVAILABLE));
        Device stale = repository.findById(id).orElseThrow();

        mvc.perform(patch("/api/v1/devices/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Changed by another request"}"""))
                .andExpect(status().isOk());

        stale.update("Lost update", null, null);
        assertThatThrownBy(() -> repository.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
    }
}
