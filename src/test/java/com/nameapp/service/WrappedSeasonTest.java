package com.nameapp.service;

import com.nameapp.model.WrappedSeason;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * When Wrapped is offered: by default the running year from 15 December with the
 * orders so far, the past year through January with the final figures, and the hint
 * in between. Per year the days can be moved on /wrapped/setup.
 */
class WrappedSeasonTest {

    private static final WrappedSeasons DEFAULT = WrappedSeasons.defaults();

    /** 2026 opens on Monday, 21 December, because of the Christmas party; the hint stays until 31 January. */
    private static final WrappedSeasons LATE_2026 = WrappedSeasons.of(List.of(
            new WrappedSeason(2026, date(2026, 12, 21), date(2027, 1, 31))));

    private static LocalDate date(int year, int month, int day) {
        return LocalDate.of(year, month, day);
    }

    // ── Default ───────────────────────────────────────────────────────────────

    @Test
    void runningYearOpensOn15December() {
        assertFalse(DEFAULT.isAvailable(2026, date(2026, 12, 14)));
        assertTrue(DEFAULT.isAvailable(2026, date(2026, 12, 15)));
        assertTrue(DEFAULT.isAvailable(2026, date(2026, 12, 31)));
        assertEquals(date(2026, 12, 15), DEFAULT.start(2026));
        assertFalse(DEFAULT.season(2026).custom());
    }

    @Test
    void pastYearStaysThroughJanuaryAndAfter() {
        assertTrue(DEFAULT.isAvailable(2026, date(2027, 1, 1)));
        assertTrue(DEFAULT.isAvailable(2026, date(2027, 6, 1)));
        assertTrue(DEFAULT.isAvailable(2025, date(2027, 6, 1)));
        assertFalse(DEFAULT.isAvailable(2027, date(2027, 6, 1)));
        assertFalse(DEFAULT.isAvailable(2028, date(2027, 12, 31)));
    }

    @Test
    void hintFrom15DecemberTo31January() {
        assertNull(DEFAULT.hintYear(date(2026, 12, 14)));
        assertEquals(2026, DEFAULT.hintYear(date(2026, 12, 15)));
        assertEquals(2026, DEFAULT.hintYear(date(2026, 12, 31)));
        assertEquals(2026, DEFAULT.hintYear(date(2027, 1, 1)));
        assertEquals(2026, DEFAULT.hintYear(date(2027, 1, 31)));
        assertNull(DEFAULT.hintYear(date(2027, 2, 1)));
        assertNull(DEFAULT.hintYear(date(2027, 11, 30)));
    }

    @Test
    void runningYearShowsTheOrdersSoFar() {
        assertTrue(WrappedSeasons.isRunning(2026, date(2026, 12, 15)));
        assertFalse(WrappedSeasons.isRunning(2026, date(2027, 1, 1)));
    }

    @Test
    void nextReviewToOpen() {
        assertEquals(2026, DEFAULT.next(date(2026, 12, 14)).year());
        assertEquals(date(2026, 12, 15), DEFAULT.next(date(2026, 12, 14)).start());
        assertEquals(2027, DEFAULT.next(date(2026, 12, 15)).year());
        assertEquals(2027, DEFAULT.next(date(2027, 1, 10)).year());
    }

    @Test
    void previewActsAsIfTheNextReviewHadOpened() {
        assertEquals(date(2026, 12, 15), DEFAULT.previewDate(date(2026, 6, 1)));
        assertEquals(date(2026, 12, 15), DEFAULT.previewDate(date(2026, 12, 14)));
        // Once open, the real day
        assertEquals(date(2026, 12, 20), DEFAULT.previewDate(date(2026, 12, 20)));
        // After the season: the running year's start, as before
        assertEquals(date(2027, 12, 15), DEFAULT.previewDate(date(2027, 2, 1)));
    }

    // ── Moved on /wrapped/setup ───────────────────────────────────────────────

