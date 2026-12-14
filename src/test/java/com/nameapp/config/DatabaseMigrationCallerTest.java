package com.nameapp.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Orders placed before the caller was kept get it from their contact name, on the first start
 * only. Runs against an in-memory H2 with the columns the migration uses.
 */
class DatabaseMigrationCallerTest {

    private static final LocalDate ORDER_DAY = LocalDate.of(2026, 11, 20);

    private JdbcTemplate jdbc;
    private DatabaseMigration migration;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:migration-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE APP_USER (ID BIGINT PRIMARY KEY, NAME VARCHAR(255) NOT NULL UNIQUE, "
                + "REGISTERED_AT DATE)");
        jdbc.execute("CREATE TABLE FOOD_ORDER (ID BIGINT PRIMARY KEY, ORDER_DATE DATE NOT NULL, "
                + "STATUS VARCHAR(255) NOT NULL, ORDER_TYPE VARCHAR(255), ORDERED_BY_CONTACT VARCHAR(255), "
                + "CALLER_ID BIGINT REFERENCES APP_USER(ID))");
        migration = new DatabaseMigration(jdbc);

        user(1, "Otto", ORDER_DAY.minusYears(1));
        user(2, "Paula", ORDER_DAY.minusMonths(2));
        user(3, "Nik", null);                     // from before users had a registration date
        user(4, "Max", ORDER_DAY.plusDays(3));    // joined after the order
    }

    private void user(long id, String name, LocalDate registeredAt) {
        jdbc.update("INSERT INTO APP_USER (ID, NAME, REGISTERED_AT) VALUES (?, ?, ?)", id, name, registeredAt);
    }

    private void order(long id, String status, String type, String contact) {
        jdbc.update("INSERT INTO FOOD_ORDER (ID, ORDER_DATE, STATUS, ORDER_TYPE, ORDERED_BY_CONTACT) "
                + "VALUES (?, ?, ?, ?, ?)", id, ORDER_DAY, status, type, contact);
    }

    private Long callerOf(long orderId) {
        return jdbc.queryForObject("SELECT CALLER_ID FROM FOOD_ORDER WHERE ID = ?", Long.class, orderId);
    }

    @Test
    void theContactNameOfOneUserBecomesTheCaller() {
        order(10, "ORDERED", "ITEMS", "Paula");
        order(11, "CLOSED", null, " paula ");            // other case, spaces, row from before order types
        order(12, "ARCHIVED", "ITEMS", "Nik");             // registered before registration dates existed

        assertEquals(3, migration.backfillCallers());
        assertEquals(2L, callerOf(10));
        assertEquals(2L, callerOf(11));
        assertEquals(3L, callerOf(12));
    }

    @Test
    void anythingElseStaysWithoutCaller() {
        order(20, "CLOSED", "ITEMS", "Otto (ext. 42)");   // not just a name
        order(21, "CLOSED", "ITEMS", "Max");              // registered after the order's date
        order(22, "CLOSED", "ITEMS", null);               // closed without being marked as ordered
        order(23, "CLOSED", "SPLIT", "Paula");            // cost splits aren't phoned through
        order(24, "OPEN", "ITEMS", "Paula");              // not placed

        assertEquals(0, migration.backfillCallers());
        for (long id = 20; id <= 24; id++) assertNull(callerOf(id), "order " + id);
    }

    @Test
    void onlyTheFirstStartGuesses() {
        order(30, "CLOSED", "ITEMS", "Paula");
        order(31, "CLOSED", "ITEMS", "Lea");
        assertEquals(1, migration.backfillCallers());
        assertEquals(2L, callerOf(30));

        // Lea registers (or someone is renamed to Lea) on the order's day: no new guess
        user(5, "Lea", ORDER_DAY);
        assertEquals(0, migration.backfillCallers());
        assertNull(callerOf(31));
    }

    @Test
    void nothingIsGuessedOnceOrdersHaveCallers() {
        order(40, "ORDERED", "ITEMS", "Otto");
        jdbc.update("UPDATE FOOD_ORDER SET CALLER_ID = 1 WHERE ID = 40");
        order(41, "CLOSED", "ITEMS", "Paula");

        assertEquals(0, migration.backfillCallers());
        assertNull(callerOf(41));
    }

    @Test
    void theWholeMigrationRunsOnAnyDatabase() {
        order(50, "CLOSED", "ITEMS", "Otto");
        // The other steps find no ITEM table here and skip it
        assertDoesNotThrow(() -> migration.run(null));
        assertEquals(1L, callerOf(50));
    }
}
