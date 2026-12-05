package com.nameapp.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseMigration implements ApplicationRunner {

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