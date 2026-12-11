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
 * Drops the UNIQUE constraint on {@code payments.entry_id} (V7), so an entry whose payment was voided can be
 * paid again (RF-32). V8 already added {@code active_entry_id}, which keeps one valid payment per entry.
 * <p>
 * Written in Java because the constraints have no name of their own: PostgreSQL calls them
 * {@code payments_entry_id_key} and {@code payments_entry_id_fkey}, and H2 (used by the tests) generates
 * them. They are looked up in the standard {@code information_schema}, available in both.
 * <p>
 * The foreign key is dropped and created again: H2 makes it share the index of the UNIQUE constraint, and
 * that index would stay unique otherwise. Created again, it uses the plain index added by V8.
 * <p>
 * Spring Boot runs {@code JavaMigration} beans in version order together with the SQL migrations.
 */
@Component
@SuppressWarnings("java:S101") // Flyway takes the version and description from the class name
public class V9__DropPaymentsEntryIdUniqueConstraint extends BaseJavaMigration {

    private static final String FIND_CONSTRAINTS = """
            SELECT tc.constraint_name
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage kcu
              ON kcu.constraint_name = tc.constraint_name
             AND kcu.constraint_schema = tc.constraint_schema
            WHERE LOWER(tc.table_name) = 'payments'
              AND tc.constraint_type = ?
              AND LOWER(kcu.column_name) = 'entry_id'
            """;

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        List<String> foreignKeys = findConstraints(connection, "FOREIGN KEY");
        List<String> uniqueConstraints = findConstraints(connection, "UNIQUE");
        if (uniqueConstraints.isEmpty()) {
            throw new IllegalStateException("UNIQUE constraint on payments.entry_id not found");
        }
        try (Statement statement = connection.createStatement()) {
            for (String constraint : foreignKeys) {
                statement.execute(dropConstraint(constraint));
            }
            for (String constraint : uniqueConstraints) {
                statement.execute(dropConstraint(constraint));
            }
            statement.execute("ALTER TABLE payments ADD CONSTRAINT payments_entry_id_fkey"
                    + " FOREIGN KEY (entry_id) REFERENCES vehicle_entries (id)");
        }
    }

    private static List<String> findConstraints(Connection connection, String type) throws SQLException {
        List<String> constraints = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(FIND_CONSTRAINTS)) {
            query.setString(1, type);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    constraints.add(rows.getString(1));
                }
            }
        }
        return constraints;
    }

    private static String dropConstraint(String name) {
        return "ALTER TABLE payments DROP CONSTRAINT \"%s\"".formatted(name.replace("\"", "\"\""));
    }
}