    @Test
    void lateStartKeepsTheYearClosedUntilThen() {
        assertTrue(LATE_2026.season(2026).custom());
        assertFalse(LATE_2026.isAvailable(2026, date(2026, 12, 15)));
        assertFalse(LATE_2026.isAvailable(2026, date(2026, 12, 20)));
        assertTrue(LATE_2026.isAvailable(2026, date(2026, 12, 21)));
        assertNull(LATE_2026.hintYear(date(2026, 12, 15)));
        assertNull(LATE_2026.hintYear(date(2026, 12, 20)));
        assertEquals(2026, LATE_2026.hintYear(date(2026, 12, 21)));
        assertEquals(2026, LATE_2026.hintYear(date(2027, 1, 31)));
        assertNull(LATE_2026.hintYear(date(2027, 2, 1)));
    }

    @Test
    void otherYearsKeepTheDefault() {
        assertFalse(LATE_2026.season(2027).custom());
        assertEquals(date(2027, 12, 15), LATE_2026.start(2027));
        assertTrue(LATE_2026.isAvailable(2025, date(2026, 12, 15)));
        assertEquals(2025, LATE_2026.hintYear(date(2026, 1, 31)));
    }

    @Test
    void previewAndNextFollowTheLateStart() {
        assertEquals(date(2026, 12, 21), LATE_2026.previewDate(date(2026, 12, 14)));
        assertEquals(date(2026, 12, 21), LATE_2026.previewDate(date(2026, 12, 18)));
        assertEquals(date(2026, 12, 21), LATE_2026.next(date(2026, 12, 15)).start());
        assertEquals(date(2026, 12, 22), LATE_2026.previewDate(date(2026, 12, 22)));
    }

    @Test
    void startInJanuaryKeepsThePastYearClosedUntilThen() {
        WrappedSeasons january = WrappedSeasons.of(List.of(
                new WrappedSeason(2026, date(2027, 1, 11), date(2027, 2, 28))));
        assertFalse(january.isAvailable(2026, date(2027, 1, 5)));
        assertNull(january.hintYear(date(2027, 1, 5)));
        assertEquals(2026, january.next(date(2027, 1, 5)).year());
        assertEquals(date(2027, 1, 11), january.previewDate(date(2027, 1, 5)));
        assertTrue(january.isAvailable(2026, date(2027, 1, 11)));
        assertEquals(2026, january.hintYear(date(2027, 2, 28)));
        assertNull(january.hintYear(date(2027, 3, 1)));
    }

    @Test
    void overlappingSeasonsShowTheNewerYear() {
        WrappedSeasons longHint = WrappedSeasons.of(List.of(
                new WrappedSeason(2026, date(2026, 12, 15), date(2027, 12, 31))));
        assertEquals(2026, longHint.hintYear(date(2027, 12, 14)));
        assertEquals(2027, longHint.hintYear(date(2027, 12, 15)));
    }

    // ── What can be saved ─────────────────────────────────────────────────────

    @Test
    void acceptsTheUsualAndTheMovedDays() {
        assertTrue(WrappedSeasons.problem(2026, date(2026, 12, 15), date(2027, 1, 31)).isEmpty());
        assertTrue(WrappedSeasons.problem(2026, date(2026, 12, 21), date(2027, 1, 31)).isEmpty());
        assertTrue(WrappedSeasons.problem(2026, date(2026, 11, 1), date(2026, 11, 1)).isEmpty());
        assertTrue(WrappedSeasons.problem(2026, date(2027, 3, 31), date(2027, 12, 31)).isEmpty());
    }

    @Test
    void refusesDaysThatDoNotFit() {
        // Both are needed
        assertTrue(WrappedSeasons.problem(2026, null, date(2027, 1, 31)).isPresent());
        assertTrue(WrappedSeasons.problem(2026, date(2026, 12, 21), null).isPresent());
        // A slip of the month: January instead of December
        assertEquals("Wrapped 2026 can open between 1 November 2026 and 31 March 2027.",
                WrappedSeasons.problem(2026, date(2026, 1, 21), date(2027, 1, 31)).orElseThrow());
        assertTrue(WrappedSeasons.problem(2026, date(2027, 4, 1), date(2027, 4, 30)).isPresent());
        // The hint can't end before it starts, nor run into a third year
        assertTrue(WrappedSeasons.problem(2026, date(2026, 12, 21), date(2026, 12, 20)).isPresent());
        assertTrue(WrappedSeasons.problem(2026, date(2026, 12, 21), date(2028, 1, 1)).isPresent());
    }
}
