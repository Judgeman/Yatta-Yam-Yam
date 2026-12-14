package com.nameapp.controller;

import com.nameapp.model.WrappedSeason;
import com.nameapp.service.WrappedSeasons;
import com.nameapp.service.WrappedSeasons.Season;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The sentence on /wrapped/setup that says where a year's Wrapped stands. */
class WrappedSetupStatusTest {

    private static final Season LATE_2026 = WrappedSeasons.of(List.of(
            new WrappedSeason(2026, LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 31)))).season(2026);

    @Test
    void beforeItOpens() {
        assertEquals("Wrapped 2026 opens in 7 days, on Monday, 21 December 2026. "
                        + "The hint shows until Sunday, 31 January 2027.",
                WrappedController.status(LATE_2026, LocalDate.of(2026, 12, 14)));
        assertEquals("Wrapped 2026 opens tomorrow, on Monday, 21 December 2026. "
                        + "The hint shows until Sunday, 31 January 2027.",
                WrappedController.status(LATE_2026, LocalDate.of(2026, 12, 20)));
    }

    @Test
    void whileAndAfterTheHintShows() {
        assertEquals("Wrapped 2026 has been open since Monday, 21 December 2026. "
                        + "The hint shows until Sunday, 31 January 2027.",
                WrappedController.status(LATE_2026, LocalDate.of(2026, 12, 21)));
        assertEquals("Wrapped 2026 has been open since Monday, 21 December 2026. "
                        + "The hint showed until Sunday, 31 January 2027.",
                WrappedController.status(LATE_2026, LocalDate.of(2027, 2, 1)));
    }
}
