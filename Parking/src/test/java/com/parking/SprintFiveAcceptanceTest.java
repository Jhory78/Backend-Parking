package com.parking;

import com.jayway.jsonpath.JsonPath;
import com.parking.application.port.in.SynchronizeEntryBarrierUseCase;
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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Acceptance tests for the Sprint 5 payment stories (RF-31 to RF-34) and for cancelling a mistaken entry.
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

    /** A car that stays from 08:00 to 10:05 in C-01: 3 hours at 3 000. */
    private Integer parkedCarThatLeft() throws Exception {
        at("2026-12-09T08:00:00");
        Integer entryId = enter("ABC123");
        at("2026-12-09T10:05:00");
        exit("ABC123").andExpect(status().isOk());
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
            Integer entryId = parkedCarThatLeft();
            Integer paymentId = paymentId(pay(entryId, "CASH"));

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
            Integer entryId = parkedCarThatLeft();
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
            Integer paymentId = paymentId(pay(parkedCarThatLeft(), "CASH"));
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
        void theEntryIsPendingAgainAndCanBePaidAgain() throws Exception {
            Integer entryId = parkedCarThatLeft();
            Integer firstPayment = paymentId(pay(entryId, "CASH"));
            voidPayment(firstPayment, admin, REASON).andExpect(status().isOk());

            history("ABC123")
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.content[0].payment").value(nullValue()));

            Integer secondPayment = paymentId(pay(entryId, "TRANSFER"));

            assertThat(secondPayment).isNotEqualTo(firstPayment);
            history("ABC123")
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.content[0].payment.id").value(secondPayment))
                    .andExpect(jsonPath("$.content[0].payment.method").value("TRANSFER"));
        }

        @Test
        void aValidPaymentStillBlocksASecondOne() throws Exception {
            Integer entryId = parkedCarThatLeft();
            pay(entryId, "CASH").andExpect(status().isCreated());

            pay(entryId, "CARD")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El cobro de este ingreso ya fue pagado"));
        }

        @Test
        void aPaymentIsVoidedOnce() throws Exception {
            Integer paymentId = paymentId(pay(parkedCarThatLeft(), "CASH"));
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            voidPayment(paymentId, admin, REASON)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El pago %d ya fue anulado".formatted(paymentId)));
        }

        @Test
        void theReasonIsRequired() throws Exception {
            Integer paymentId = paymentId(pay(parkedCarThatLeft(), "CASH"));

            voidPayment(paymentId, admin, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").value("El motivo es obligatorio"));
            voidPayment(paymentId, admin, "Mal")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.reason").value("El motivo debe tener entre 5 y 255 caracteres"));
        }

        @Test
        void onlyAdministratorsCanVoidPayments() throws Exception {
            Integer paymentId = paymentId(pay(parkedCarThatLeft(), "CASH"));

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
            Integer entryId = parkedCarThatLeft();
            Integer paymentId = paymentId(pay(entryId, "CASH"));
            at("2026-12-09T11:00:00");
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            mvc.perform(get("/audit-log?action=PAYMENT_VOIDED&entityId=" + paymentId).header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].actorEmail").value("admin@parking.com"))
                    .andExpect(jsonPath("$.content[0].entityType").value("PAYMENT"))
                    .andExpect(jsonPath("$.content[0].oldValue").value(
                            ("status=PAID; entryId=%d; plate=ABC123; amount=9000; method=CASH;"
                                    + " paidAt=2026-12-09T15:05:00Z; registeredBy=%s").formatted(entryId, operatorEmail)))
                    .andExpect(jsonPath("$.content[0].newValue").value(
                            "status=VOIDED; voidedAt=2026-12-09T16:00:00Z; reason=" + REASON));
        }
    }

    // ── RF-34 ───────────────────────────────────────────────────────

    @Nested
    class RF34_FreeTheSpaceOnPayment {

        @Test
        void theSpaceStaysTakenAfterTheExitAndIsFreedByThePayment() throws Exception {
            Integer entryId = parkedCarThatLeft();

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("OCCUPIED"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value("ABC123"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".awaitingPayment").value(true));

            pay(entryId, "CASH").andExpect(status().isCreated());

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("AVAILABLE"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".awaitingPayment").value(false))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value(nullValue()))
                    .andExpect(jsonPath(spaceJson("C-01") + ".occupiedSince").value(nullValue()));
        }

        @Test
        void theExitIsPushedInRealTimeAsAwaitingPayment() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            MvcResult stream = mvc.perform(get("/spaces/stream")
                            .header("Authorization", operator)
                            .accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted())
                    .andReturn();

            at("2026-12-09T10:05:00");
            exit("ABC123").andExpect(status().isOk());

            assertThat(new String(stream.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                    .contains("\"code\":\"C-01\",\"vehicleType\":\"CAR\",\"status\":\"OCCUPIED\",\"currentPlate\":\"ABC123\"")
                    .contains("\"awaitingPayment\":true");
        }

        @Test
        void thePaymentIsPushedInRealTime() throws Exception {
            Integer entryId = parkedCarThatLeft();
            MvcResult stream = mvc.perform(get("/spaces/stream")
                            .header("Authorization", operator)
                            .accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted())
                    .andReturn();

            pay(entryId, "CASH").andExpect(status().isCreated());

            assertThat(new String(stream.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                    .contains("\"code\":\"C-01\",\"vehicleType\":\"CAR\",\"status\":\"AVAILABLE\",\"currentPlate\":null");
        }

        @Test
        void thePaymentUnblocksTheBarrier() throws Exception {
            jdbc.update("UPDATE parking_spaces SET status = 'OCCUPIED' WHERE code <> 'C-20'");
            synchronizeEntryBarrier.synchronizeEntryBarrier();
            Integer entryId = enter("ABC123");
            at("2026-12-09T11:00:00");
            exit("ABC123").andExpect(status().isOk());

            mvc.perform(get("/spaces/occupancy").header("Authorization", operator))
                    .andExpect(jsonPath("$.entryBlocked").value(true));

            pay(entryId, "CASH").andExpect(status().isCreated());

            mvc.perform(get("/spaces/occupancy").header("Authorization", operator))
                    .andExpect(jsonPath("$.entryBlocked").value(false));
        }

        @Test
        void theSameCarCanComeBackBeforePayingAndGetsAnotherSpace() throws Exception {
            Integer firstStay = parkedCarThatLeft();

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
        void paymentAfterAVoidDoesNotFreeTheSpaceOfAnotherVehicle() throws Exception {
            Integer entryId = parkedCarThatLeft();
            Integer paymentId = paymentId(pay(entryId, "CASH"));
            enter("XYZ789");
            voidPayment(paymentId, admin, REASON).andExpect(status().isOk());

            pay(entryId, "CARD").andExpect(status().isCreated());

            space("C-01")
                    .andExpect(jsonPath(spaceJson("C-01") + ".status").value("OCCUPIED"))
                    .andExpect(jsonPath(spaceJson("C-01") + ".currentPlate").value("XYZ789"));
        }

        @Test
        void aVehicleThatLeftWithoutPayingCanBeFreedByHand() throws Exception {
            Integer entryId = parkedCarThatLeft();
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
        void aVehicleThatLeftCannotHaveItsEntryCancelled() throws Exception {
            Integer entryId = parkedCarThatLeft();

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
}
