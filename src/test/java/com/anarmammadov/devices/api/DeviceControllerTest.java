package com.anarmammadov.devices.api;

import com.anarmammadov.devices.domain.Device;
import com.anarmammadov.devices.domain.DeviceInUseException;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.DeviceState;
import com.anarmammadov.devices.service.CreateResult;
import com.anarmammadov.devices.service.DeviceService;
import com.anarmammadov.devices.service.IdempotencyKeyReuseException;
import com.anarmammadov.devices.service.VersionMismatchException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DeviceController.class)
class DeviceControllerTest {

    private static final UUID ID = UUID.fromString("7f1c2b9e-3a4d-4f5e-8a6b-1c2d3e4f5a6b");
    private static final Instant CREATED = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DeviceService service;

    private static Device device(DeviceState state) {
        Device device = new Device("Pixel 9", "Google", state, CREATED);
        ReflectionTestUtils.setField(device, "id", ID);
        ReflectionTestUtils.setField(device, "version", 3L);
        return device;
    }

    @Test
    void createReturns201WithLocation() throws Exception {
        when(service.create("Pixel 9", "Google", null, null))
                .thenReturn(new CreateResult(device(DeviceState.AVAILABLE), false));

        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/devices/" + ID))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.state").value("AVAILABLE"))
                .andExpect(jsonPath("$.creationTime").value("2026-01-01T10:00:00Z"));
    }

    @Test
    void replayedCreateIsMarked() throws Exception {
        when(service.create("Pixel 9", "Google", null, "key-1"))
                .thenReturn(new CreateResult(device(DeviceState.AVAILABLE), true));

        mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"));
    }

    @Test
    void reusedIdempotencyKeyReturns422() throws Exception {
        when(service.create("Pixel 9", "Google", null, "key-1")).thenThrow(new IdempotencyKeyReuseException());

        mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google"}"""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Idempotency key reused"));
    }

    @Test
    void invalidIdempotencyKeyReturns400() throws Exception {
        mvc.perform(post("/api/v1/devices").header("Idempotency-Key", "has spaces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['Idempotency-Key']").exists());
        verifyNoInteractions(service);
    }

    @Test
    void createWithBlankFieldsReturns400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": " "}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.brand").exists());
        verifyNoInteractions(service);
    }

    @Test
    void createWithCreationTimeIsRejected() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google", "creationTime": "2020-01-01T00:00:00Z"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:problem-type:devices:unreadable-body"))
                .andExpect(jsonPath("$.detail").value("Unknown field 'creationTime'"));
        verifyNoInteractions(service);
    }

    @Test
    void unreadableBodyNamesTheFieldWithoutInternalDetails() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google", "state": "in-use"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid value for 'state'"));
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON).content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Request body is missing or not valid JSON"));
        verifyNoInteractions(service);
    }

    @Test
    void nameAndBrandAcceptExactly100Characters() throws Exception {
        String max = "x".repeat(100);
        when(service.create(max, max, null, null)).thenReturn(new CreateResult(device(DeviceState.AVAILABLE), false));

        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + max + "\", \"brand\": \"" + max + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void nameAndBrandRejectMoreThan100Characters() throws Exception {
        String tooLong = "x".repeat(101);

        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + tooLong + "\", \"brand\": \"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:problem-type:devices:validation-failed"))
                .andExpect(jsonPath("$.errors.name").value("size must be between 0 and 100"))
                .andExpect(jsonPath("$.errors.brand").value("size must be between 0 and 100"));
        mvc.perform(patch("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());
        verifyNoInteractions(service);
    }

    @Test
    void createWithUnknownStateReturns400() throws Exception {
        mvc.perform(post("/api/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google", "state": "BROKEN"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getReturnsDevice() throws Exception {
        when(service.get(ID)).thenReturn(device(DeviceState.IN_USE));

        mvc.perform(get("/api/v1/devices/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pixel 9"))
                .andExpect(jsonPath("$.state").value("IN_USE"));
    }

    @Test
    void getReturnsVersionAsETag() throws Exception {
        when(service.get(ID)).thenReturn(device(DeviceState.AVAILABLE));

        mvc.perform(get("/api/v1/devices/{id}", ID))
                .andExpect(header().string(HttpHeaders.ETAG, "\"3\""));
    }

    @Test
    void patchPassesIfMatchVersionToService() throws Exception {
        when(service.update(ID, 3L, "Pixel 10", null, null)).thenReturn(device(DeviceState.AVAILABLE));

        mvc.perform(patch("/api/v1/devices/{id}", ID).header(HttpHeaders.IF_MATCH, "\"3\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 10"}"""))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"3\""));
    }

    @Test
    void staleIfMatchReturns412() throws Exception {
        when(service.update(ID, 2L, "Pixel 10", null, null)).thenThrow(new VersionMismatchException(ID));

        mvc.perform(patch("/api/v1/devices/{id}", ID).header(HttpHeaders.IF_MATCH, "\"2\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 10"}"""))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.title").value("Version mismatch"));
    }

    @Test
    void weakOrMalformedIfMatchNeverMatches() throws Exception {
        for (String value : new String[] {"W/\"3\"", "3", "\"abc\""}) {
            mvc.perform(delete("/api/v1/devices/{id}", ID).header(HttpHeaders.IF_MATCH, value))
                    .andExpect(status().isPreconditionFailed());
        }
        verifyNoInteractions(service);
    }

    @Test
    void unexpectedErrorReturns500ProblemWithoutInternals() throws Exception {
        when(service.get(ID)).thenThrow(new IllegalStateException("connection to db-1:5432 refused"));

        mvc.perform(get("/api/v1/devices/{id}", ID))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Internal error"))
                .andExpect(jsonPath("$.detail").value(not(containsString("5432"))));
    }

    @Test
    void getMissingReturns404Problem() throws Exception {
        when(service.get(ID)).thenThrow(new DeviceNotFoundException(ID));

        mvc.perform(get("/api/v1/devices/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Device not found"));
    }

    @Test
    void getWithMalformedIdReturns400() throws Exception {
        mvc.perform(get("/api/v1/devices/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void listPassesFiltersAndReturnsPage() throws Exception {
        when(service.list(eq("Google"), eq(DeviceState.AVAILABLE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(device(DeviceState.AVAILABLE)), PageRequest.of(0, 20), 1));

        mvc.perform(get("/api/v1/devices").param("brand", "Google").param("state", "AVAILABLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void listWithUnknownStateReturns400() throws Exception {
        mvc.perform(get("/api/v1/devices").param("state", "BROKEN")).andExpect(status().isBadRequest());
    }

    @Test
    void putRequiresAllFields() throws Exception {
        mvc.perform(put("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.brand").exists())
                .andExpect(jsonPath("$.errors.state").exists());
    }

    @Test
    void putUpdatesDevice() throws Exception {
        when(service.update(ID, null, "Pixel 9", "Google", DeviceState.INACTIVE)).thenReturn(device(DeviceState.INACTIVE));

        mvc.perform(put("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 9", "brand": "Google", "state": "INACTIVE"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("INACTIVE"));
    }

    @Test
    void patchPassesOnlyGivenFields() throws Exception {
        when(service.update(ID, null, null, null, DeviceState.INACTIVE)).thenReturn(device(DeviceState.INACTIVE));

        mvc.perform(patch("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"state": "INACTIVE"}"""))
                .andExpect(status().isOk());
        verify(service).update(eq(ID), isNull(), isNull(), isNull(), eq(DeviceState.INACTIVE));
    }

    @Test
    void patchWithBlankNameReturns400() throws Exception {
        mvc.perform(patch("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "  "}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());
    }

    @Test
    void patchOfInUseDeviceReturns409() throws Exception {
        when(service.update(ID, null, "Pixel 10", null, null)).thenThrow(new DeviceInUseException("in use"));

        mvc.perform(patch("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 10"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:problem-type:devices:device-in-use"))
                .andExpect(jsonPath("$.title").value("Device in use"));
    }

    @Test
    void concurrentModificationReturns409() throws Exception {
        when(service.update(ID, null, "Pixel 10", null, null))
                .thenThrow(new OptimisticLockingFailureException("stale"));

        mvc.perform(patch("/api/v1/devices/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pixel 10"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:problem-type:devices:concurrent-modification"))
                .andExpect(jsonPath("$.title").value("Concurrent modification"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mvc.perform(delete("/api/v1/devices/{id}", ID)).andExpect(status().isNoContent());
        verify(service).delete(ID, null);
    }

    @Test
    void deleteOfInUseDeviceReturns409() throws Exception {
        doThrow(new DeviceInUseException("in use")).when(service).delete(ID, null);

        mvc.perform(delete("/api/v1/devices/{id}", ID)).andExpect(status().isConflict());
    }
}
