package com.nameapp.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * When Wrapped is offered: the running year from 18 December with the orders so far,
 * the past year through January with the final figures, and the hint in between.
 */
class WrappedSeasonTest {

    private static LocalDate date(int year, int month, int day) {
        return LocalDate.of(year, month, day);
    }

    @Test
    void runningYearOpensTheWeekBeforeChristmas() {
        assertFalse(WrappedService.isAvailable(2026, date(2026, 12, 17)));
        assertTrue(WrappedService.isAvailable(2026, date(2026, 12, 18)));
        assertTrue(WrappedService.isAvailable(2026, date(2026, 12, 31)));
        assertEquals(2025, WrappedService.defaultYear(date(2026, 12, 17)));
        assertEquals(2026, WrappedService.defaultYear(date(2026, 12, 18)));
    }

    @Test
    void pastYearStaysThroughJanuaryAndAfter() {
        assertEquals(2026, WrappedService.defaultYear(date(2027, 1, 1)));
        assertEquals(2026, WrappedService.defaultYear(date(2027, 1, 31)));
        assertTrue(WrappedService.isAvailable(2026, date(2027, 6, 1)));
        assertTrue(WrappedService.isAvailable(2025, date(2027, 6, 1)));
        assertFalse(WrappedService.isAvailable(2027, date(2027, 6, 1)));
        assertFalse(WrappedService.isAvailable(2028, date(2027, 12, 31)));
    }

    @Test
    void hintFrom18DecemberTo31January() {
        assertFalse(WrappedService.isSeason(date(2026, 12, 17)));
        assertTrue(WrappedService.isSeason(date(2026, 12, 18)));
        assertTrue(WrappedService.isSeason(date(2026, 12, 31)));
        assertTrue(WrappedService.isSeason(date(2027, 1, 1)));
        assertTrue(WrappedService.isSeason(date(2027, 1, 31)));
        assertFalse(WrappedService.isSeason(date(2027, 2, 1)));
        assertFalse(WrappedService.isSeason(date(2027, 11, 30)));
    }

    @Test
    void runningYearShowsTheOrdersSoFar() {
        assertTrue(WrappedService.isRunning(2026, date(2026, 12, 18)));
        assertFalse(WrappedService.isRunning(2026, date(2027, 1, 1)));
        assertEquals(date(2026, 12, 18), WrappedService.seasonStart(2026));
    }
}
