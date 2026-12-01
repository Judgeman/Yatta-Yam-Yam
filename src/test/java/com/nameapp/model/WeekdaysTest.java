package com.nameapp.model;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class WeekdaysTest {

    @Test
    void storesDaysInWeekOrderAndEveryDayAsNull() {
        assertEquals("MONDAY,FRIDAY", Weekdays.format(List.of(FRIDAY, MONDAY)));
        assertNull(Weekdays.format(List.of()));
        assertNull(Weekdays.format(null));
        assertNull(Weekdays.format(EnumSet.allOf(DayOfWeek.class)));
        assertEquals(EnumSet.of(MONDAY, FRIDAY), Weekdays.parse("MONDAY, friday,NOPE"));
        assertTrue(Weekdays.parse(null).isEmpty());
    }

    @Test
    void labelsJoinRunsOfThreeOrMoreDays() {
        assertEquals("Mon", Weekdays.label(EnumSet.of(MONDAY)));
        assertEquals("Mon, Tue", Weekdays.label(EnumSet.of(MONDAY, TUESDAY)));
        assertEquals("Mon–Fri", Weekdays.label(EnumSet.range(MONDAY, FRIDAY)));
        assertEquals("Mon–Wed, Sat", Weekdays.label(EnumSet.of(MONDAY, TUESDAY, WEDNESDAY, SATURDAY)));
        assertEquals("", Weekdays.label(EnumSet.noneOf(DayOfWeek.class)));
    }

    @Test
    void itemIsOfferedOnItsDaysOrEveryDay() {
        Item item = new Item();
        assertTrue(item.isEveryDay());
        assertTrue(item.isAvailableOn(TUESDAY));

        item.setAvailableDaySet(List.of(MONDAY));
        assertFalse(item.isEveryDay());
        assertTrue(item.isAvailableOn(MONDAY));
        assertFalse(item.isAvailableOn(TUESDAY));
        assertTrue(item.isAvailableOn(LocalDate.of(2026, 11, 30)));   // a Monday
        assertFalse(item.isAvailableOn(LocalDate.of(2026, 12, 1)));   // a Tuesday
        assertEquals("Mon", item.getAvailableDaysLabel());
    }
}
