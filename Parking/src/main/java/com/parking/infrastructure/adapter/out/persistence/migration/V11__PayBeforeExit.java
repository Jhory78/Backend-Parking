package com.parking.infrastructure.adapter.out.persistence.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * RF-56: the vehicle pays before leaving, and pays extra time if it does not leave within the grace time.
 * <ul>
 *     <li>Each payment records what it covers: its kind (stay or extra time), the charged period and the charge
 *     details. Payments registered before (exit first, payment later) are filled in from their entry: they paid
 *     the stay, from the entry to the exit.</li>
 *     <li>An entry can now have several valid payments, one per charged period: the UNIQUE constraint on
 *     {@code active_entry_id} (V8) becomes UNIQUE ({@code active_entry_id}, {@code charged_from}).</li>
 *     <li>An entry gets the charge of its stay when it is paid, while still inside: the charge no longer
 *     requires a closed entry.</li>
 * </ul>
 * Written in Java because the UNIQUE constraint of V8 has no name of its own (see
 * {@link V9__DropPaymentsEntryIdUniqueConstraint}).
 */
@Component
@SuppressWarnings("java:S101") // Flyway takes the version and description from the class name
public class V11__PayBeforeExit extends BaseJavaMigration {

    private static final String FIND_UNIQUE_CONSTRAINTS = """
            SELECT tc.constraint_name
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage kcu
              ON kcu.constraint_name = tc.constraint_name
             AND kcu.constraint_schema = tc.constraint_schema
            WHERE LOWER(tc.table_name) = 'payments'
              AND tc.constraint_type = 'UNIQUE'
              AND LOWER(kcu.column_name) = 'active_entry_id'
            """;

    private static final List<String> BEFORE_UNIQUE = List.of(
            "ALTER TABLE payments ADD COLUMN kind VARCHAR(20) DEFAULT 'STAY' NOT NULL",
            "ALTER TABLE payments ADD COLUMN charged_from TIMESTAMP WITH TIME ZONE",
            "ALTER TABLE payments ADD COLUMN charged_until TIMESTAMP WITH TIME ZONE",
            "ALTER TABLE payments ADD COLUMN rate_type VARCHAR(20)",
            "ALTER TABLE payments ADD COLUMN hourly_rate BIGINT",
            "ALTER TABLE payments ADD COLUMN billed_hours INTEGER",
            "ALTER TABLE payments ADD COLUMN minimum_applied BOOLEAN",
            // Every payment so far paid the stay calculated at the exit
            """
            UPDATE payments SET
                charged_from = (SELECT e.entry_time FROM vehicle_entries e WHERE e.id = payments.entry_id),
                charged_until = (SELECT e.exit_time FROM vehicle_entries e WHERE e.id = payments.entry_id),
                rate_type = (SELECT e.rate_type FROM vehicle_entries e WHERE e.id = payments.entry_id),
                hourly_rate = (SELECT e.hourly_rate FROM vehicle_entries e WHERE e.id = payments.entry_id),
                billed_hours = (SELECT e.billed_hours FROM vehicle_entries e WHERE e.id = payments.entry_id),
                minimum_applied = (SELECT e.minimum_applied FROM vehicle_entries e WHERE e.id = payments.entry_id)
            """,
            "ALTER TABLE payments ALTER COLUMN charged_from SET NOT NULL",
            "ALTER TABLE payments ALTER COLUMN charged_until SET NOT NULL",
            "ALTER TABLE payments ALTER COLUMN rate_type SET NOT NULL",
            "ALTER TABLE payments ALTER COLUMN hourly_rate SET NOT NULL",
            "ALTER TABLE payments ALTER COLUMN billed_hours SET NOT NULL",
            "ALTER TABLE payments ALTER COLUMN minimum_applied SET NOT NULL",
            "ALTER TABLE payments ADD CONSTRAINT payments_kind_check CHECK (kind IN ('STAY', 'EXTRA'))",
            """
            ALTER TABLE payments ADD CONSTRAINT payments_charge_check CHECK (
                rate_type IN ('STANDARD', 'NIGHT', 'HOLIDAY') AND hourly_rate >= 0 AND billed_hours >= 0
                AND charged_until >= charged_from)
            """);

    private static final List<String> AFTER_UNIQUE = List.of(
            """
            ALTER TABLE payments ADD CONSTRAINT payments_active_entry_charged_from_key
                UNIQUE (active_entry_id, charged_from)
            """,
            "ALTER TABLE vehicle_entries DROP CONSTRAINT vehicle_entries_charge_check",
            """
            ALTER TABLE vehicle_entries ADD CONSTRAINT vehicle_entries_charge_check CHECK (
                (rate_type IS NULL AND hourly_rate IS NULL AND billed_hours IS NULL AND minimum_applied IS NULL
                    AND amount_due IS NULL)
                OR (rate_type IN ('STANDARD', 'NIGHT', 'HOLIDAY') AND hourly_rate >= 0 AND billed_hours >= 0
                    AND minimum_applied IS NOT NULL AND amount_due >= 0)
            )
            """);

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        List<String> uniqueConstraints = findUniqueConstraints(connection);
        if (uniqueConstraints.isEmpty()) {
            throw new IllegalStateException("UNIQUE constraint on payments.active_entry_id not found");
        }
        try (Statement statement = connection.createStatement()) {
            for (String sql : BEFORE_UNIQUE) {
                statement.execute(sql);
            }
            for (String constraint : uniqueConstraints) {
                statement.execute("ALTER TABLE payments DROP CONSTRAINT \"%s\""
                        .formatted(constraint.replace("\"", "\"\"")));
            }
            for (String sql : AFTER_UNIQUE) {
                statement.execute(sql);
            }
        }
    }

    private static List<String> findUniqueConstraints(Connection connection) throws SQLException {
        List<String> constraints = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(FIND_UNIQUE_CONSTRAINTS);
             ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                constraints.add(rows.getString(1));
            }
        }
        return constraints;
    }
}
