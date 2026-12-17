package com.parking;

import com.jayway.jsonpath.JsonPath;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.parking.application.port.in.SynchronizeEntryBarrierUseCase;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Acceptance tests for the Sprint 5 payment stories (RF-31 to RF-34), cancelling a mistaken entry and
 * configuring the tariff (RF-35 to RF-39), the history filters (RF-46), the status of a vehicle (RF-47), the reports (RF-48 to RF-50) their export to PDF and Excel (RF-51, RF-52) and the shift closing (RF-53).
 * <p>
 * Same set-up as {@link SprintFourAcceptanceTest}: mocked clock and the rates of the V7 migration.
 * A car that stays from 08:00 to 10:05 pays 3 hours at 3 000 = 9 000.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SprintFiveAcceptanceTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"");
    private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
    private static final String REASON = "Se registró con el método equivocado";

    @MockitoBean
    private Clock clock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SynchronizeEntryBarrierUseCase synchronizeEntryBarrier;

    private String admin;
    private String operator;
    private String operatorEmail;

    @BeforeEach
    void resetParkingLot() throws Exception {
        at("2026-12-09T10:00:00");
        jdbc.update("DELETE FROM shift_closures");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM vehicle_entries");
        jdbc.update("UPDATE parking_spaces SET status = 'AVAILABLE', current_plate = NULL, occupied_since = NULL, awaiting_payment = FALSE");
        synchronizeEntryBarrier.synchronizeEntryBarrier();

        admin = bearer("admin@parking.com", "Admin123*");
        operatorEmail = "operator-" + UUID.randomUUID() + "@parking.com";
        mvc.perform(post("/users")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Operator\", \"email\": \"%s\", \"password\": \"Operator123\"}"
                                .formatted(operatorEmail)))
                .andExpect(status().isCreated());
        operator = bearer(operatorEmail, "Operator123");
    }

    /** The tariff is shared with the other test classes: it goes back to the values of the V7 migration. */
    @AfterEach
    void restoreTariff() {
        jdbc.update("UPDATE rates SET hourly_rate = CASE rate_type WHEN 'STANDARD' THEN 3000 WHEN 'NIGHT' THEN 3500"
                + " ELSE 4000 END WHERE vehicle_type = 'CAR'");
        jdbc.update("UPDATE rates SET hourly_rate = CASE rate_type WHEN 'STANDARD' THEN 1200 WHEN 'NIGHT' THEN 1500"
                + " ELSE 1800 END WHERE vehicle_type = 'MOTORCYCLE'");
        jdbc.update("UPDATE tariff_settings SET night_start = '19:00:00', night_end = '06:00:00', minimum_charge = 1500");
        jdbc.update("DELETE FROM holidays WHERE holiday_date IN ('2026-12-10', '2030-05-20')");
    }

    // ── Helpers ─────────────────────────────────────────────────────

    /** Moves the clock to a local time in Bogotá. */
    private void at(String bogotaLocalDateTime) {
        Instant instant = LocalDateTime.parse(bogotaLocalDateTime).atZone(BOGOTA).toInstant();
        given(clock.instant()).willReturn(instant);
    }

    private String bearer(String email, String password) throws Exception {
        String body = mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)))
                .andReturn().getResponse().getContentAsString();
        Matcher matcher = ACCESS_TOKEN.matcher(body);
        assertThat(matcher.find()).as("login of %s", email).isTrue();
        return "Bearer " + matcher.group(1);
    }

    private Integer enter(String plate) throws Exception {
        String body = mvc.perform(post("/entries")
                        .header("Authorization", operator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plate\": \"%s\"}".formatted(plate)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions exit(String plate) throws Exception {
        return mvc.perform(post("/entries/exit")
                .header("Authorization", operator)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plate\": \"%s\"}".formatted(plate)));
    }

    private ResultActions pay(Object entryId, String method) throws Exception {
        return mvc.perform(post("/payments")
                .header("Authorization", operator)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"entryId\": %s, \"method\": \"%s\"}".formatted(entryId, method)));
    }

    private Integer paymentId(ResultActions payment) throws Exception {
        return JsonPath.read(payment.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                "$.id");
    }

    private ResultActions voidPayment(Object paymentId, String bearer, String reason) throws Exception {
        return mvc.perform(post("/payments/{paymentId}/void", paymentId)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(reason == null ? "{}" : "{\"reason\": \"%s\"}".formatted(reason)));
    }

    private ResultActions cancel(Object entryId, String bearer) throws Exception {
        return mvc.perform(post("/entries/{entryId}/cancel", entryId)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"La cámara leyó mal la placa\"}"));
    }

    /** A car parked in C-01 since 08:00; the clock is at 10:05, so it owes 3 hours at 3 000 (RF-56). */
    private Integer parkedCar() throws Exception {
        at("2026-12-09T08:00:00");
        Integer entryId = enter("ABC123");
        at("2026-12-09T10:05:00");
        return entryId;
    }

    /** {@link #parkedCar()} that pays 9 000 in cash at 10:05 and leaves at once. */
    private Integer paidCarThatLeft() throws Exception {
        Integer entryId = parkedCar();
        pay(entryId, "CASH").andExpect(status().isCreated());
        exit("ABC123").andExpect(status().isOk());
        return entryId;
    }

    private ResultActions vehicleStatus(String plate) throws Exception {
        return mvc.perform(get("/entries/vehicle-status/{plate}", plate).header("Authorization", operator));
    }

    /** RF-56: the vehicle inside pays what it owes and leaves at once; returns the payment. */
    private ResultActions payAndLeave(String plate, String method) throws Exception {
        Integer entryId = jdbc.queryForObject("SELECT id FROM vehicle_entries WHERE active_plate = ?", Integer.class,
                plate);
        ResultActions payment = pay(entryId, method).andExpect(status().isCreated());
        exit(plate).andExpect(status().isOk());
        return payment;
    }

    /**
     * A car in C-01 that left before RF-56 (exit first, payment later) without paying: its exit at 10:05 calculated
     * 3 hours at 3 000 and its space waits for the payment (RF-34). Written straight to the database, as old data.
     */
    private Integer carThatLeftWithoutPaying() throws Exception {
        Integer entryId = parkedCar();
        jdbc.update("UPDATE vehicle_entries SET status = 'CLOSED', active_plate = NULL, exit_time = ?,"
                        + " rate_type = 'STANDARD', hourly_rate = 3000, billed_hours = 3, minimum_applied = FALSE,"
                        + " amount_due = 9000 WHERE id = ?",
                Timestamp.from(LocalDateTime.parse("2026-12-09T10:05:00").atZone(BOGOTA).toInstant()), entryId);
        jdbc.update("UPDATE parking_spaces SET awaiting_payment = TRUE WHERE current_plate = 'ABC123'");
        return entryId;
    }

    private ResultActions space(String code) throws Exception {
        String vehicleType = code.startsWith("C") ? "CAR" : "MOTORCYCLE";
        int index = Integer.parseInt(code.substring(2)) - 1;
        return mvc.perform(get("/spaces").param("vehicleType", vehicleType).header("Authorization", operator))
                .andExpect(jsonPath("$[%d].code".formatted(index)).value(code));
    }

    private String spaceJson(String code) {
        return "$[%d]".formatted(Integer.parseInt(code.substring(2)) - 1);
    }

    private ResultActions history(String plate) throws Exception {
        return mvc.perform(get("/entries").param("plate", plate).header("Authorization", operator));
    }

    // ── RF-31 ───────────────────────────────────────────────────────

    @Nested
    class RF31_PaymentReceipt {

        @Test
        void receiptHasEverythingAboutTheService() throws Exception {
            Integer entryId = parkedCar();
            Integer paymentId = paymentId(pay(entryId, "CASH"));
            exit("ABC123").andExpect(status().isOk());

            mvc.perform(get("/payments/{paymentId}/receipt", paymentId).header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.number").value("RC-%06d".formatted(paymentId)))
                    .andExpect(jsonPath("$.paymentId").value(paymentId))
                    .andExpect(jsonPath("$.entryId").value(entryId))
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.vehicleType").value("CAR"))
                    .andExpect(jsonPath("$.space").value("C-01"))
                    .andExpect(jsonPath("$.entryTime").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.exitTime").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.durationMinutes").value(125))
                    .andExpect(jsonPath("$.kind").value("STAY"))
                    .andExpect(jsonPath("$.chargedFrom").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.chargedUntil").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.charge.rateType").value("STANDARD"))
                    .andExpect(jsonPath("$.charge.hourlyRate").value(3000))
                    .andExpect(jsonPath("$.charge.billedHours").value(3))
                    .andExpect(jsonPath("$.charge.minimumApplied").value(false))
                    .andExpect(jsonPath("$.charge.amount").value(9000))
                    .andExpect(jsonPath("$.method").value("CASH"))
                    .andExpect(jsonPath("$.paidAt").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.registeredBy.name").value("Operator"))
                    .andExpect(jsonPath("$.voided").value(false))
                    .andExpect(jsonPath("$.voidReason").value(nullValue()));
        }

        @Test
        void paymentCanBeReadById() throws Exception {
            Integer entryId = parkedCar();
            Integer paymentId = paymentId(pay(entryId, "CARD"));

            mvc.perform(get("/payments/{paymentId}", paymentId).header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.entryId").value(entryId))
                    .andExpect(jsonPath("$.amount").value(9000))
                    .andExpect(jsonPath("$.method").value("CARD"))
                    .andExpect(jsonPath("$.voided").value(false))
                    .andExpect(jsonPath("$.voidedBy").value(nullValue()));
        }

        @Test
        void unknownPaymentReturns404() throws Exception {
            mvc.perform(get("/payments/999999/receipt").header("Authorization", operator))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("El pago no existe"));
        }

        @Test
        void requiresAuthentication() throws Exception {
            mvc.perform(get("/payments/1/receipt")).andExpect(status().isUnauthorized());
        }
    }

    // ── RF-32 ───────────────────────────────────────────────────────

    @Nested
    class RF32_VoidPayment {

        @Test
        void administratorVoidsAPaymentWithItsReason() throws Exception {
            Integer paymentId = paymentId(pay(parkedCar(), "CASH"));
            at("2026-12-09T11:00:00");

            voidPayment(paymentId, admin, "  " + REASON + "  ")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.voided").value(true))
                    .andExpect(jsonPath("$.voidedAt").value("2026-12-09T16:00:00Z"))
                    .andExpect(jsonPath("$.voidedBy.name").value("Administrador"))
                    .andExpect(jsonPath("$.voidReason").value(REASON))
                    .andExpect(jsonPath("$.amount").value(9000));

            mvc.perform(get("/payments/{paymentId}/receipt", paymentId).header("Authorization", operator))
                    .andExpect(jsonPath("$.voided").value(true))
                    .andExpect(jsonPath("$.voidReason").value(REASON));
        }

        @Test
        void voidedWhileInsideItPaysAgainRecalculatedAtTheNewPayment() throws Exception {
            Integer entryId = parkedCar();
            Integer firstPayment = paymentId(pay(entryId, "CASH"));
            at("2026-12-09T11:00:00");
            voidPayment(firstPayment, admin, REASON).andExpect(status().isOk());

            history("ABC123")
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("NO_CHARGE"))
                    .andExpect(jsonPath("$.content[0].charge").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].payment").value(nullValue()));
            exit("ABC123").andExpect(status().isConflict());

            // RF-56: 08:00 to 11:30 are 4 hours now
            at("2026-12-09T11:30:00");
            Integer secondPayment = paymentId(pay(entryId, "TRANSFER").andExpect(jsonPath("$.amount").value(12000)));

            assertThat(secondPayment).isNotEqualTo(firstPayment);
            history("ABC123")
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.content[0].charge.amount").value(12000))
                    .andExpect(jsonPath("$.content[0].payment.id").value(secondPayment))
                    .andExpect(jsonPath("$.content[0].payment.method").value("TRANSFER"));
        }

        @Test
        void voidedAfterTheExitTheChargeIsPendingAndCanBePaidAgain() throws Exception {
            Integer entryId = paidCarThatLeft();
            Integer firstPayment = JsonPath.read(history("ABC123").andReturn().getResponse().getContentAsString(),
                    "$.content[0].payment.id");
            voidPayment(firstPayment, admin, REASON).andExpect(status().isOk());

            history("ABC123")
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.content[0].payment").value(nullValue()));

            at("2026-12-09T15:00:00");
            pay(entryId, "TRANSFER").andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value(9000));
            history("ABC123").andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"));
        }

        @Test
        void onlyTheLastPaymentCanBeVoided() throws Exception {
            Integer entryId = parkedCar();
            Integer stay = paymentId(pay(entryId, "CASH"));
            at("2026-12-09T10:30:00");
            Integer extra = paymentId(pay(entryId, "CASH").andExpect(jsonPath("$.kind").value("EXTRA")));

            voidPayment(stay, admin, REASON)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(
                            "Solo se puede anular el último pago del ingreso; anula primero los pagos posteriores"));
            voidPayment(extra, admin, REASON).andExpect(status().isOk());
            voidPayment(stay, admin, REASON).andExpect(status().isOk());
        }

        @Test
        void aValidPaymentStillBlocksASecondOne() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());

            pay(entryId, "CARD")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El cobro de este ingreso ya fue pagado"));
        }

        @Test
        void aPaymentIsVoidedOnce() throws Exception {
            Integer paymentId = paymentId(pay(parkedCar(), "CASH"));
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            voidPayment(paymentId, admin, REASON)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El pago %d ya fue anulado".formatted(paymentId)));
        }

        @Test
        void theReasonIsRequired() throws Exception {
            Integer paymentId = paymentId(pay(parkedCar(), "CASH"));

            voidPayment(paymentId, admin, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").value("El motivo es obligatorio"));
            voidPayment(paymentId, admin, "Mal")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").value("El motivo debe tener entre 5 y 255 caracteres"));
        }

        @Test
        void onlyAdministratorsCanVoidPayments() throws Exception {
            Integer paymentId = paymentId(pay(parkedCar(), "CASH"));

            voidPayment(paymentId, operator, REASON).andExpect(status().isForbidden());
        }

        @Test
        void unknownPaymentReturns404() throws Exception {
            voidPayment(999999, admin, REASON).andExpect(status().isNotFound());
        }
    }

    // ── RF-33 ───────────────────────────────────────────────────────

    @Nested
    class RF33_VoidAudit {

        @Test
        void theAuditLogRecordsWhatWasVoidedByWhomAndWhy() throws Exception {
            Integer entryId = parkedCar();
            Integer paymentId = paymentId(pay(entryId, "CASH"));
            at("2026-12-09T11:00:00");
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            mvc.perform(get("/audit-log?action=PAYMENT_VOIDED&entityId=" + paymentId).header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].actorEmail").value("admin@parking.com"))
                    .andExpect(jsonPath("$.content[0].entityType").value("PAYMENT"))
                    .andExpect(jsonPath("$.content[0].oldValue").value(
                            ("status=PAID; entryId=%d; plate=ABC123; kind=STAY; amount=9000; method=CASH;"
                                    + " paidAt=2026-12-09T15:05:00Z; registeredBy=%s").formatted(entryId, operatorEmail)))
                    .andExpect(jsonPath("$.content[0].newValue").value(
                            "status=VOIDED; voidedAt=2026-12-09T16:00:00Z; reason=" + REASON));
        }
    }

    // ── RF-34 ───────────────────────────────────────────────────────

    // RF-56: the vehicle pays before leaving, so its exit frees the space. A vehicle that left before RF-56 without
    // paying still holds its space until it pays.

    @Nested
    class RF34_FreeTheSpaceOnPayment {

        @Test
        void thePaidVehicleKeepsItsSpaceUntilItLeaves() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("OCCUPIED"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value("ABC123"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".awaitingPayment").value(false));

            exit("ABC123").andExpect(status().isOk());

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value(nullValue()))
                    .andExpect(jsonPath(spaceJson("C-01") + ".occupiedSince").value(nullValue()));
        }

        @Test
        void theExitIsPushedInRealTime() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());
            MvcResult stream = mvc.perform(get("/spaces/stream")
                            .header("Authorization", operator)
                            .accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted())
                    .andReturn();

            exit("ABC123").andExpect(status().isOk());

            assertThat(new String(stream.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                    .contains("\"code\":\"C-01\",\"vehicleType\":\"CAR\",\"status\":\"AVAILABLE\",\"currentPlate\":null");
        }

        @Test
        void theExitUnblocksTheBarrier() throws Exception {
            jdbc.update("UPDATE parking_spaces SET status = 'OCCUPIED' WHERE code <> 'C-20'");
            synchronizeEntryBarrier.synchronizeEntryBarrier();
            Integer entryId = enter("ABC123");
            at("2026-12-09T11:00:00");
            pay(entryId, "CASH").andExpect(status().isCreated());

            mvc.perform(get("/spaces/occupancy").header("Authorization", operator))
                    .andExpect(jsonPath("$.entryBlocked").value(true));

            exit("ABC123").andExpect(status().isOk());

            mvc.perform(get("/spaces/occupancy").header("Authorization", operator))
                    .andExpect(jsonPath("$.entryBlocked").value(false));
        }

        @Test
        void aVehicleThatLeftBeforePayingIsFreedByItsPayment() throws Exception {
            Integer entryId = carThatLeftWithoutPaying();
            space("C-01").andExpect(jsonPath(spaceJson("C-01") + ".awaitingPayment").value(true));

            pay(entryId, "CASH").andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value(9000));

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".awaitingPayment").value(false));
        }

        @Test
        void theSameCarCanComeBackBeforePayingAndGetsAnotherSpace() throws Exception {
            Integer firstStay = carThatLeftWithoutPaying();

            enter("ABC123");
            space("C-02")
                    .andExpect(jsonPath(spaceJson("C-02") + ".currentPlate").value("ABC123"))
                    .andExpect(jsonPath(spaceJson("C-02") + ".awaitingPayment").value(false));

            // Paying the first stay frees only its own space
            pay(firstStay, "CASH").andExpect(status().isCreated());
            space("C-01").andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"));
            space("C-02").andExpect(jsonPath(spaceJson("C-02") + ".status").value("OCCUPIED"));
        }

        @Test
        void aLatePaymentDoesNotFreeTheSpaceOfAnotherVehicle() throws Exception {
            Integer entryId = carThatLeftWithoutPaying();
            Long spaceId = jdbc.queryForObject("SELECT id FROM parking_spaces WHERE code = 'C-01'", Long.class);
            mvc.perform(patch("/spaces/{spaceId}/status", spaceId)
                            .header("Authorization", operator)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"AVAILABLE\"}"))
                    .andExpect(status().isOk());
            enter("XYZ789");

            pay(entryId, "CARD").andExpect(status().isCreated());

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("OCCUPIED"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value("XYZ789"));
        }

        @Test
        void aVehicleThatLeftWithoutPayingCanBeFreedByHand() throws Exception {
            Integer entryId = carThatLeftWithoutPaying();
            Long spaceId = jdbc.queryForObject("SELECT id FROM parking_spaces WHERE code = 'C-01'", Long.class);

            mvc.perform(patch("/spaces/{spaceId}/status", spaceId)
                            .header("Authorization", operator)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"AVAILABLE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("AVAILABLE"))
                    .andExpect(jsonPath("$.currentPlate").value(nullValue()));

            // The charge is still pending and can be paid later
            pay(entryId, "CASH").andExpect(status().isCreated());
        }

        @Test
        void aVehicleThatIsInsideStillCannotBeFreedByHand() throws Exception {
            enter("ABC123");
            Long spaceId = jdbc.queryForObject("SELECT id FROM parking_spaces WHERE code = 'C-01'", Long.class);

            mvc.perform(patch("/spaces/{spaceId}/status", spaceId)
                            .header("Authorization", operator)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"AVAILABLE\"}"))
                    .andExpect(status().isConflict());
        }
    }

    // ── RF-35 to RF-39: configuring the tariff ──────────────────────

    private ResultActions putRates(String path, String json, String bearer) throws Exception {
        return mvc.perform(put("/rates/" + path)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions addHoliday(String date, String name) throws Exception {
        return mvc.perform(post("/rates/holidays")
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\": \"%s\", \"name\": \"%s\"}".formatted(date, name)));
    }

    private ResultActions lastAudit(String action) throws Exception {
        return mvc.perform(get("/audit-log?action=" + action).header("Authorization", admin));
    }

    @Nested
    class RF35_RF36_VehicleRates {

        @Test
        void administratorChangesTheCarRates() throws Exception {
            putRates("CAR", "{\"standard\": 4000, \"night\": 4500, \"holiday\": 5000}", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rates[0].vehicleType").value("CAR"))
                    .andExpect(jsonPath("$.rates[0].standard").value(4000))
                    .andExpect(jsonPath("$.rates[0].night").value(4500))
                    .andExpect(jsonPath("$.rates[0].holiday").value(5000))
                    .andExpect(jsonPath("$.rates[1].standard").value(1200));

            // 08:00 to 10:05: 3 hours at the new rate
            paidCarThatLeft();
            history("ABC123").andExpect(jsonPath("$.content[0].charge.amount").value(12000));
        }

        @Test
        void administratorChangesTheMotorcycleRates() throws Exception {
            putRates("MOTORCYCLE", "{\"standard\": 1300, \"night\": 1600, \"holiday\": 1900}", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rates[0].standard").value(3000))
                    .andExpect(jsonPath("$.rates[1].standard").value(1300))
                    .andExpect(jsonPath("$.rates[1].night").value(1600))
                    .andExpect(jsonPath("$.rates[1].holiday").value(1900));
        }

        @Test
        void chargesAlreadyPaidKeepTheirRate() throws Exception {
            paidCarThatLeft();
            putRates("CAR", "{\"standard\": 4000, \"night\": 4500, \"holiday\": 5000}", admin)
                    .andExpect(status().isOk());

            history("ABC123").andExpect(jsonPath("$.content[0].charge.amount").value(9000));
        }

        @Test
        void aVehicleInsidePaysTheRateInForceWhenItPays() throws Exception {
            Integer entryId = parkedCar();
            putRates("CAR", "{\"standard\": 4000, \"night\": 4500, \"holiday\": 5000}", admin)
                    .andExpect(status().isOk());

            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(12000));
        }

        @Test
        void theChangeIsAuditedWithTheOldAndNewValues() throws Exception {
            // The audit log is shared: this change has to be the most recent one
            at("2026-12-09T11:00:00");
            putRates("CAR", "{\"standard\": 4000, \"night\": 3500, \"holiday\": 5000}", admin)
                    .andExpect(status().isOk());

            lastAudit("RATES_UPDATED")
                    .andExpect(jsonPath("$.content[0].actorEmail").value("admin@parking.com"))
                    .andExpect(jsonPath("$.content[0].entityType").value("TARIFF"))
                    .andExpect(jsonPath("$.content[0].entityId").value("CAR"))
                    .andExpect(jsonPath("$.content[0].oldValue").value("standard=3000; holiday=4000"))
                    .andExpect(jsonPath("$.content[0].newValue").value("standard=4000; holiday=5000"));
        }

        @Test
        void everyRateIsRequiredAndCannotBeNegative() throws Exception {
            putRates("CAR", "{\"standard\": -1, \"holiday\": 5000}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.standard").value("La tarifa normal no puede ser negativa"))
                    .andExpect(jsonPath("$.fieldErrors.night").value("La tarifa nocturna es obligatoria"));
        }

        @Test
        void unknownVehicleTypeIsRejected() throws Exception {
            putRates("BUS", "{\"standard\": 1, \"night\": 1, \"holiday\": 1}", admin)
                    .andExpect(status().isBadRequest());
        }

        @Test
        void onlyAdministratorsConfigureTheTariff() throws Exception {
            putRates("CAR", "{\"standard\": 1, \"night\": 1, \"holiday\": 1}", operator)
                    .andExpect(status().isForbidden());
            putRates("night-range", "{\"nightStart\": \"20:00\", \"nightEnd\": \"05:00\"}", operator)
                    .andExpect(status().isForbidden());
            putRates("minimum-charge", "{\"minimumCharge\": 1}", operator).andExpect(status().isForbidden());
            mvc.perform(delete("/rates/holidays/2026-12-25").header("Authorization", operator))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class RF37_NightRange {

        @Test
        void administratorChangesTheNightRange() throws Exception {
            at("2026-12-09T19:30:00");
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.applicableNow").value("NIGHT"));

            putRates("night-range", "{\"nightStart\": \"20:00\", \"nightEnd\": \"05:00\"}", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.nightStart").value("20:00"))
                    .andExpect(jsonPath("$.nightEnd").value("05:00"))
                    .andExpect(jsonPath("$.applicableNow").value("STANDARD"));

            lastAudit("NIGHT_RANGE_UPDATED")
                    .andExpect(jsonPath("$.content[0].oldValue").value("nightStart=19:00; nightEnd=06:00"))
                    .andExpect(jsonPath("$.content[0].newValue").value("nightStart=20:00; nightEnd=05:00"));
        }

        @Test
        void hoursMustBeValidAndDifferent() throws Exception {
            putRates("night-range", "{\"nightStart\": \"25:00\", \"nightEnd\": \"\"}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.nightStart").value("Usa el formato HH:mm, por ejemplo 19:00"))
                    .andExpect(jsonPath("$.fieldErrors.nightEnd").exists());

            putRates("night-range", "{\"nightStart\": \"20:00\", \"nightEnd\": \"20:00\"}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.nightEnd")
                            .value("El horario nocturno debe terminar a una hora distinta de la de inicio"));
        }
    }

    @Nested
    class RF38_Holidays {

        @Test
        void aNewHolidayAppliesTheHolidayRate() throws Exception {
            addHoliday("2026-12-10", "Festivo de prueba")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.upcomingHolidays[0].date").value("2026-12-10"))
                    .andExpect(jsonPath("$.upcomingHolidays[0].name").value("Festivo de prueba"));

            at("2026-12-10T08:00:00");
            enter("ABC123");
            at("2026-12-10T09:30:00");
            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.amountDue.charge.rateType").value("HOLIDAY"))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(8000));
        }

        @Test
        void aDateIsAHolidayOnce() throws Exception {
            addHoliday("2030-05-20", "Festivo de prueba").andExpect(status().isCreated());

            addHoliday("2030-05-20", "Otro nombre")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El 2030-05-20 ya está configurado como festivo"));
        }

        @Test
        void aHolidayCanBeRemoved() throws Exception {
            addHoliday("2030-05-20", "Festivo de prueba").andExpect(status().isCreated());

            mvc.perform(delete("/rates/holidays/2030-05-20").header("Authorization", admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.upcomingHolidays[?(@.date == '2030-05-20')]", empty()));
            mvc.perform(delete("/rates/holidays/2030-05-20").header("Authorization", admin))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("La fecha no está configurada como festivo"));

            lastAudit("HOLIDAY_REMOVED")
                    .andExpect(jsonPath("$.content[0].entityType").value("HOLIDAY"))
                    .andExpect(jsonPath("$.content[0].entityId").value("2030-05-20"))
                    .andExpect(jsonPath("$.content[0].oldValue").value("date=2030-05-20; name=Festivo de prueba"));
        }

        @Test
        void dateAndNameAreRequired() throws Exception {
            mvc.perform(post("/rates/holidays")
                            .header("Authorization", admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\": \" \"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.date").value("La fecha es obligatoria"))
                    .andExpect(jsonPath("$.fieldErrors.name").value("El nombre es obligatorio"));
        }

        @Test
        void addingAHolidayIsAudited() throws Exception {
            addHoliday("2030-05-20", "  Festivo de prueba  ").andExpect(status().isCreated());

            lastAudit("HOLIDAY_ADDED")
                    .andExpect(jsonPath("$.content[0].newValue").value("date=2030-05-20; name=Festivo de prueba"));
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.upcomingHolidays[?(@.date == '2030-05-20')].name",
                            contains("Festivo de prueba")));
        }
    }

    @Nested
    class RF39_MinimumCharge {

        @Test
        void administratorChangesTheMinimumCharge() throws Exception {
            putRates("minimum-charge", "{\"minimumCharge\": 2000}", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.minimumCharge").value(2000));

            // A motorcycle for 20 minutes: 1 hour at 1 200, below the new minimum
            enter("ABC12D");
            at("2026-12-09T10:20:00");
            vehicleStatus("ABC12D")
                    .andExpect(jsonPath("$.amountDue.charge.minimumApplied").value(true))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(2000));

            lastAudit("MINIMUM_CHARGE_UPDATED")
                    .andExpect(jsonPath("$.content[0].oldValue").value("minimumCharge=1500"))
                    .andExpect(jsonPath("$.content[0].newValue").value("minimumCharge=2000"));
        }

        @Test
        void theMinimumChargeCannotBeNegative() throws Exception {
            putRates("minimum-charge", "{\"minimumCharge\": -5}", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.minimumCharge").value("La tarifa mínima no puede ser negativa"));
        }
    }

    // ── RF-46 ───────────────────────────────────────────────────────

    @Nested
    class RF46_HistoryFilters {

        private ResultActions historyWith(String... params) throws Exception {
            var request = get("/entries").header("Authorization", operator);
            for (int i = 0; i < params.length; i += 2) {
                request.param(params[i], params[i + 1]);
            }
            return mvc.perform(request).andExpect(status().isOk());
        }

        @Test
        void filtersByVehicleType() throws Exception {
            enter("ABC123");
            enter("XYZ12A");

            historyWith("vehicleType", "MOTORCYCLE")
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].plate").value("XYZ12A"))
                    .andExpect(jsonPath("$.content[0].vehicleType").value("MOTORCYCLE"));
            historyWith("vehicleType", "CAR")
                    .andExpect(jsonPath("$.content[*].plate", contains("ABC123")));
        }

        @Test
        void filtersByStatus() throws Exception {
            paidCarThatLeft();
            enter("DEF456");

            historyWith("status", "ACTIVE").andExpect(jsonPath("$.content[*].plate", contains("DEF456")));
            historyWith("status", "CLOSED").andExpect(jsonPath("$.content[*].plate", contains("ABC123")));
            historyWith("status", "CANCELLED").andExpect(jsonPath("$.content", empty()));
        }

        @Test
        void filtersAddUpWithPlateAndDates() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            enter("XYZ12A");
            at("2026-12-09T09:30:00");
            enter("ABD456");

            // 09:00 in Bogotá is 14:00 UTC
            historyWith("plate", "AB", "vehicleType", "CAR", "from", "2026-12-09T14:00:00Z")
                    .andExpect(jsonPath("$.content[*].plate", contains("ABD456")));
            historyWith("plate", "AB", "vehicleType", "MOTORCYCLE")
                    .andExpect(jsonPath("$.content", empty()));
        }

        @Test
        void unknownValuesAreRejected() throws Exception {
            mvc.perform(get("/entries").param("vehicleType", "TRUCK").header("Authorization", operator))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Valor inválido para el parámetro 'vehicleType'"));
            mvc.perform(get("/entries").param("status", "LOST").header("Authorization", operator))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Valor inválido para el parámetro 'status'"));
        }
    }

    // ── RF-47 ───────────────────────────────────────────────────────

    @Nested
    class RF47_VehicleStatus {

        @Test
        void aVehicleInsideShowsItsSpaceEntryTimeAndWhatItWouldPayNow() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:05:00");

            vehicleStatus("abc-123")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.state").value("INSIDE"))
                    .andExpect(jsonPath("$.entry.space.code").value("C-01"))
                    .andExpect(jsonPath("$.entry.entryTime").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.checkedAt").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.minutesInside").value(125))
                    .andExpect(jsonPath("$.amountDue.kind").value("STAY"))
                    .andExpect(jsonPath("$.amountDue.chargedUntil").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.amountDue.charge.billedHours").value(3))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(9000))
                    .andExpect(jsonPath("$.amountPaid").value(0))
                    .andExpect(jsonPath("$.exitDeadline").value(nullValue()));
        }

        @Test
        void aVehicleThatPaidIsReadyToLeaveUntilTheDeadline() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());

            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.state").value("READY_TO_LEAVE"))
                    .andExpect(jsonPath("$.amountDue").value(nullValue()))
                    .andExpect(jsonPath("$.amountPaid").value(9000))
                    .andExpect(jsonPath("$.exitDeadline").value("2026-12-09T15:20:00Z"));

            // After the 15 minutes the time runs again
            at("2026-12-09T10:21:00");
            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.state").value("INSIDE"))
                    .andExpect(jsonPath("$.amountDue.kind").value("EXTRA"))
                    .andExpect(jsonPath("$.amountDue.chargedFrom").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(3000))
                    .andExpect(jsonPath("$.amountPaid").value(9000));
        }

        @Test
        void aVehicleThatLeftBeforePayingStillHoldsItsSpace() throws Exception {
            carThatLeftWithoutPaying();

            vehicleStatus("ABC123")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("AWAITING_PAYMENT"))
                    .andExpect(jsonPath("$.entry.space.code").value("C-01"))
                    .andExpect(jsonPath("$.entry.paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.entry.charge.amount").value(9000))
                    .andExpect(jsonPath("$.minutesInside").value(nullValue()))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(9000));
        }

        @Test
        void aVehicleThatPaidHasLeft() throws Exception {
            paidCarThatLeft();

            vehicleStatus("ABC123")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("LEFT"))
                    .andExpect(jsonPath("$.entry.exitTime").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.entry.payment.method").value("CASH"));
        }

        @Test
        void theLatestEntryIsShown() throws Exception {
            paidCarThatLeft();
            at("2026-12-09T11:00:00");
            enter("ABC123");

            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.state").value("INSIDE"))
                    .andExpect(jsonPath("$.entry.entryTime").value("2026-12-09T16:00:00Z"));
        }

        @Test
        void cancelledEntriesDoNotCount() throws Exception {
            Integer entryId = enter("ABC123");
            cancel(entryId, operator).andExpect(status().isOk());

            vehicleStatus("ABC123")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("No hay registros de la placa ABC123"));
        }

        @Test
        void unknownPlateReturns404AndInvalidPlate400() throws Exception {
            vehicleStatus("ZZZ999").andExpect(status().isNotFound());
            vehicleStatus("A1")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.plate").value("La placa debe tener entre 4 y 8 letras o números"));
        }

        @Test
        void requiresAuthentication() throws Exception {
            mvc.perform(get("/entries/vehicle-status/{plate}", "ABC123")).andExpect(status().isUnauthorized());
        }
    }

    // ── RF-48 to RF-50: reports ─────────────────────────────────────

    /**
     * Tuesday 1 and Wednesday 2 of December 2026, seen from the 9th:
     * <ul>
     *   <li>01: ABC123 (car) 08:00-10:05, pays 9 000 in cash; XYZ12A (motorcycle) 09:00-09:30, pays the
     *       minimum 1 500 by card.</li>
     *   <li>02: ABC123 08:30-09:00, pays 3 000 by transfer and the payment is voided; DEF456 comes in at 08:45
     *       and is cancelled; GHI789 comes in at 09:15 and is still inside.</li>
     * </ul>
     */
    private void twoDaysOfActivity() throws Exception {
        at("2026-12-01T08:00:00");
        enter("ABC123");
        at("2026-12-01T09:00:00");
        enter("XYZ12A");
        at("2026-12-01T09:30:00");
        payAndLeave("XYZ12A", "CARD");
        at("2026-12-01T10:05:00");
        payAndLeave("ABC123", "CASH");

        at("2026-12-02T08:30:00");
        enter("ABC123");
        at("2026-12-02T08:45:00");
        cancel(enter("DEF456"), operator).andExpect(status().isOk());
        at("2026-12-02T09:00:00");
        Integer voided = paymentId(payAndLeave("ABC123", "TRANSFER"));
        voidPayment(voided, admin, REASON).andExpect(status().isOk());
        at("2026-12-02T09:15:00");
        enter("GHI789");

        at("2026-12-09T10:00:00");
    }

    private ResultActions report(String name, String from, String to, String bearer) throws Exception {
        return mvc.perform(get("/reports/" + name).param("from", from).param("to", to).header("Authorization", bearer));
    }

    @Nested
    class RF48_IncomeReport {

        @Test
        void incomeByDayVehicleTypeAndPaymentMethodLeavingOutVoidedPayments() throws Exception {
            twoDaysOfActivity();

            report("income", "2026-12-01", "2026-12-02", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.from").value("2026-12-01"))
                    .andExpect(jsonPath("$.to").value("2026-12-02"))
                    .andExpect(jsonPath("$.timeZone").value("America/Bogota"))
                    .andExpect(jsonPath("$.total.amount").value(10500))
                    .andExpect(jsonPath("$.total.payments").value(2))
                    .andExpect(jsonPath("$.byVehicleType[0].vehicleType").value("CAR"))
                    .andExpect(jsonPath("$.byVehicleType[0].amount").value(9000))
                    .andExpect(jsonPath("$.byVehicleType[1].vehicleType").value("MOTORCYCLE"))
                    .andExpect(jsonPath("$.byVehicleType[1].amount").value(1500))
                    .andExpect(jsonPath("$.byPaymentMethod[0].method").value("CASH"))
                    .andExpect(jsonPath("$.byPaymentMethod[0].amount").value(9000))
                    .andExpect(jsonPath("$.byPaymentMethod[1].amount").value(1500))
                    .andExpect(jsonPath("$.byPaymentMethod[2].method").value("TRANSFER"))
                    .andExpect(jsonPath("$.byPaymentMethod[2].payments").value(0))
                    .andExpect(jsonPath("$.days.length()").value(2))
                    .andExpect(jsonPath("$.days[0].date").value("2026-12-01"))
                    .andExpect(jsonPath("$.days[0].amount").value(10500))
                    .andExpect(jsonPath("$.days[0].byVehicleType[1].amount").value(1500))
                    .andExpect(jsonPath("$.days[1].date").value("2026-12-02"))
                    .andExpect(jsonPath("$.days[1].amount").value(0))
                    .andExpect(jsonPath("$.voided.amount").value(3000))
                    .andExpect(jsonPath("$.voided.payments").value(1));
        }

        @Test
        void anotherPeriodHasNoIncome() throws Exception {
            twoDaysOfActivity();

            report("income", "2026-12-03", "2026-12-03", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total.amount").value(0))
                    .andExpect(jsonPath("$.days[0].payments").value(0));
        }

        @Test
        void thePeriodMustBeValid() throws Exception {
            report("income", "2026-12-05", "2026-12-01", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.from").value("La fecha inicial no puede ser posterior a la final"));
            report("income", "2026-12-10", "2026-12-11", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.from").value("La fecha inicial no puede ser futura"));
            report("income", "2025-01-01", "2026-12-09", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.to").value("El período no puede superar 366 días"));
            mvc.perform(get("/reports/income").param("to", "2026-12-09").header("Authorization", admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.from").value("La fecha inicial es obligatoria"));
            report("income", "01/12/2026", "2026-12-09", admin)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Valor inválido para el parámetro 'from'"));
        }

        @Test
        void onlyAdministratorsSeeReports() throws Exception {
            report("income", "2026-12-01", "2026-12-02", operator).andExpect(status().isForbidden());
            report("vehicles", "2026-12-01", "2026-12-02", operator).andExpect(status().isForbidden());
            report("occupancy", "2026-12-01", "2026-12-02", operator).andExpect(status().isForbidden());
            mvc.perform(get("/reports/income").param("from", "2026-12-01").param("to", "2026-12-02"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class RF49_VehiclesReport {

        @Test
        void countsAndDetailOfTheVehiclesServed() throws Exception {
            twoDaysOfActivity();

            report("vehicles", "2026-12-01", "2026-12-02", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalEntries").value(4))
                    .andExpect(jsonPath("$.uniqueVehicles").value(3))
                    .andExpect(jsonPath("$.cancelledEntries").value(1))
                    .andExpect(jsonPath("$.stillInside").value(1))
                    // (125 + 30 + 30) / 3
                    .andExpect(jsonPath("$.averageStayMinutes").value(62))
                    .andExpect(jsonPath("$.byVehicleType[0].vehicleType").value("CAR"))
                    .andExpect(jsonPath("$.byVehicleType[0].entries").value(3))
                    .andExpect(jsonPath("$.byVehicleType[0].uniqueVehicles").value(2))
                    .andExpect(jsonPath("$.byVehicleType[0].averageStayMinutes").value(78))
                    .andExpect(jsonPath("$.byVehicleType[0].percentage").value(75.0))
                    .andExpect(jsonPath("$.byVehicleType[1].entries").value(1))
                    .andExpect(jsonPath("$.byVehicleType[1].percentage").value(25.0))
                    .andExpect(jsonPath("$.days[0].entries").value(2))
                    .andExpect(jsonPath("$.days[0].byVehicleType[1].entries").value(1))
                    .andExpect(jsonPath("$.days[1].entries").value(2))
                    .andExpect(jsonPath("$.entries[*].plate", contains("ABC123", "XYZ12A", "ABC123", "GHI789")))
                    .andExpect(jsonPath("$.entries[0].space").value("C-01"))
                    .andExpect(jsonPath("$.entries[0].durationMinutes").value(125))
                    .andExpect(jsonPath("$.entries[0].amountCharged").value(9000))
                    .andExpect(jsonPath("$.entries[0].paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.entries[2].paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.entries[3].status").value("ACTIVE"))
                    .andExpect(jsonPath("$.entries[3].amountCharged").value(nullValue()))
                    .andExpect(jsonPath("$.entries[3].paymentStatus").value("NO_CHARGE"));
        }

        @Test
        void anEmptyPeriodHasNoAverage() throws Exception {
            report("vehicles", "2026-12-09", "2026-12-09", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalEntries").value(0))
                    .andExpect(jsonPath("$.averageStayMinutes").value(nullValue()))
                    .andExpect(jsonPath("$.byVehicleType[0].percentage").value(0.0))
                    .andExpect(jsonPath("$.entries", empty()));
        }
    }

    @Nested
    class RF50_OccupancyReport {

        @Test
        void peakHoursAndBusiestDays() throws Exception {
            twoDaysOfActivity();

            report("occupancy", "2026-12-01", "2026-12-02", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalSpaces").isNumber())
                    .andExpect(jsonPath("$.byHour.length()").value(24))
                    // 01: ABC123 all the hour and XYZ12A half of it; 02: GHI789 from 09:15
                    .andExpect(jsonPath("$.byHour[9].entries").value(2))
                    .andExpect(jsonPath("$.byHour[9].averageVehicles").value(1.13))
                    // the cancelled DEF456 does not count
                    .andExpect(jsonPath("$.byHour[8].entries").value(2))
                    .andExpect(jsonPath("$.byHour[8].averageVehicles").value(0.75))
                    .andExpect(jsonPath("$.byHour[15].averageVehicles").value(0.5))
                    .andExpect(jsonPath("$.byHour[3].averageVehicles").value(0.0))
                    .andExpect(jsonPath("$.peakHours", contains(9, 8, 10)))
                    .andExpect(jsonPath("$.days[0].entries").value(2))
                    .andExpect(jsonPath("$.days[0].peakVehicles").value(2))
                    .andExpect(jsonPath("$.days[0].peakHour").value(9))
                    .andExpect(jsonPath("$.days[1].entries").value(2))
                    .andExpect(jsonPath("$.days[1].peakVehicles").value(1))
                    .andExpect(jsonPath("$.days[1].peakHour").value(10))
                    .andExpect(jsonPath("$.busiestDays", contains("2026-12-01", "2026-12-02")))
                    .andExpect(jsonPath("$.byWeekday[1].dayOfWeek").value("TUESDAY"))
                    .andExpect(jsonPath("$.byWeekday[1].days").value(1))
                    .andExpect(jsonPath("$.byWeekday[1].averageEntries").value(2.0))
                    .andExpect(jsonPath("$.byWeekday[0].days").value(0))
                    .andExpect(jsonPath("$.busiestWeekday").value("TUESDAY"));
        }

        @Test
        void hoursAfterNowAreLeftOut() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:30:00");

            // 08:00-10:30 parked: hours 8 and 9 full, hour 10 is half over and full; later hours have not come yet
            report("occupancy", "2026-12-09", "2026-12-09", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.byHour[10].averageVehicles").value(1.0))
                    .andExpect(jsonPath("$.byHour[11].averageVehicles").value(0.0))
                    .andExpect(jsonPath("$.days[0].peakVehicles").value(1))
                    .andExpect(jsonPath("$.peakHours", contains(8, 9, 10)));
        }

        @Test
        void anEmptyPeriodHasNoPeaks() throws Exception {
            report("occupancy", "2026-12-09", "2026-12-09", admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.peakHours", empty()))
                    .andExpect(jsonPath("$.busiestDays", empty()))
                    .andExpect(jsonPath("$.busiestWeekday").value(nullValue()))
                    .andExpect(jsonPath("$.days[0].peakHour").value(nullValue()));
        }
    }

    @Nested
    class RF51_RF52_Export {

        private MvcResult export(String report, String format) throws Exception {
            return mvc.perform(get("/reports/{report}/export", report)
                            .param("from", "2026-12-01").param("to", "2026-12-02").param("format", format)
                            .header("Authorization", admin))
                    .andExpect(status().isOk())
                    .andReturn();
        }

        private String pdfText(byte[] pdf) throws Exception {
            PdfReader reader = new PdfReader(pdf);
            try {
                PdfTextExtractor extractor = new PdfTextExtractor(reader);
                StringBuilder text = new StringBuilder();
                for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                    text.append(extractor.getTextFromPage(page)).append('\n');
                }
                return text.toString();
            } finally {
                reader.close();
            }
        }

        @Test
        void incomeReportAsPdf() throws Exception {
            twoDaysOfActivity();

            MvcResult result = export("income", "pdf");

            assertThat(result.getResponse().getContentType()).isEqualTo("application/pdf");
            assertThat(result.getResponse().getHeader("Content-Disposition"))
                    .contains("attachment").contains("reporte-ingresos_2026-12-01_2026-12-02.pdf");
            byte[] pdf = result.getResponse().getContentAsByteArray();
            assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
            assertThat(pdfText(pdf))
                    .contains("Reporte de ingresos económicos")
                    .contains("Del 01/12/2026 al 02/12/2026")
                    .contains("Total recibido")
                    .contains("$ 10.500")
                    .contains("Efectivo");
        }

        @Test
        void incomeReportAsExcelKeepsNumbersAndDates() throws Exception {
            twoDaysOfActivity();

            MvcResult result = export("income", "XLSX");

            assertThat(result.getResponse().getContentType())
                    .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            assertThat(result.getResponse().getHeader("Content-Disposition"))
                    .contains("reporte-ingresos_2026-12-01_2026-12-02.xlsx");
            try (XSSFWorkbook workbook = new XSSFWorkbook(
                    new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
                assertThat(workbook.getSheetAt(0).getSheetName()).isEqualTo("Resumen");
                assertThat(workbook.getSheetAt(0).getRow(5).getCell(0).getStringCellValue()).isEqualTo("Total recibido");
                assertThat(workbook.getSheetAt(0).getRow(5).getCell(1).getNumericCellValue()).isEqualTo(10500);

                var days = workbook.getSheet("Ingresos por día");
                assertThat(days.getRow(0).getCell(1).getStringCellValue()).isEqualTo("Carros");
                assertThat(days.getRow(1).getCell(0).getLocalDateTimeCellValue().toLocalDate())
                        .isEqualTo(LocalDate.of(2026, 12, 1));
                assertThat(days.getRow(1).getCell(4).getNumericCellValue()).isEqualTo(10500);
                // Totals row after the two days
                assertThat(days.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Total");
                assertThat(days.getRow(3).getCell(4).getNumericCellValue()).isEqualTo(10500);

                assertThat(workbook.getSheet("Por forma de pago").getRow(1).getCell(0).getStringCellValue())
                        .isEqualTo("Efectivo");
            }
        }

        @Test
        void vehiclesReportAsExcelHasTheDetail() throws Exception {
            twoDaysOfActivity();

            try (XSSFWorkbook workbook = new XSSFWorkbook(
                    new ByteArrayInputStream(export("vehicles", "xlsx").getResponse().getContentAsByteArray()))) {
                var detail = workbook.getSheet("Detalle de vehículos");
                assertThat(detail.getLastRowNum()).isEqualTo(4);
                assertThat(detail.getRow(1).getCell(0).getStringCellValue()).isEqualTo("ABC123");
                assertThat(detail.getRow(1).getCell(3).getLocalDateTimeCellValue())
                        .isEqualTo(LocalDateTime.of(2026, 12, 1, 8, 0));
                assertThat(detail.getRow(1).getCell(6).getNumericCellValue()).isEqualTo(9000);
                assertThat(detail.getRow(4).getCell(4).getStringCellValue()).isEqualTo("Dentro");
            }
        }

        @Test
        void occupancyReportAsPdf() throws Exception {
            twoDaysOfActivity();

            assertThat(pdfText(export("occupancy", "pdf").getResponse().getContentAsByteArray()))
                    .contains("Reporte de ocupación")
                    .contains("Horas pico")
                    .contains("09:00, 08:00, 10:00")
                    .contains("Martes");
        }

        @Test
        void theFormatAndThePeriodAreChecked() throws Exception {
            mvc.perform(get("/reports/income/export").param("from", "2026-12-01").param("to", "2026-12-02")
                            .param("format", "csv").header("Authorization", admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.format").value("El formato debe ser pdf o xlsx"));
            mvc.perform(get("/reports/income/export").param("from", "2026-12-01").param("to", "2026-12-02")
                            .header("Authorization", admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.format").exists());
            mvc.perform(get("/reports/vehicles/export").param("from", "2026-12-05").param("to", "2026-12-01")
                            .param("format", "pdf").header("Authorization", admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.from").exists());
        }

        @Test
        void onlyAdministratorsExport() throws Exception {
            mvc.perform(get("/reports/income/export").param("from", "2026-12-01").param("to", "2026-12-02")
                            .param("format", "pdf").header("Authorization", operator))
                    .andExpect(status().isForbidden());
        }
    }

    // ── RF-53 ───────────────────────────────────────────────────────

    @Nested
    class RF53_ShiftClosing {

        private ResultActions currentShift(String bearer) throws Exception {
            return mvc.perform(get("/shifts/current").header("Authorization", bearer));
        }

        private ResultActions closeShift(String bearer, String body) throws Exception {
            return mvc.perform(post("/shifts/current/close")
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body));
        }

        private Integer closureId(ResultActions closing) throws Exception {
            return JsonPath.read(closing.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                    "$.id");
        }

        /**
         * The operator registers ABC123 at 08:00 and XYZ12A at 08:30, their exits at 09:00 (3 000, cash) and 09:10
         * (1 500, card; the administrator voids it), and DEF456 at 09:15, cancelled at once.
         */
        private void aMorningShift() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T08:30:00");
            enter("XYZ12A");
            at("2026-12-09T09:00:00");
            payAndLeave("ABC123", "CASH");
            at("2026-12-09T09:10:00");
            Integer card = paymentId(payAndLeave("XYZ12A", "CARD"));
            voidPayment(card, admin, REASON).andExpect(status().isOk());
            at("2026-12-09T09:15:00");
            cancel(enter("DEF456"), operator).andExpect(status().isOk());
            at("2026-12-09T10:00:00");
        }

        @Test
        void aNewOperatorHasNothingToClose() throws Exception {
            currentShift(operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.startedAt").value(nullValue()))
                    .andExpect(jsonPath("$.movements", empty()))
                    .andExpect(jsonPath("$.paymentCount").value(0));
            closeShift(operator, "{}")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("No hay movimientos en el turno para cerrar"));
        }

        @Test
        void theActiveShiftConsolidatesMovementsAndCharges() throws Exception {
            aMorningShift();

            currentShift(operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.startedAt").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.endedAt").value("2026-12-09T15:00:00Z"))
                    .andExpect(jsonPath("$.entries").value(2))
                    .andExpect(jsonPath("$.exits").value(2))
                    .andExpect(jsonPath("$.cancelledEntries").value(1))
                    .andExpect(jsonPath("$.entriesByVehicleType[0].entries").value(1))
                    .andExpect(jsonPath("$.paymentCount").value(1))
                    .andExpect(jsonPath("$.totalAmount").value(3000))
                    .andExpect(jsonPath("$.expectedCash").value(3000))
                    .andExpect(jsonPath("$.byPaymentMethod[1].method").value("CARD"))
                    .andExpect(jsonPath("$.byPaymentMethod[1].amount").value(0))
                    .andExpect(jsonPath("$.voidedPayments").value(1))
                    .andExpect(jsonPath("$.voidedAmount").value(1500))
                    .andExpect(jsonPath("$.movements[*].type",
                            contains("ENTRY", "ENTRY", "EXIT", "EXIT", "ENTRY")))
                    .andExpect(jsonPath("$.movements[2].plate").value("ABC123"))
                    .andExpect(jsonPath("$.movements[2].amountCharged").value(3000))
                    .andExpect(jsonPath("$.movements[4].cancelled").value(true))
                    .andExpect(jsonPath("$.payments[*].voided", contains(false, true)));
        }

        @Test
        void closingKeepsTheTotalsAndComparesTheCash() throws Exception {
            aMorningShift();

            closeShift(operator, "{\"cashCounted\": 2500, \"notes\": \"  Faltaron 500 en caja  \"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNumber())
                    .andExpect(jsonPath("$.operator.name").value("Operator"))
                    .andExpect(jsonPath("$.startedAt").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.closedAt").value("2026-12-09T15:00:00Z"))
                    .andExpect(jsonPath("$.entries").value(2))
                    .andExpect(jsonPath("$.exits").value(2))
                    .andExpect(jsonPath("$.cancelledEntries").value(1))
                    .andExpect(jsonPath("$.payments").value(1))
                    .andExpect(jsonPath("$.totalAmount").value(3000))
                    .andExpect(jsonPath("$.cashAmount").value(3000))
                    .andExpect(jsonPath("$.cardAmount").value(0))
                    .andExpect(jsonPath("$.cashCounted").value(2500))
                    .andExpect(jsonPath("$.cashDifference").value(-500))
                    .andExpect(jsonPath("$.notes").value("Faltaron 500 en caja"))
                    .andExpect(jsonPath("$.detail.movements.length()").value(5));
        }

        @Test
        void theNextShiftStartsAtTheClosing() throws Exception {
            aMorningShift();
            closeShift(operator, "{}").andExpect(status().isCreated());

            currentShift(operator)
                    .andExpect(jsonPath("$.startedAt").value("2026-12-09T15:00:00Z"))
                    .andExpect(jsonPath("$.movements", empty()));
            closeShift(operator, "{}").andExpect(status().isConflict());

            at("2026-12-09T10:30:00");
            enter("GHI789");
            at("2026-12-09T11:00:00");
            closeShift(operator, "{}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.startedAt").value("2026-12-09T15:00:00Z"))
                    .andExpect(jsonPath("$.entries").value(1))
                    .andExpect(jsonPath("$.cashCounted").value(nullValue()))
                    .andExpect(jsonPath("$.cashDifference").value(nullValue()));
        }

        @Test
        void onlyTheMovementsOfTheOperatorCount() throws Exception {
            enter("ABC123");
            mvc.perform(post("/entries").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"plate\": \"XYZ789\"}"))
                    .andExpect(status().isCreated());

            currentShift(operator).andExpect(jsonPath("$.movements[*].plate", contains("ABC123")));
        }

        @Test
        void theClosingDoesNotChangeWhenAPaymentIsVoidedLater() throws Exception {
            Integer entryId = parkedCar();
            Integer paymentId = paymentId(pay(entryId, "CASH"));
            exit("ABC123").andExpect(status().isOk());
            Integer closureId = closureId(closeShift(operator, "{}"));
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            mvc.perform(get("/shifts/closures/{id}", closureId).header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalAmount").value(9000))
                    .andExpect(jsonPath("$.cashAmount").value(9000))
                    .andExpect(jsonPath("$.detail.payments[0].voided").value(true));
        }

        @Test
        void operatorsSeeTheirClosingsAndAdministratorsSeeAll() throws Exception {
            enter("ABC123");
            String body = closeShift(operator, "{}").andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            Integer operatorId = JsonPath.read(body, "$.operator.id");
            mvc.perform(post("/entries").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"plate\": \"XYZ789\"}"))
                    .andExpect(status().isCreated());
            Integer adminClosure = closureId(closeShift(admin, "{}"));

            mvc.perform(get("/shifts/closures").header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].operator.id", contains(operatorId)))
                    .andExpect(jsonPath("$.content[0].detail").value(nullValue()));
            mvc.perform(get("/shifts/closures/{id}", adminClosure).header("Authorization", operator))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Cierre de turno no encontrado"));
            mvc.perform(get("/shifts/closures").param("operatorId", operatorId.toString()).header("Authorization", admin))
                    .andExpect(jsonPath("$.totalElements").value(1));
            mvc.perform(get("/shifts/closures/{id}", adminClosure).header("Authorization", admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.detail.movements[0].plate").value("XYZ789"));
        }

        @Test
        void theClosingIsAudited() throws Exception {
            enter("ABC123");
            Integer closureId = closureId(closeShift(operator, "{\"cashCounted\": 0}"));

            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'SHIFT_CLOSED' AND entity_type = 'SHIFT_CLOSURE'"
                            + " AND entity_id = ? AND actor_email = ?",
                    Integer.class, closureId.toString(), operatorEmail)).isEqualTo(1);
        }

        @Test
        void theClosingCanBeHandedInAsPdfOrExcel() throws Exception {
            aMorningShift();
            Integer closureId = closureId(closeShift(operator, "{\"cashCounted\": 2500}"));

            MvcResult pdf = mvc.perform(get("/shifts/closures/{id}/export", closureId).param("format", "pdf")
                            .header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(pdf.getResponse().getHeader("Content-Disposition"))
                    .contains("cierre-turno_%d_2026-12-09.pdf".formatted(closureId));
            PdfReader reader = new PdfReader(pdf.getResponse().getContentAsByteArray());
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            reader.close();
            assertThat(text).contains("Cierre de turno").contains("Efectivo esperado").contains("$ 3.000")
                    .contains("$ -500");

            MvcResult excel = mvc.perform(get("/shifts/closures/{id}/export", closureId).param("format", "xlsx")
                            .header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andReturn();
            try (XSSFWorkbook workbook = new XSSFWorkbook(
                    new ByteArrayInputStream(excel.getResponse().getContentAsByteArray()))) {
                assertThat(workbook.getSheet("Movimientos").getLastRowNum()).isEqualTo(5);
            }
        }

        @Test
        void theCashAndNotesAreChecked() throws Exception {
            enter("ABC123");

            closeShift(operator, "{\"cashCounted\": -1}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.cashCounted").value("El efectivo contado no puede ser negativo"));
            closeShift(operator, "{\"notes\": \"%s\"}".formatted("x".repeat(501)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.notes").exists());
        }

        @Test
        void requiresAuthentication() throws Exception {
            mvc.perform(get("/shifts/current")).andExpect(status().isUnauthorized());
            mvc.perform(post("/shifts/current/close")).andExpect(status().isUnauthorized());
        }
    }

    // ── Cancelling a mistaken entry ─────────────────────────────────

    @Nested
    class CancelEntry {

        @Test
        void aMistakenEntryEndsWithoutChargeAndFreesItsSpace() throws Exception {
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:02:00");

            cancel(entryId, operator)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.exitTime").value("2026-12-09T15:02:00Z"))
                    .andExpect(jsonPath("$.charge").value(nullValue()))
                    .andExpect(jsonPath("$.paymentStatus").value("NO_CHARGE"));

            space("C-01").andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"));
            mvc.perform(get("/entries/active").header("Authorization", operator))
                    .andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void theCancellationIsAuditedWithItsReason() throws Exception {
            Integer entryId = enter("ABC123");
            cancel(entryId, operator).andExpect(status().isOk());

            mvc.perform(get("/audit-log?action=VEHICLE_ENTRY_CANCELLED&entityId=" + entryId)
                            .header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].actorEmail").value(operatorEmail))
                    .andExpect(jsonPath("$.content[0].oldValue").value("plate=ABC123; space=C-01; status=ACTIVE"))
                    .andExpect(jsonPath("$.content[0].newValue").value(
                            "plate=ABC123; space=C-01; status=CANCELLED; spaceReleased=true;"
                                    + " reason=La cámara leyó mal la placa"));
        }

        @Test
        void thePlateCanEnterAgain() throws Exception {
            Integer entryId = enter("ABC123");
            cancel(entryId, operator).andExpect(status().isOk());

            enter("ABC123");
        }

        @Test
        void operatorsHaveFifteenMinutesAndAdministratorsAlways() throws Exception {
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:16:00");

            cancel(entryId, operator)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Solo se puede cancelar un ingreso en los primeros 15 minutos;"
                            + " después debe hacerlo un administrador o registrarse la salida"));
            cancel(entryId, admin).andExpect(status().isOk());
        }

        @Test
        void aPaidEntryCannotBeCancelled() throws Exception {
            Integer entryId = parkedCar();
            Integer paymentId = paymentId(pay(entryId, "CASH"));

            cancel(entryId, admin)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(
                            "El ingreso tiene pagos registrados; anúlalos antes de cancelarlo"));

            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());
            cancel(entryId, admin).andExpect(status().isOk());
        }

        @Test
        void aVehicleThatLeftCannotHaveItsEntryCancelled() throws Exception {
            Integer entryId = paidCarThatLeft();

            cancel(entryId, admin)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(
                            "El ingreso de ABC123 ya no está activo: el vehículo ya salió o el ingreso fue cancelado"));
        }

        @Test
        void aCancelledEntryHasNothingToPay() throws Exception {
            Integer entryId = enter("ABC123");
            cancel(entryId, operator).andExpect(status().isOk());

            pay(entryId, "CASH")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(
                            "Este ingreso no tiene cobro: fue cancelado o se cerró antes de que existieran las tarifas"));
        }

        @Test
        void theReasonIsRequired() throws Exception {
            Integer entryId = enter("ABC123");

            mvc.perform(post("/entries/{entryId}/cancel", entryId)
                            .header("Authorization", operator)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\": \" \"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").exists());
        }

        @Test
        void unknownEntryReturns404() throws Exception {
            cancel(999999, admin).andExpect(status().isNotFound());
        }
    }

    // ── RF-56: pay before leaving ───────────────────────────────────

    @Nested
    class RF56_PayBeforeExit {

        @Test
        void theExitWaitsForThePaymentAndSaysHowMuchIsDue() throws Exception {
            parkedCar();

            exit("ABC123")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El vehículo ABC123 debe pagar $ 9.000 antes de salir"));

            vehicleStatus("ABC123").andExpect(jsonPath("$.state").value("INSIDE"));
            space("C-01").andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value("ABC123"));
        }

        @Test
        void aPaidVehicleLeavesWithinTheFifteenMinutes() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH")
                    .andExpect(jsonPath("$.kind").value("STAY"))
                    .andExpect(jsonPath("$.chargedFrom").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.chargedUntil").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.exitDeadline").value("2026-12-09T15:20:00Z"));

            at("2026-12-09T10:20:00");
            exit("ABC123")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CLOSED"))
                    .andExpect(jsonPath("$.exitTime").value("2026-12-09T15:20:00Z"))
                    .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.amountPaid").value(9000));

            space("C-01").andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"));
            mvc.perform(get("/audit-log").param("action", "VEHICLE_EXIT_REGISTERED")
                            .param("entityId", String.valueOf(entryId)).header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].newValue").value("plate=ABC123; space=C-01; status=CLOSED;"
                            + " durationMinutes=140; amountPaid=9000; spaceReleased=true; source=MANUAL"));
        }

        @Test
        void afterTheFifteenMinutesTheExtraTimeIsChargedAndGivesANewDeadline() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());

            at("2026-12-09T10:21:00");
            exit("ABC123")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El vehículo ABC123 superó los 15 minutos para salir"
                            + " después de pagar; debe pagar $ 3.000 de tiempo adicional"));

            pay(entryId, "CARD")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.kind").value("EXTRA"))
                    .andExpect(jsonPath("$.chargedFrom").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.chargedUntil").value("2026-12-09T15:21:00Z"))
                    .andExpect(jsonPath("$.amount").value(3000))
                    .andExpect(jsonPath("$.exitDeadline").value("2026-12-09T15:36:00Z"));

            at("2026-12-09T10:30:00");
            exit("ABC123").andExpect(status().isOk()).andExpect(jsonPath("$.amountPaid").value(12000));
            history("ABC123")
                    .andExpect(jsonPath("$.content[0].charge.amount").value(9000))
                    .andExpect(jsonPath("$.content[0].amountPaid").value(12000))
                    .andExpect(jsonPath("$.content[0].payment.kind").value("EXTRA"));
        }

        @Test
        void theExtraTimeHasNoMinimumCharge() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC12D");
            at("2026-12-09T10:05:00");
            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(3600));

            // 10 minutes past the deadline: 1 hour at 1 200, below the 1 500 minimum
            at("2026-12-09T10:30:00");
            pay(entryId, "CASH")
                    .andExpect(jsonPath("$.kind").value("EXTRA"))
                    .andExpect(jsonPath("$.amount").value(1200));
        }

        @Test
        void aPaymentWithinTheFifteenMinutesIsRejected() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());

            at("2026-12-09T10:15:00");
            pay(entryId, "CASH").andExpect(status().isConflict());
        }

        @Test
        void voidingTheExtraPaymentBringsBackWhatIsDue() throws Exception {
            Integer entryId = parkedCar();
            pay(entryId, "CASH").andExpect(status().isCreated());
            at("2026-12-09T10:21:00");
            Integer extra = paymentId(pay(entryId, "CASH"));

            voidPayment(extra, admin, REASON).andExpect(status().isOk());

            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.state").value("INSIDE"))
                    .andExpect(jsonPath("$.amountDue.kind").value("EXTRA"))
                    .andExpect(jsonPath("$.amountPaid").value(9000));
            exit("ABC123").andExpect(status().isConflict());
        }
    }
}
