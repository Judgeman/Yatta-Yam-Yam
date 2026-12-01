package com.nameapp.model;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Weekdays an item is offered on, stored as a comma-separated list of
 * {@link DayOfWeek} names ("MONDAY,FRIDAY"). No days (null) means every day.
 */
public final class Weekdays {

    /** One weekday for templates (toggle buttons), Monday first. */
    public static final class Option {
        private final DayOfWeek day;

        private Option(DayOfWeek day) {
            this.day = day;
        }

        public DayOfWeek getDay() { return day; }
        public String getName() { return day.name(); }
        public String getShortName() { return shortName(day); }
        public String getFullName() { return fullName(day); }
    }

    public static final List<Option> OPTIONS = Arrays.stream(DayOfWeek.values()).map(Option::new).toList();

    private Weekdays() {
    }

    /** Parses the stored value; unknown names are skipped. Empty set = every day. */
    public static Set<DayOfWeek> parse(String stored) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        if (stored == null || stored.isBlank()) return days;
        for (String part : stored.split(",")) {
            try {
                days.add(DayOfWeek.valueOf(part.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return days;
    }

    /** Value to store: null when no day or all seven days are selected (= every day). */
    public static String format(Collection<DayOfWeek> days) {
        if (days == null) return null;
        Set<DayOfWeek> set = days.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(days);
        if (set.isEmpty() || set.size() == 7) return null;
        StringJoiner joiner = new StringJoiner(",");
        set.forEach(day -> joiner.add(day.name()));
        return joiner.toString();
    }

    /** "Mon", "Tue", ... */
    public static String shortName(DayOfWeek day) {
        return day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }

    /** "Monday", "Tuesday", ... */
    public static String fullName(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    /**
     * Short label for a set of days, with runs of three or more days joined:
     * "Mon", "Mon, Wed", "Mon–Fri", "Mon–Wed, Sat". Empty for every day.
     */
    public static String label(Set<DayOfWeek> days) {
        if (days.isEmpty() || days.size() == 7) return "";
        List<String> parts = new ArrayList<>();
        DayOfWeek[] all = DayOfWeek.values();
        int i = 0;
        while (i < all.length) {
            if (!days.contains(all[i])) {
                i++;
                continue;
            }
            int end = i;
            while (end + 1 < all.length && days.contains(all[end + 1])) end++;
            if (end - i >= 2) {
                parts.add(shortName(all[i]) + "–" + shortName(all[end]));
            } else {
                for (int k = i; k <= end; k++) parts.add(shortName(all[k]));
            }
            i = end + 1;
        }
        return String.join(", ", parts);
    }
}
