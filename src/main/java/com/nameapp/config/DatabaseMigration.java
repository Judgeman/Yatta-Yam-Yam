package com.nameapp.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseMigration.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Tables with enum columns (status, location, payment method, action) whose check constraints
        // would otherwise block newly added enum values
        for (String table : new String[]{"FOOD_ORDER", "CONTACT", "PAYMENT_EVENT", "MENU_ATTACHMENT", "RESTAURANT"}) {
            dropCheckConstraints(table);
        }
        // Hibernate's schema update never relaxes the NOT NULL a column was created with.
        // Items without a base price (the price comes from the chosen option):
        relaxNotNull("ITEM", "PRICE");
        // The place of an order is now its restaurant; the old text became an optional name
        relaxNotNull("FOOD_ORDER", "PLACE_NAME");
        try {
            int callers = backfillCallers();
            if (callers > 0) log.info("Took the caller of {} earlier order(s) from their contact name", callers);
        } catch (Exception e) {
            log.warn("Could not take the callers of earlier orders from their contact names", e);
        }
    }

    /**
     * Orders placed before the caller was kept (FoodOrder.caller) get it from the contact name
     * typed in when they were marked as ordered: if it is the name of exactly one user (ignoring
     * case and surrounding spaces) who was registered by the order's date. Anything else, like
     * "Otto (ext. 42)", leaves the order without a caller. Cost splits are never marked as ordered.
     *
     * Only on the first start with callers, while no order has one yet: later starts don't guess
     * again, so a user renamed or registered later doesn't turn into the caller of old orders.
     * Returns how many orders got a caller.
     */
    int backfillCallers() {
        Integer withCaller = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM FOOD_ORDER WHERE CALLER_ID IS NOT NULL", Integer.class);
        if (withCaller == null || withCaller > 0) return 0;

        String sameName = "FROM APP_USER u WHERE LOWER(u.NAME) = LOWER(TRIM(o.ORDERED_BY_CONTACT))"
                + " AND (u.REGISTERED_AT IS NULL OR u.REGISTERED_AT <= o.ORDER_DATE)";
        return jdbcTemplate.update("UPDATE FOOD_ORDER o SET CALLER_ID = (SELECT u.ID " + sameName + ")"
                + " WHERE o.CALLER_ID IS NULL AND o.STATUS <> 'OPEN'"
                + " AND (o.ORDER_TYPE IS NULL OR o.ORDER_TYPE <> 'SPLIT')"
                + " AND (SELECT COUNT(*) " + sameName + ") = 1");
    }

    private void relaxNotNull(String table, String column) {
        try {
            jdbcTemplate.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " SET NULL");
        } catch (Exception ignored) {
            // Table doesn't exist yet on first run
        }
    }

    private void dropCheckConstraints(String table) {
        try {
            jdbcTemplate.queryForList(
                    "SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS " +
                            "WHERE TABLE_NAME = ? AND CONSTRAINT_TYPE = 'CHECK'", table
            ).forEach(row -> {
                String name = (String) row.get("CONSTRAINT_NAME");
                try {
                    jdbcTemplate.execute(
                            "ALTER TABLE " + table + " DROP CONSTRAINT IF EXISTS \"" + name + "\"");
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {
            // Table doesn't exist yet on first run
        }
    }
}