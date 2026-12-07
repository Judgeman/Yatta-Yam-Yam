package com.nameapp.model;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

/** A restaurant's opening hours: entering, storing, showing, and "Open now". */
class OpeningHoursTest {

    // Lunch and dinner Tuesday to Friday, the whole day at the weekend, closed on Monday
    private static final String PIZZERIA = "TUESDAY=11:30-14:30,17:30-22:00;WEDNESDAY=11:30-14:30,17:30-22:00;"
            + "THURSDAY=11:30-14:30,17:30-22:00;FRIDAY=11:30-14:30,17:30-22:00;"
            + "SATURDAY=12:00-22:00;SUNDAY=12:00-22:00";

    // Monday 7 December 2026, and the days after it
    private static LocalDateTime at(DayOfWeek day, String time) {
        LocalDate monday = LocalDate.of(2026, 12, 7);
        assertEquals(MONDAY, monday.getDayOfWeek());
        return monday.plusDays(day.getValue() - 1).atTime(LocalTime.parse(time));
    }

    private static OpeningHours form(String... rows) {
        // Each row: "DAY opens closes", an empty time as "-"
        List<String[]> parts = Arrays.stream(rows).map(r -> r.split(" ")).collect(Collectors.toList());
        return OpeningHours.fromForm(
                parts.stream().map(p -> p[0]).collect(Collectors.toList()),
                parts.stream().map(p -> p[1].equals("-") ? "" : p[1]).collect(Collectors.toList()),
                parts.stream().map(p -> p[2].equals("-") ? "" : p[2]).collect(Collectors.toList()));
    }

    // ── Storing ───────────────────────────────────────────────────────────────

    @Test
    void storesTheDaysMondayFirstAndEachDaysRangesByTime() {
        OpeningHours hours = form("FRIDAY 17:30 22:00", "TUESDAY 11:30 14:30", "FRIDAY 11:30 14:30");

        assertEquals("TUESDAY=11:30-14:30;FRIDAY=11:30-14:30,17:30-22:00", hours.format());
        assertEquals(hours, OpeningHours.parse(hours.format()));
    }

    @Test
    void withoutHoursNothingIsKnownAndNothingIsStored() {
        OpeningHours none = form("MONDAY - -", "TUESDAY - -");

        assertSame(OpeningHours.NONE, none);
        assertFalse(none.isKnown());
        assertNull(none.format());
        assertSame(OpeningHours.NONE, OpeningHours.parse(null));
        assertSame(OpeningHours.NONE, OpeningHours.parse("  "));
        assertFalse(none.isClosedOn(MONDAY), "not known isn't closed");
        assertNull(none.statusAt(at(MONDAY, "12:00")));
        assertTrue(none.getLines().isEmpty());
        assertNull(none.getDayLabels());
    }

    @Test
    void readingSkipsWhatItDoesNotUnderstand() {
        OpeningHours hours = OpeningHours.parse("NOPE=10:00-12:00;MONDAY=11:00-14:00,bad,12-;TUESDAY=10:00-10:00;junk");

        assertEquals("MONDAY=11:00-14:00", hours.format());
    }

    // ── Entering ──────────────────────────────────────────────────────────────

    @Test
    void rangesThatOverlapOrTouchBecomeOne() {
        OpeningHours hours = form("MONDAY 11:00 14:00", "MONDAY 13:00 15:00", "MONDAY 15:00 16:00",
                "MONDAY 18:00 22:00");

        assertEquals("11:00–16:00, 18:00–22:00", hours.labelOn(MONDAY));
    }

    @Test
    void secondsAreDropped() {
        assertEquals("11:30–14:30", form("MONDAY 11:30:45 14:30:00").labelOn(MONDAY));
    }

