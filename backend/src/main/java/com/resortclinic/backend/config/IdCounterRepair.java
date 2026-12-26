package com.resortclinic.backend.config;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * H2 only (the local file database of the complete project). Bug found Dec 2026: a hotel check-in failed with
 * "Unique index or primary key violation … guest_stays(id) key:2". Some ALTER TABLE migrations make H2 forget how far
 * a table's id counter had got (guest_stays, patients and users after V16–V22), so the next insert re-used an id
 * that already exists. After every migration run this moves each id counter past the highest id in its table.
 * PostgreSQL (Neon) keeps its counters and is not touched.
 */
@Component
public class IdCounterRepair implements Callback {

    private static final Logger log = LoggerFactory.getLogger(IdCounterRepair.class);

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.AFTER_MIGRATE;
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return true;
    }

    @Override
    public void handle(Event event, Context context) {
        try {
            repair(context.getConnection());
        } catch (SQLException e) {
            log.warn("Could not check the id counters: {}", e.getMessage());
        }
    }

    @Override
    public String getCallbackName() {
        return "IdCounterRepair";
    }

    /** Returns the tables whose counter was moved. */
    public static List<String> repair(Connection connection) throws SQLException {
        List<String> fixed = new ArrayList<>();
        if (!connection.getMetaData().getDatabaseProductName().toLowerCase().contains("h2")) return fixed;
        List<String[]> columns = new ArrayList<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT table_schema, table_name, column_name, identity_base FROM information_schema.columns "
                     + "WHERE is_identity = 'YES' AND table_schema IN (CURRENT_SCHEMA, 'hotel')")) {
            while (r.next()) columns.add(new String[] {r.getString(1) + "." + r.getString(2), r.getString(3), r.getString(4)});
        }
        for (String[] c : columns) {
            String table = c[0], column = c[1];
            if (!table.matches("[a-z_0-9]+\\.[a-z_0-9]+") || !column.matches("[a-z_0-9]+")) continue;
            long next = Long.parseLong(c[2]);
            long max;
            try (Statement s = connection.createStatement();
                 ResultSet r = s.executeQuery("SELECT COALESCE(MAX(" + column + "), 0) FROM " + table)) {
                r.next();
                max = r.getLong(1);
            }
            if (next <= max) {
                try (Statement s = connection.createStatement()) {
                    s.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " RESTART WITH " + (max + 1));
                }
                fixed.add(table.substring(table.indexOf('.') + 1));
            }
        }
        if (!fixed.isEmpty()) log.info("Moved the id counters of {} past their highest id (H2).", fixed);
        return fixed;
    }
}
