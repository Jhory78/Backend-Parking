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
import org.springframework.test.web.servlet.ResultActions;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Acceptance tests for the Sprint 4 rate and charge stories (RF-25 to RF-30).
 * <p>
 * The clock is mocked so each test decides when vehicles enter and leave. Rates come from the V7
 * migration: car 3 000 / 3 500 / 4 000, motorcycle 1 200 / 1 500 / 1 800 (standard / night / holiday),
 * night from 19:00 to 06:00 in Bogotá, minimum charge 1 500.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SprintFourAcceptanceTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"");
    private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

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
        // A Wednesday that is not a holiday, by day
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

    /** A car that stays from 08:00 to 10:05: 3 hours at 3 000. */
    private Integer parkedCarThatLeft() throws Exception {
        at("2026-12-09T08:00:00");
        Integer entryId = enter("ABC123");
        at("2026-12-09T10:05:00");
        exit("ABC123").andExpect(status().isOk());
        return entryId;
    }

    // ── RF-25, RF-26 ────────────────────────────────────────────────

    @Nested
    class RF25_RF26_ExitTimeAndStayDuration {

        @Test
        void exitRecordsItsTimeAndTheMinutesOfTheStay() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T09:35:00");

            exit("ABC123")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.exitTime").value("2026-12-09T14:35:00Z"))
                    .andExpect(jsonPath("$.durationMinutes").value(95))
                    .andExpect(jsonPath("$.status").value("CLOSED"));
        }
    }

    // ── RF-27 ───────────────────────────────────────────────────────

    @Nested
    class RF27_CurrentRate {

        @Test
        void showsEveryRateTheNightRangeAndTheMinimum() throws Exception {
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rates[0].vehicleType").value("CAR"))
                    .andExpect(jsonPath("$.rates[0].standard").value(3000))
                    .andExpect(jsonPath("$.rates[0].night").value(3500))
                    .andExpect(jsonPath("$.rates[0].holiday").value(4000))
                    .andExpect(jsonPath("$.rates[1].vehicleType").value("MOTORCYCLE"))
                    .andExpect(jsonPath("$.rates[1].standard").value(1200))
                    .andExpect(jsonPath("$.nightStart").value("19:00"))
                    .andExpect(jsonPath("$.nightEnd").value("06:00"))
                    .andExpect(jsonPath("$.minimumCharge").value(1500))
                    .andExpect(jsonPath("$.timeZone").value("America/Bogota"));
        }

        @Test
        void saysWhichRateAppliesNow() throws Exception {
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.applicableNow").value("STANDARD"));

            at("2026-12-09T21:00:00");
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.applicableNow").value("NIGHT"));

            at("2026-12-25T21:00:00");
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.applicableNow").value("HOLIDAY"));
        }

        @Test
        void listsTheUpcomingHolidays() throws Exception {
            mvc.perform(get("/rates").header("Authorization", operator))
                    .andExpect(jsonPath("$.upcomingHolidays[0].date").value("2026-12-25"))
                    .andExpect(jsonPath("$.upcomingHolidays[0].name").value("Navidad"))
                    .andExpect(jsonPath("$.upcomingHolidays[1].date").value("2027-01-01"));
        }

        @Test
        void requiresAuthentication() throws Exception {
            mvc.perform(get("/rates")).andExpect(status().isUnauthorized());
        }
    }

    // ── RF-28 ───────────────────────────────────────────────────────

    @Nested
    class RF28_AmountToPay {

        @Test
        void everyStartedHourIsChargedAtTheStandardRate() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:05:00");

            exit("ABC123")
                    .andExpect(jsonPath("$.charge.rateType").value("STANDARD"))
                    .andExpect(jsonPath("$.charge.hourlyRate").value(3000))
                    .andExpect(jsonPath("$.charge.billedHours").value(3))
                    .andExpect(jsonPath("$.charge.minimumApplied").value(false))
                    .andExpect(jsonPath("$.charge.amount").value(9000));
        }

        @Test
        void shortStaysPayTheMinimum() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC12D");
            at("2026-12-09T08:20:00");

            exit("ABC12D")
                    .andExpect(jsonPath("$.vehicleType").value("MOTORCYCLE"))
                    .andExpect(jsonPath("$.charge.hourlyRate").value(1200))
                    .andExpect(jsonPath("$.charge.billedHours").value(1))
                    .andExpect(jsonPath("$.charge.minimumApplied").value(true))
                    .andExpect(jsonPath("$.charge.amount").value(1500));
        }

        @Test
        void leavingAtNightPaysTheNightRateForTheWholeStay() throws Exception {
            at("2026-12-09T17:00:00");
            enter("ABC123");
            at("2026-12-09T19:30:00");

            exit("ABC123")
                    .andExpect(jsonPath("$.charge.rateType").value("NIGHT"))
                    .andExpect(jsonPath("$.charge.amount").value(3 * 3500));
        }

        @Test
        void leavingOnAHolidayPaysTheHolidayRate() throws Exception {
            at("2026-12-24T22:00:00");
            enter("ABC123");
            at("2026-12-25T01:00:00");

            exit("ABC123")
                    .andExpect(jsonPath("$.charge.rateType").value("HOLIDAY"))
                    .andExpect(jsonPath("$.charge.amount").value(3 * 4000));
        }
    }

    // ── RF-29 ───────────────────────────────────────────────────────

    @Nested
    class RF29_ChargeSummary {

        @Test
        void exitReturnsTheSummaryToShowBeforeThePayment() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:05:00");

            exit("ABC123")
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.space.code").exists())
                    .andExpect(jsonPath("$.entryTime").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.exitTime").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.durationMinutes").value(125))
                    .andExpect(jsonPath("$.charge.amount").value(9000));
        }

        @Test
        void vehiclesInsideHaveNoChargeYet() throws Exception {
            enter("ABC123");

            mvc.perform(get("/entries/active").header("Authorization", operator))
                    .andExpect(jsonPath("$[0].charge").value(nullValue()));
        }

        @Test
        void historyKeepsTheChargeOfEachStay() throws Exception {
            parkedCarThatLeft();

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].charge.amount").value(9000));
        }
    }

    // ── RF-30 ───────────────────────────────────────────────────────

    @Nested
    class RF30_RegisterPayment {

        @Test
        void registersThePlateTheCalculatedAmountAndTheMethod() throws Exception {
            Integer entryId = parkedCarThatLeft();
            at("2026-12-09T10:07:00");

            pay(entryId, "CASH")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNumber())
                    .andExpect(jsonPath("$.entryId").value(entryId))
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.amount").value(9000))
                    .andExpect(jsonPath("$.method").value("CASH"))
                    .andExpect(jsonPath("$.paidAt").value("2026-12-09T15:07:00Z"))
                    .andExpect(jsonPath("$.registeredBy.name").value("Operator"));
        }

        @Test
        void aStayIsPaidOnlyOnce() throws Exception {
            Integer entryId = parkedCarThatLeft();
            pay(entryId, "CARD").andExpect(status().isCreated());

            pay(entryId, "CASH")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El cobro de este ingreso ya fue pagado"));
        }

        @Test
        void vehiclesInsideCannotPayYet() throws Exception {
            Integer entryId = enter("ABC123");

            pay(entryId, "CASH")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(
                            "El vehículo ABC123 aún no registra su salida; registra la salida antes del pago"));
        }

        @Test
        void entriesClosedBeforeRatesExistedHaveNothingToPay() throws Exception {
            Integer entryId = parkedCarThatLeft();
            jdbc.update("UPDATE vehicle_entries SET rate_type = NULL, hourly_rate = NULL, billed_hours = NULL,"
                    + " minimum_applied = NULL, amount_due = NULL WHERE id = ?", entryId);

            pay(entryId, "CASH").andExpect(status().isConflict());
        }

        @Test
        void unknownEntryIsNotFound() throws Exception {
            pay(999999, "CASH").andExpect(status().isNotFound());
        }

        @Test
        void methodIsRequiredAndMustBeKnown() throws Exception {
            Integer entryId = parkedCarThatLeft();

            mvc.perform(post("/payments")
                            .header("Authorization", operator)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"entryId\": %d}".formatted(entryId)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.method").value("El método de pago es obligatorio"));
            pay(entryId, "BITCOIN").andExpect(status().isBadRequest());
        }

        @Test
        void paymentIsAudited() throws Exception {
            Integer entryId = parkedCarThatLeft();
            Integer paymentId = JsonPath.read(pay(entryId, "TRANSFER").andReturn().getResponse().getContentAsString(),
                    "$.id");

            mvc.perform(get("/audit-log?action=PAYMENT_REGISTERED&entityId=" + paymentId)
                            .header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].actorEmail").value(operatorEmail))
                    .andExpect(jsonPath("$.content[0].newValue").value(
                            "entryId=%d; plate=ABC123; amount=9000; method=TRANSFER; space=C-01; spaceReleased=true"
                                    .formatted(entryId)));
        }

        @Test
        void requiresAuthentication() throws Exception {
            mvc.perform(post("/payments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"entryId\": 1, \"method\": \"CASH\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ── RF-30: estado de pago en EntryResponse ──────────────────────

    @Nested
    class RF30_PaymentStatus {

        @Test
        void vehiclesInsideHaveNothingToPay() throws Exception {
            enter("ABC123");

            mvc.perform(get("/entries/active").header("Authorization", operator))
                    .andExpect(jsonPath("$[0].paymentStatus").value("NO_CHARGE"))
                    .andExpect(jsonPath("$[0].payment").value(nullValue()));
            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("NO_CHARGE"));
        }

        @Test
        void theExitLeavesTheChargePending() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:05:00");

            exit("ABC123")
                    .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.payment").value(nullValue()));
            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.content[0].payment").value(nullValue()));
        }

        @Test
        void historyShowsHowWhenAndByWhomTheChargeWasPaid() throws Exception {
            Integer entryId = parkedCarThatLeft();
            at("2026-12-09T10:07:00");
            Integer paymentId = JsonPath.read(pay(entryId, "CARD").andReturn().getResponse().getContentAsString(),
                    "$.id");

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.content[0].payment.id").value(paymentId))
                    .andExpect(jsonPath("$.content[0].payment.method").value("CARD"))
                    .andExpect(jsonPath("$.content[0].payment.paidAt").value("2026-12-09T15:07:00Z"))
                    .andExpect(jsonPath("$.content[0].payment.registeredBy.name").value("Operator"));
        }

        @Test
        void eachEntryOfThePageGetsItsOwnStatus() throws Exception {
            at("2026-12-09T08:00:00");
            Integer paidId = enter("ABC123");
            Integer pendingId = enter("XYZ789");
            enter("DEF456");
            at("2026-12-09T09:00:00");
            exit("ABC123").andExpect(status().isOk());
            exit("XYZ789").andExpect(status().isOk());
            pay(paidId, "CASH").andExpect(status().isCreated());

            mvc.perform(get("/entries").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[?(@.id == %d)].paymentStatus".formatted(paidId)).value("PAID"))
                    .andExpect(jsonPath("$.content[?(@.id == %d)].paymentStatus".formatted(pendingId))
                            .value("PENDING"))
                    .andExpect(jsonPath("$.content[?(@.plate == 'DEF456')].paymentStatus").value("NO_CHARGE"));
        }

        @Test
        void entriesClosedBeforeRatesExistedHaveNoCharge() throws Exception {
            Integer entryId = parkedCarThatLeft();
            jdbc.update("UPDATE vehicle_entries SET rate_type = NULL, hourly_rate = NULL, billed_hours = NULL,"
                    + " minimum_applied = NULL, amount_due = NULL WHERE id = ?", entryId);

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("NO_CHARGE"));
        }
    }
}