    @Test
    void aRangeNeedsBothTimes() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> form("WEDNESDAY 11:30 -"));
        assertTrue(e.getMessage().contains("Wednesday"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> form("WEDNESDAY - 14:30"));
    }

    @Test
    void openingAndClosingAtTheSameTimeIsRefused() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> form("THURSDAY 11:30 11:30"));
        assertTrue(e.getMessage().contains("Thursday"), e.getMessage());
    }

    @Test
    void timesMustBeTimes() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> form("MONDAY 25:00 26:00"));
        assertTrue(e.getMessage().contains("25:00"), e.getMessage());
    }

    @Test
    void atMostThreeRangesADay() {
        assertEquals(3, form("MONDAY 08:00 09:00", "MONDAY 11:00 14:00", "MONDAY 18:00 22:00").on(MONDAY).size());
        assertThrows(IllegalArgumentException.class, () -> form("MONDAY 08:00 09:00", "MONDAY 11:00 14:00",
                "MONDAY 16:00 17:00", "MONDAY 18:00 22:00"));
    }

    @Test
    void unknownDaysAreSkippedAndMissingTimesCountAsEmpty() {
        OpeningHours hours = OpeningHours.fromForm(List.of("SOMEDAY", "MONDAY"), List.of("11:00", "12:00"),
                List.of("14:00", "15:00"));
        assertEquals("MONDAY=12:00-15:00", hours.format());

        assertSame(OpeningHours.NONE, OpeningHours.fromForm(null, null, null));
        assertSame(OpeningHours.NONE, OpeningHours.fromForm(List.of("MONDAY"), List.of(), null));
        assertThrows(IllegalArgumentException.class,
                () -> OpeningHours.fromForm(List.of("MONDAY"), List.of("11:00"), null));
    }

    @Test
    void aRangePastMidnightStaysOne() {
        OpeningHours hours = form("FRIDAY 18:00 02:00", "FRIDAY 23:00 03:00");

        assertEquals("18:00–03:00", hours.labelOn(FRIDAY));
        assertTrue(hours.on(FRIDAY).get(0).isPastMidnight());
    }

    @Test
    void aDayIsNeverOpenLongerThanADay() {
        OpeningHours hours = form("MONDAY 10:00 22:00", "MONDAY 21:00 11:00");

        assertEquals("10:00–09:59", hours.labelOn(MONDAY));
    }

    // ── Showing ───────────────────────────────────────────────────────────────

    @Test
    void daysWithTheSameHoursShareALine() {
        OpeningHours hours = OpeningHours.parse(PIZZERIA);

        List<String> lines = hours.getLines().stream()
                .map(l -> l.getDays() + " " + l.getHours())
                .collect(Collectors.toList());
        assertEquals(List.of("Mon Closed", "Tue–Fri 11:30–14:30, 17:30–22:00", "Sat, Sun 12:00–22:00"), lines);
        assertTrue(hours.getLines().get(0).isClosed());
        assertTrue(hours.getLines().get(1).includes(THURSDAY));
        assertFalse(hours.getLines().get(1).includes(SATURDAY));
    }

    @Test
    void closedOnADayOnlyWhenHoursAreKnown() {
        OpeningHours hours = OpeningHours.parse(PIZZERIA);

        assertTrue(hours.isClosedOn(MONDAY));
        assertFalse(hours.isClosedOn(TUESDAY));
        assertEquals("Closed", hours.labelOn(MONDAY));
    }

    @Test
    void theOrderFormsGetEveryDaysHoursMondayFirst() {
        assertEquals("|11:30–14:30, 17:30–22:00|11:30–14:30, 17:30–22:00|11:30–14:30, 17:30–22:00"
                + "|11:30–14:30, 17:30–22:00|12:00–22:00|12:00–22:00", OpeningHours.parse(PIZZERIA).getDayLabels());
    }

    @Test
    void theFormShowsAllSevenDays() {
        List<OpeningHours.Day> days = OpeningHours.parse(PIZZERIA).getDays();

        assertEquals(7, days.size());
        assertEquals("Mon", days.get(0).getShortName());
        assertTrue(days.get(0).getRanges().isEmpty());
        assertEquals("17:30", days.get(1).getRanges().get(1).getOpensText());
        assertEquals(7, OpeningHours.NONE.getDays().size());
    }

    // ── Open now? ─────────────────────────────────────────────────────────────

    @Test
    void openUntilTheEndOfTheRange() {
        OpeningHours.Status status = OpeningHours.parse(PIZZERIA).statusAt(at(TUESDAY, "12:00"));

        assertTrue(status.isOpen());
        assertEquals("Open now", status.getHeadline());
        assertEquals("until 14:30", status.getDetail());
    }

    @Test
    void closedBetweenLunchAndDinner() {
        OpeningHours.Status status = OpeningHours.parse(PIZZERIA).statusAt(at(TUESDAY, "15:00"));

        assertFalse(status.isOpen());
        assertEquals("Closed now", status.getHeadline());
        assertEquals("opens at 17:30", status.getDetail());
    }

    @Test
    void closingTimeItselfIsClosed() {
        assertFalse(OpeningHours.parse(PIZZERIA).isOpenAt(at(TUESDAY, "14:30")));
        assertTrue(OpeningHours.parse(PIZZERIA).isOpenAt(at(TUESDAY, "11:30")));
    }

    @Test
    void closedTodayOpensTomorrow() {
        OpeningHours.Status status = OpeningHours.parse(PIZZERIA).statusAt(at(MONDAY, "12:00"));

        assertEquals("Closed today", status.getHeadline());
        assertEquals("opens tomorrow at 11:30", status.getDetail());
    }

    @Test
    void afterTheLastRangeItOpensOnTheNextOpenDay() {
        OpeningHours hours = OpeningHours.parse("MONDAY=11:30-14:30;THURSDAY=11:30-14:30");

        assertEquals("opens Thursday at 11:30", hours.statusAt(at(MONDAY, "20:00")).getDetail());
        assertEquals("Closed now", hours.statusAt(at(MONDAY, "20:00")).getHeadline());
        assertEquals("opens next Monday at 11:30",
                OpeningHours.parse("MONDAY=11:30-14:30").statusAt(at(MONDAY, "20:00")).getDetail());
    }

    @Test
    void aLateNightRangeIsStillOpenAfterMidnight() {
        OpeningHours hours = OpeningHours.parse("SATURDAY=18:00-02:00");

        OpeningHours.Status status = hours.statusAt(at(SUNDAY, "01:30"));
        assertTrue(status.isOpen());
        assertEquals("until 02:00", status.getDetail());
        assertFalse(hours.isOpenAt(at(SUNDAY, "02:00")));
        assertTrue(hours.isOpenAt(at(SATURDAY, "23:00")));
        // After midnight on Monday, Sunday's (closed) hours don't count
        assertFalse(hours.isOpenAt(at(MONDAY, "01:00")));
    }

    @Test
    void openUntilMidnight() {
        OpeningHours.Status status = OpeningHours.parse("FRIDAY=18:00-00:00").statusAt(at(FRIDAY, "23:00"));

        assertEquals("until midnight", status.getDetail());
        assertFalse(OpeningHours.parse("FRIDAY=18:00-00:00").isOpenAt(at(SATURDAY, "00:30")));
    }
}
