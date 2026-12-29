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
 * H2 (the local file database of the complete project). Bug found Dec 2026: a hotel check-in failed with
 * "Unique index or primary key violation … guest_stays(id) key:2". Some ALTER TABLE migrations make H2 forget how far
 * a table's id counter had got (guest_stays, patients and users after V16–V22), so the next insert re-used an id
 * that already exists. After every migration run this moves each id counter past the highest id in its table.
 * PostgreSQL (Neon) keeps its counters, but V950 copied the hotel stays with their old ids into a new table, whose
 * counter therefore still stood at 1: the same check-in error. There a counter is only ever moved forward.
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
        String database = connection.getMetaData().getDatabaseProductName().toLowerCase();
        if (database.contains("postgresql")) return repairPostgres(connection);
        if (!database.contains("h2")) return fixed;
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

    private static List<String> repairPostgres(Connection connection) throws SQLException {
        List<String> fixed = new ArrayList<>();
        List<String[]> columns = new ArrayList<>();
        try (Statement s = connection.createStatement();
             ResultSet r = s.executeQuery("SELECT table_schema, table_name, column_name, "
                     + "pg_get_serial_sequence(quote_ident(table_schema) || '.' || quote_ident(table_name), column_name) "
                     + "FROM information_schema.columns WHERE is_identity = 'YES' AND table_schema IN (CURRENT_SCHEMA, 'hotel')")) {
            while (r.next()) columns.add(new String[] {r.getString(1) + "." + r.getString(2), r.getString(3), r.getString(4)});
        }
        for (String[] c : columns) {
            String table = c[0], column = c[1], counter = c[2];
            if (counter == null || !(table + "." + column + "." + counter).matches("[a-z_0-9.]+")) continue;
            try (Statement s = connection.createStatement();
                 ResultSet r = s.executeQuery("SELECT setval('" + counter + "', m.max_id) FROM (SELECT MAX(" + column + ") AS max_id FROM " + table
                         + ") m, " + counter + " q WHERE m.max_id >= q.last_value + CASE WHEN q.is_called THEN 1 ELSE 0 END")) {
                if (r.next()) fixed.add(table.substring(table.indexOf('.') + 1));
            }
        }
        if (!fixed.isEmpty()) log.info("Moved the id counters of {} past their highest id (PostgreSQL).", fixed);
        return fixed;
    }
}
