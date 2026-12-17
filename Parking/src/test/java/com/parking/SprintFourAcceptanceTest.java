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

import java.sql.Timestamp;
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
 * Acceptance tests for the Sprint 4 rate and charge stories (RF-25 to RF-30), with the payment before the exit
 * of RF-56: the vehicle pays while still inside and then leaves.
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

    private ResultActions vehicleStatus(String plate) throws Exception {
        return mvc.perform(get("/entries/vehicle-status/" + plate).header("Authorization", operator));
    }

    /** RF-56: a car enters at 08:00, pays at 10:05 (3 hours at 3 000) and leaves at once. */
    private Integer paidCarThatLeft() throws Exception {
        at("2026-12-09T08:00:00");
        Integer entryId = enter("ABC123");
        at("2026-12-09T10:05:00");
        pay(entryId, "CASH").andExpect(status().isCreated());
        exit("ABC123").andExpect(status().isOk());
        return entryId;
    }

    /**
     * A car that left before RF-56 (exit first, payment later) and did not pay: its exit at 10:05 calculated
     * 3 hours at 3 000 and its space waits for the payment. Written straight to the database, as old data.
     *
     * @param charged false for a stay closed before rates existed: no charge at all.
     */
    private Integer carThatLeftWithoutPaying(boolean charged) throws Exception {
        at("2026-12-09T08:00:00");
        Integer entryId = enter("ABC123");
        Timestamp exitTime = Timestamp.from(LocalDateTime.parse("2026-12-09T10:05:00").atZone(BOGOTA).toInstant());
        if (charged) {
            jdbc.update("UPDATE vehicle_entries SET status = 'CLOSED', active_plate = NULL, exit_time = ?,"
                    + " rate_type = 'STANDARD', hourly_rate = 3000, billed_hours = 3, minimum_applied = FALSE,"
                    + " amount_due = 9000 WHERE id = ?", exitTime, entryId);
            jdbc.update("UPDATE parking_spaces SET awaiting_payment = TRUE WHERE current_plate = 'ABC123'");
        } else {
            jdbc.update("UPDATE vehicle_entries SET status = 'CLOSED', active_plate = NULL, exit_time = ?"
                    + " WHERE id = ?", exitTime, entryId);
            jdbc.update("UPDATE parking_spaces SET status = 'AVAILABLE', current_plate = NULL, occupied_since = NULL"
                    + " WHERE current_plate = 'ABC123'");
        }
        return entryId;
    }

    // ── RF-25, RF-26 ────────────────────────────────────────────────

    @Nested
    class RF25_RF26_ExitTimeAndStayDuration {

        @Test
        void exitRecordsItsTimeAndTheMinutesOfTheStay() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T09:35:00");
            pay(entryId, "CASH").andExpect(status().isCreated());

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
    // RF-56: the vehicle pays before leaving, so the stay is charged up to the payment.

    @Nested
    class RF28_AmountToPay {

        @Test
        void everyStartedHourIsChargedAtTheStandardRate() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:05:00");

            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.amountDue.kind").value("STAY"))
                    .andExpect(jsonPath("$.amountDue.charge.rateType").value("STANDARD"))
                    .andExpect(jsonPath("$.amountDue.charge.hourlyRate").value(3000))
                    .andExpect(jsonPath("$.amountDue.charge.billedHours").value(3))
                    .andExpect(jsonPath("$.amountDue.charge.minimumApplied").value(false))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(9000));
            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(9000));
        }

        @Test
        void shortStaysPayTheMinimum() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC12D");
            at("2026-12-09T08:20:00");

            vehicleStatus("ABC12D")
                    .andExpect(jsonPath("$.entry.vehicleType").value("MOTORCYCLE"))
                    .andExpect(jsonPath("$.amountDue.charge.hourlyRate").value(1200))
                    .andExpect(jsonPath("$.amountDue.charge.billedHours").value(1))
                    .andExpect(jsonPath("$.amountDue.charge.minimumApplied").value(true))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(1500));
            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(1500));
        }

        @Test
        void payingAtNightPaysTheNightRateForTheWholeStay() throws Exception {
            at("2026-12-09T17:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T19:30:00");

            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(3 * 3500));
            exit("ABC123").andExpect(jsonPath("$.charge.rateType").value("NIGHT"));
        }

        @Test
        void payingOnAHolidayPaysTheHolidayRate() throws Exception {
            at("2026-12-24T22:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-25T01:00:00");

            pay(entryId, "CASH").andExpect(jsonPath("$.amount").value(3 * 4000));
            exit("ABC123").andExpect(jsonPath("$.charge.rateType").value("HOLIDAY"));
        }
    }

    // ── RF-29 ───────────────────────────────────────────────────────

    @Nested
    class RF29_ChargeSummary {

        @Test
        void theStatusShowsTheSummaryBeforeThePayment() throws Exception {
            at("2026-12-09T08:00:00");
            enter("ABC123");
            at("2026-12-09T10:05:00");

            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.state").value("INSIDE"))
                    .andExpect(jsonPath("$.entry.space.code").exists())
                    .andExpect(jsonPath("$.entry.entryTime").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.minutesInside").value(125))
                    .andExpect(jsonPath("$.amountDue.chargedFrom").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.amountDue.chargedUntil").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(9000));
        }

        @Test
        void vehiclesInsideHaveNoChargeYet() throws Exception {
            enter("ABC123");

            mvc.perform(get("/entries/active").header("Authorization", operator))
                    .andExpect(jsonPath("$[0].charge").value(nullValue()));
        }

        @Test
        void historyKeepsTheChargeOfEachStay() throws Exception {
            paidCarThatLeft();

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].charge.amount").value(9000))
                    .andExpect(jsonPath("$.content[0].amountPaid").value(9000));
        }
    }

    // ── RF-30 ───────────────────────────────────────────────────────

    @Nested
    class RF30_RegisterPayment {

        @Test
        void registersThePlateTheCalculatedAmountAndTheMethod() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:07:00");

            pay(entryId, "CASH")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNumber())
                    .andExpect(jsonPath("$.entryId").value(entryId))
                    .andExpect(jsonPath("$.plate").value("ABC123"))
                    .andExpect(jsonPath("$.kind").value("STAY"))
                    .andExpect(jsonPath("$.chargedFrom").value("2026-12-09T13:00:00Z"))
                    .andExpect(jsonPath("$.chargedUntil").value("2026-12-09T15:07:00Z"))
                    .andExpect(jsonPath("$.amount").value(9000))
                    .andExpect(jsonPath("$.method").value("CASH"))
                    .andExpect(jsonPath("$.paidAt").value("2026-12-09T15:07:00Z"))
                    .andExpect(jsonPath("$.exitDeadline").value("2026-12-09T15:22:00Z"))
                    .andExpect(jsonPath("$.registeredBy.name").value("Operator"));
        }

        @Test
        void aStayIsPaidOnlyOnce() throws Exception {
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:05:00");
            pay(entryId, "CARD").andExpect(status().isCreated());

            at("2026-12-09T10:10:00");
            pay(entryId, "CASH")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El cobro de este ingreso ya fue pagado"));
        }

        @Test
        void theVehiclePaysWhileStillInside() throws Exception {
            Integer entryId = enter("ABC123");

            pay(entryId, "CASH").andExpect(status().isCreated());

            mvc.perform(get("/entries/active").header("Authorization", operator))
                    .andExpect(jsonPath("$[0].id").value(entryId))
                    .andExpect(jsonPath("$[0].status").value("ACTIVE"));
            vehicleStatus("ABC123").andExpect(jsonPath("$.state").value("READY_TO_LEAVE"));
        }

        @Test
        void entriesClosedBeforeRatesExistedHaveNothingToPay() throws Exception {
            Integer entryId = carThatLeftWithoutPaying(false);

            pay(entryId, "CASH").andExpect(status().isConflict());
        }

        @Test
        void unknownEntryIsNotFound() throws Exception {
            pay(999999, "CASH").andExpect(status().isNotFound());
        }

        @Test
        void methodIsRequiredAndMustBeKnown() throws Exception {
            Integer entryId = enter("ABC123");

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
            at("2026-12-09T08:00:00");
            Integer entryId = enter("ABC123");
            at("2026-12-09T10:05:00");
            Integer paymentId = JsonPath.read(pay(entryId, "TRANSFER").andReturn().getResponse().getContentAsString(),
                    "$.id");

            mvc.perform(get("/audit-log?action=PAYMENT_REGISTERED&entityId=" + paymentId)
                            .header("Authorization", admin))
                    .andExpect(jsonPath("$.content[0].actorEmail").value(operatorEmail))
                    .andExpect(jsonPath("$.content[0].newValue").value(
                            ("entryId=%d; plate=ABC123; kind=STAY; chargedFrom=2026-12-09T13:00:00Z;"
                                    + " chargedUntil=2026-12-09T15:05:00Z; amount=9000; method=TRANSFER; space=C-01;"
                                    + " spaceReleased=false").formatted(entryId)));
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
        void aVehicleThatLeftBeforePayingIsPending() throws Exception {
            carThatLeftWithoutPaying(true);

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PENDING"))
                    .andExpect(jsonPath("$.content[0].payment").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].amountPaid").value(nullValue()));
            vehicleStatus("ABC123")
                    .andExpect(jsonPath("$.state").value("AWAITING_PAYMENT"))
                    .andExpect(jsonPath("$.amountDue.charge.amount").value(9000));
        }

        @Test
        void historyShowsHowWhenAndByWhomTheChargeWasPaid() throws Exception {
            paidCarThatLeft();

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.content[0].payment.id").isNumber())
                    .andExpect(jsonPath("$.content[0].payment.kind").value("STAY"))
                    .andExpect(jsonPath("$.content[0].payment.amount").value(9000))
                    .andExpect(jsonPath("$.content[0].payment.method").value("CASH"))
                    .andExpect(jsonPath("$.content[0].payment.paidAt").value("2026-12-09T15:05:00Z"))
                    .andExpect(jsonPath("$.content[0].payment.registeredBy.name").value("Operator"));
        }

        @Test
        void eachEntryOfThePageGetsItsOwnStatus() throws Exception {
            Integer pendingId = carThatLeftWithoutPaying(true);
            at("2026-12-09T08:00:00");
            Integer paidId = enter("XYZ789");
            enter("DEF456");
            at("2026-12-09T09:00:00");
            pay(paidId, "CASH").andExpect(status().isCreated());
            exit("XYZ789").andExpect(status().isOk());

            mvc.perform(get("/entries").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[?(@.id == %d)].paymentStatus".formatted(paidId)).value("PAID"))
                    .andExpect(jsonPath("$.content[?(@.id == %d)].paymentStatus".formatted(pendingId))
                            .value("PENDING"))
                    .andExpect(jsonPath("$.content[?(@.plate == 'DEF456')].paymentStatus").value("NO_CHARGE"));
        }

        @Test
        void entriesClosedBeforeRatesExistedHaveNoCharge() throws Exception {
            carThatLeftWithoutPaying(false);

            mvc.perform(get("/entries?plate=ABC123").header("Authorization", operator))
                    .andExpect(jsonPath("$.content[0].paymentStatus").value("NO_CHARGE"));
        }
    }
}
