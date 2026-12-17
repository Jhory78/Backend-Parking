package com.parking;

import com.jayway.jsonpath.JsonPath;
import com.parking.application.port.in.SynchronizeEntryBarrierUseCase;
import com.parking.application.port.out.DatabaseBackupPort;
import com.parking.domain.entity.DatabaseBackup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Audit log: every audited operation, made through the real API, leaves its entry,
 * and administrators can read and filter the log.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditLogAcceptanceTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"");
    private static final String ADMIN_EMAIL = "admin@parking.com";
    private static final String BACKUP = "parking-backup-20261209-120000.sql";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SynchronizeEntryBarrierUseCase synchronizeEntryBarrier;

    @MockitoBean
    private DatabaseBackupPort databaseBackup;

    @TempDir
    Path directory;

    private String admin;

    @BeforeEach
    void reset() throws Exception {
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM vehicle_entries");
        jdbc.update("UPDATE parking_spaces SET status = 'AVAILABLE', current_plate = NULL, occupied_since = NULL, awaiting_payment = FALSE");
        synchronizeEntryBarrier.synchronizeEntryBarrier();
        jdbc.update("DELETE FROM audit_log");
        admin = bearer(ADMIN_EMAIL, "Admin123*");
    }

    // ── Helpers ─────────────────────────────────────────────────────

    private String bearer(String email, String password) throws Exception {
        String body = login(email, password).andReturn().getResponse().getContentAsString();
        Matcher matcher = ACCESS_TOKEN.matcher(body);
        assertThat(matcher.find()).as("login of %s", email).isTrue();
        return "Bearer " + matcher.group(1);
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)));
    }

    private ResultActions auditLog(String query) throws Exception {
        return mvc.perform(get("/audit-log" + query).header("Authorization", admin));
    }

    private Integer idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private Integer adminId() throws Exception {
        return idOf(mvc.perform(get("/auth/me").header("Authorization", admin)));
    }

    private String newEmail() {
        return "operator-" + UUID.randomUUID() + "@parking.com";
    }

    private Integer createOperator(String email) throws Exception {
        return idOf(mvc.perform(post("/users")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Operator\", \"email\": \"%s\", \"password\": \"Operator123\"}"
                                .formatted(email)))
                .andExpect(status().isCreated()));
    }

    // ── What is recorded ────────────────────────────────────────────

    @Test
    void accountCreationRecordsTheAdministratorAndTheNewAccount() throws Exception {
        String email = newEmail();
        Integer userId = createOperator(email);

        auditLog("?action=USER_CREATED&entityId=" + userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].actorId").value(adminId()))
                .andExpect(jsonPath("$.content[0].actorEmail").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.content[0].entityType").value("USER"))
                .andExpect(jsonPath("$.content[0].oldValue").value(nullValue()))
                .andExpect(jsonPath("$.content[0].newValue")
                        .value("name=Operator; email=%s; role=OPERATOR; status=ACTIVE".formatted(email)))
                .andExpect(jsonPath("$.content[0].occurredAt").isNotEmpty());
    }

    @Test
    void accountUpdateRecordsWhatChangedButNeverThePassword() throws Exception {
        String email = newEmail();
        Integer userId = createOperator(email);

        mvc.perform(put("/users/" + userId)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Renamed\", \"email\": \"%s\", \"password\": \"Secret999\"}"
                                .formatted(email)))
                .andExpect(status().isOk());

        auditLog("?action=USER_UPDATED&entityId=" + userId)
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].oldValue").value("name=Operator"))
                .andExpect(jsonPath("$.content[0].newValue").value("name=Renamed; passwordChanged=true"));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE old_value LIKE '%Secret999%' OR new_value LIKE '%Secret999%'"
                        + " OR new_value LIKE '%$2%'", Integer.class))
                .isZero();
    }

    @Test
    void accountDeactivationIsRecorded() throws Exception {
        Integer userId = createOperator(newEmail());

        mvc.perform(patch("/users/" + userId + "/status")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"INACTIVE\"}"))
                .andExpect(status().isOk());

        auditLog("?action=USER_STATUS_CHANGED&entityId=" + userId)
                .andExpect(jsonPath("$.content[0].oldValue").value("status=ACTIVE"))
                .andExpect(jsonPath("$.content[0].newValue").value("status=INACTIVE"));
    }

    @Test
    void rejectedOperationsLeaveNoEntry() throws Exception {
        String email = newEmail();
        createOperator(email);

        mvc.perform(post("/users")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Copy\", \"email\": \"%s\", \"password\": \"Operator123\"}"
                                .formatted(email)))
                .andExpect(status().isConflict());

        auditLog("?action=USER_CREATED").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void loginsAreRecordedAndFailuresKeepTheTriedEmail() throws Exception {
        String email = newEmail();
        Integer userId = createOperator(email);

        bearer(email, "Operator123");
        login(email, "wrong-password").andExpect(status().isUnauthorized());

        auditLog("?action=LOGIN_SUCCEEDED&actorId=" + userId)
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].actorEmail").value(email));
        auditLog("?action=LOGIN_FAILED")
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].actorId").value(nullValue()))
                .andExpect(jsonPath("$.content[0].actorEmail").value(email))
                .andExpect(jsonPath("$.content[0].newValue").value("reason=INVALID_CREDENTIALS"));
    }

    @Test
    void manualSpaceChangeIsRecorded() throws Exception {
        Integer spaceId = JsonPath.read(mvc.perform(get("/spaces").header("Authorization", admin))
                .andReturn().getResponse().getContentAsString(), "$[0].id");

        mvc.perform(patch("/spaces/" + spaceId + "/status")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"OCCUPIED\"}"))
                .andExpect(status().isOk());

        auditLog("?action=SPACE_STATUS_CHANGED&entityType=PARKING_SPACE&entityId=" + spaceId)
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].oldValue", containsString("status=AVAILABLE")))
                .andExpect(jsonPath("$.content[0].newValue", containsString("status=OCCUPIED")));
    }

    @Test
    void entryAndExitRecordTheOperatorWhoRegisteredThem() throws Exception {
        String email = newEmail();
        createOperator(email);
        String operator = bearer(email, "Operator123");

        Integer entryId = idOf(mvc.perform(post("/entries")
                        .header("Authorization", operator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plate\": \"abc-123\"}"))
                .andExpect(status().isCreated()));
        // RF-56: it pays before leaving
        mvc.perform(post("/payments")
                        .header("Authorization", operator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"entryId\": %d, \"method\": \"CASH\"}".formatted(entryId)))
                .andExpect(status().isCreated());
        mvc.perform(post("/entries/exit")
                        .header("Authorization", operator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plate\": \"ABC123\"}"))
                .andExpect(status().isOk());

        auditLog("?entityType=VEHICLE_ENTRY&entityId=" + entryId)
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].action").value("VEHICLE_EXIT_REGISTERED"))
                .andExpect(jsonPath("$.content[0].actorEmail").value(email))
                .andExpect(jsonPath("$.content[0].newValue", containsString("status=CLOSED")))
                .andExpect(jsonPath("$.content[1].action").value("VEHICLE_ENTRY_REGISTERED"))
                .andExpect(jsonPath("$.content[1].actorEmail").value(email))
                .andExpect(jsonPath("$.content[1].newValue",
                        containsString("plate=ABC123; vehicleType=CAR; space=")));
    }

    @Test
    void backupsAreRecorded() throws Exception {
        Path file = Files.writeString(directory.resolve(BACKUP), "dump");
        given(databaseBackup.create()).willReturn(new DatabaseBackup(BACKUP, 4, Instant.now()));
        given(databaseBackup.find(BACKUP)).willReturn(Optional.of(file));

        mvc.perform(post("/backups").header("Authorization", admin)).andExpect(status().isCreated());
        mvc.perform(get("/backups/" + BACKUP).header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(post("/backups/" + BACKUP + "/restore").header("Authorization", admin))
                .andExpect(status().isNoContent());

        auditLog("?entityType=BACKUP&entityId=" + BACKUP)
                .andExpect(jsonPath("$.content[*].action")
                        .value(contains("BACKUP_RESTORED", "BACKUP_DOWNLOADED", "BACKUP_CREATED")))
                .andExpect(jsonPath("$.content[2].newValue").value("sizeBytes=4"));
    }

    // ── Reading the log ─────────────────────────────────────────────

    @Test
    void logIsPaginatedMostRecentFirst() throws Exception {
        createOperator(newEmail());
        createOperator(newEmail());
        createOperator(newEmail());

        auditLog("?action=USER_CREATED&size=2")
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        auditLog("?action=USER_CREATED&size=2&page=1").andExpect(jsonPath("$.content", hasSize(1)));

        Integer newest = JsonPath.read(auditLog("?action=USER_CREATED").andReturn().getResponse()
                .getContentAsString(), "$.content[0].id");
        Integer oldest = JsonPath.read(auditLog("?action=USER_CREATED").andReturn().getResponse()
                .getContentAsString(), "$.content[2].id");
        assertThat(newest).isGreaterThan(oldest);
    }

    @Test
    void logCanBeFilteredByDate() throws Exception {
        createOperator(newEmail());

        auditLog("?action=USER_CREATED&from=2000-01-01T00:00:00Z").andExpect(jsonPath("$.totalElements").value(1));
        auditLog("?action=USER_CREATED&to=2000-01-01T00:00:00Z").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        auditLog("?size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.size").exists());
        auditLog("?size=101").andExpect(status().isBadRequest());
        auditLog("?page=-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.page").exists());
        auditLog("?from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.from").exists());
        auditLog("?action=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdministratorsCanReadIt() throws Exception {
        String email = newEmail();
        createOperator(email);

        mvc.perform(get("/audit-log").header("Authorization", bearer(email, "Operator123")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/audit-log")).andExpect(status().isUnauthorized());
    }

    @Test
    void logCannotBeChangedThroughTheApi() throws Exception {
        mvc.perform(post("/audit-log").header("Authorization", admin)).andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/audit-log").header("Authorization", admin)).andExpect(status().isMethodNotAllowed());
    }
}
