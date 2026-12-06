package com.nameapp.model;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * A restaurant's opening hours: up to {@link #MAX_RANGES_PER_DAY} time ranges per weekday,
 * e.g. lunch and dinner. Stored as text, Monday first:
 * "TUESDAY=11:30-14:30,17:30-22:00;WEDNESDAY=11:30-14:30".
 *
 * A day that isn't there is closed, as long as any day has hours. Without any hours they
 * aren't known ({@link #isKnown()} is false, stored as null). A range that ends at or before
 * its start runs past midnight ("18:00-02:00"); "18:00-00:00" ends at midnight.
 */
public final class OpeningHours {

    public static final int MAX_RANGES_PER_DAY = 3;

    /** No hours entered. */
    public static final OpeningHours NONE = new OpeningHours(new EnumMap<>(DayOfWeek.class));

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final int DAY_MINUTES = 24 * 60;

    /** One time range on a day, e.g. 11:30–14:30. */
    public record Range(LocalTime opens, LocalTime closes) {

        public Range {
            Objects.requireNonNull(opens);
            Objects.requireNonNull(closes);
            opens = opens.truncatedTo(ChronoUnit.MINUTES);
            closes = closes.truncatedTo(ChronoUnit.MINUTES);
        }

        /** Ends on the next day (or at midnight). */
        public boolean isPastMidnight() {
            return !closes.isAfter(opens);
        }

        /** "11:30–14:30" */
        public String getLabel() {
            return getOpensText() + "–" + getClosesText();
        }

        /** "11:30", for the form's time field. */
        public String getOpensText() {
            return HH_MM.format(opens);
        }

        public String getClosesText() {
            return HH_MM.format(closes);
        }

        /** Minutes from the start of its day until it opens. */
        int start() {
            return opens.getHour() * 60 + opens.getMinute();
        }

        /** Minutes from the start of its day until it closes; past 24 h when it ends the next day. */
        int end() {
            int end = closes.getHour() * 60 + closes.getMinute();
            return isPastMidnight() ? end + DAY_MINUTES : end;
        }

        /** Open at this time of its own day. */
        boolean isOpenAt(LocalTime time) {
            return !time.isBefore(opens) && (isPastMidnight() || time.isBefore(closes));
        }

        /** Still open at this time of the next day. */
        boolean isOpenNextDayAt(LocalTime time) {
            return isPastMidnight() && time.isBefore(closes);
        }

        static Range ofMinutes(int start, int end) {
            return new Range(LocalTime.of(start / 60, start % 60),
                    LocalTime.of((end % DAY_MINUTES) / 60, end % 60));
        }
    }

    /** One weekday with its ranges (none = closed), for the form. */
    public static final class Day {
        private final DayOfWeek day;
        private final List<Range> ranges;

        private Day(DayOfWeek day, List<Range> ranges) {
            this.day = day;
            this.ranges = ranges;
        }

        public DayOfWeek getDay() { return day; }
        public String getName() { return day.name(); }
        public String getShortName() { return Weekdays.shortName(day); }
        public String getFullName() { return Weekdays.fullName(day); }
        public List<Range> getRanges() { return ranges; }
    }

    /** Days in a row with the same hours, e.g. "Tue–Fri" and "11:30–14:30, 17:30–22:00". */
    public static final class Line {
        private final DayOfWeek first;
        private final DayOfWeek last;
        private final String hours;
        private final boolean closed;

        private Line(DayOfWeek first, DayOfWeek last, String hours, boolean closed) {
            this.first = first;
            this.last = last;
            this.hours = hours;
            this.closed = closed;
        }

        /** "Mon", "Sat, Sun", "Tue–Fri": like {@link Weekdays#label}, runs of three or more joined. */
        public String getDays() {
            if (first == last) return Weekdays.shortName(first);
            String separator = last.getValue() - first.getValue() == 1 ? ", " : "–";
            return Weekdays.shortName(first) + separator + Weekdays.shortName(last);
        }

        /** "11:30–14:30, 17:30–22:00" or "Closed" */
        public String getHours() { return hours; }
        public boolean isClosed() { return closed; }

        public boolean includes(DayOfWeek day) {
            return day != null && day.compareTo(first) >= 0 && day.compareTo(last) <= 0;
        }
    }

    /**
     * Whether it's open at a moment: "Open now" and "until 14:30", or "Closed now" and
     * "opens at 17:30", or "Closed today" and "opens tomorrow at 11:30". The detail is
     * null if there's nothing to say.
     */
    public record Status(boolean open, String headline, String detail) {
        public boolean isOpen() { return open; }
        public String getHeadline() { return headline; }
        public String getDetail() { return detail; }
    }

    private final Map<DayOfWeek, List<Range>> days;

    private OpeningHours(Map<DayOfWeek, List<Range>> days) {
        this.days = days;
    }

    // ── Reading and writing ────────────────────────────────────────────────────

    /** Parses the stored text; anything it can't read is skipped. Null or empty = not known. */
    public static OpeningHours parse(String stored) {
        if (stored == null || stored.isBlank()) return NONE;
        Map<DayOfWeek, List<Range>> days = new EnumMap<>(DayOfWeek.class);
        for (String entry : stored.split(";")) {
            int eq = entry.indexOf('=');
            if (eq < 0) continue;
            DayOfWeek day = parseDay(entry.substring(0, eq));
            if (day == null) continue;
            for (String part : entry.substring(eq + 1).split(",")) {
                String[] times = part.split("-");
                if (times.length != 2) continue;
                try {
                    Range range = new Range(LocalTime.parse(times[0].trim()), LocalTime.parse(times[1].trim()));
                    if (!range.opens().equals(range.closes())) {
                        days.computeIfAbsent(day, d -> new ArrayList<>()).add(range);
                    }
                } catch (DateTimeParseException ignored) {
                }
            }
        }
        days.replaceAll((day, ranges) -> merge(ranges));
        return days.isEmpty() ? NONE : new OpeningHours(days);
    }

    /** The text to store: Monday first, each day's ranges by time; null without hours. */
    public String format() {
        if (!isKnown()) return null;
        StringJoiner joiner = new StringJoiner(";");
        days.forEach((day, ranges) -> {
            StringJoiner times = new StringJoiner(",");
            ranges.forEach(r -> times.add(r.getOpensText() + "-" + r.getClosesText()));
            joiner.add(day.name() + "=" + times);
        });
        return joiner.toString();
    }

    /**
     * Reads the form: one entry per range, with its day ("MONDAY"), and when it opens and
     * closes ("11:30"). Ranges without either time are left out; ranges that overlap are
     * joined. Throws IllegalArgumentException with a message for the user if a range has
     * only one time, opens and closes at the same time, or a day has too many ranges.
     */
    public static OpeningHours fromForm(List<String> dayNames, List<String> opens, List<String> closes) {
        Map<DayOfWeek, List<Range>> days = new EnumMap<>(DayOfWeek.class);
        int count = Math.max(size(dayNames), Math.max(size(opens), size(closes)));
        for (int i = 0; i < count; i++) {
            DayOfWeek day = parseDay(get(dayNames, i));
            if (day == null) continue;
            String from = get(opens, i);
            String until = get(closes, i);
            if (from.isEmpty() && until.isEmpty()) continue;
            String name = Weekdays.fullName(day);
            if (from.isEmpty() || until.isEmpty()) {
                throw new IllegalArgumentException("Enter when it opens and when it closes on " + name
                        + ", or remove that time range.");
            }
            Range range = new Range(parseTime(from), parseTime(until));
            if (range.opens().equals(range.closes())) {
                throw new IllegalArgumentException("On " + name + " it opens and closes at "
                        + range.getOpensText() + ". Enter when it closes.");
            }
            days.computeIfAbsent(day, d -> new ArrayList<>()).add(range);
        }
        days.replaceAll((day, ranges) -> merge(ranges));
        days.forEach((day, ranges) -> {
            if (ranges.size() > MAX_RANGES_PER_DAY) {
                throw new IllegalArgumentException("At most " + MAX_RANGES_PER_DAY + " time ranges per day, please ("
                        + Weekdays.fullName(day) + " has " + ranges.size() + ").");
            }
        });
        return days.isEmpty() ? NONE : new OpeningHours(days);
    }

    private static int size(List<String> list) {
        return list == null ? 0 : list.size();
    }

    private static String get(List<String> list, int i) {
        String value = list != null && i < list.size() ? list.get(i) : null;
        return value == null ? "" : value.trim();
    }

    private static DayOfWeek parseDay(String name) {
        if (name == null) return null;
        try {
            return DayOfWeek.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static LocalTime parseTime(String text) {
        try {
            return LocalTime.parse(text);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + text + "\" isn't a time. Enter it like 11:30.");
        }
    }

    /** Sorted by opening time, with ranges that overlap or touch joined into one. */
    private static List<Range> merge(List<Range> ranges) {
        List<Range> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparing(Range::opens));
        List<Range> merged = new ArrayList<>();
        int start = -1;
        int end = -1;
        for (Range r : sorted) {
            if (start >= 0 && r.start() <= end) {
                end = Math.max(end, r.end());
                continue;
            }
            if (start >= 0) merged.add(Range.ofMinutes(start, end));
            start = r.start();
            end = r.end();
        }
        // A day can't be open longer than a day: a minute short keeps it a valid range
        if (start >= 0) merged.add(Range.ofMinutes(start, Math.min(end, start + DAY_MINUTES - 1)));
        return List.copyOf(merged);
    }

    // ── Asking ─────────────────────────────────────────────────────────────────

    /** Whether any hours were entered. */
    public boolean isKnown() {
        return !days.isEmpty();
    }

    /** The day's ranges; empty when closed (or nothing is known). */
    public List<Range> on(DayOfWeek day) {
        return days.getOrDefault(day, List.of());
    }

    /** Whether it opens at all that day. */
    public boolean isOpenOn(DayOfWeek day) {
        return !on(day).isEmpty();
    }

    /** Known to be closed all day: hours were entered, none for that day. */
    public boolean isClosedOn(DayOfWeek day) {
        return isKnown() && !isOpenOn(day);
    }

    /** "11:30–14:30, 17:30–22:00", or "Closed". */
    public String labelOn(DayOfWeek day) {
        List<Range> ranges = on(day);
        if (ranges.isEmpty()) return "Closed";
        StringJoiner joiner = new StringJoiner(", ");
        ranges.forEach(r -> joiner.add(r.getLabel()));
        return joiner.toString();
    }

    /** All seven days, Monday first, for the form. */
    public List<Day> getDays() {
        List<Day> result = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) result.add(new Day(day, on(day)));
        return result;
    }

    /** Days in a row with the same hours on one line, Monday first. Empty when not known. */
    public List<Line> getLines() {
        if (!isKnown()) return List.of();
        List<Line> lines = new ArrayList<>();
        DayOfWeek[] all = DayOfWeek.values();
        int i = 0;
        while (i < all.length) {
            int last = i;
            while (last + 1 < all.length && on(all[last + 1]).equals(on(all[i]))) last++;
            lines.add(new Line(all[i], all[last], labelOn(all[i]), !isOpenOn(all[i])));
            i = last + 1;
        }
        return lines;
    }

    /**
     * Each day's hours Monday first, separated by "|", with an empty entry for a day it's
     * closed: "|11:30–14:30, 17:30–22:00|…". For the order forms' script; null when not known.
     */
    public String getDayLabels() {
        if (!isKnown()) return null;
        StringJoiner joiner = new StringJoiner("|");
        for (DayOfWeek day : DayOfWeek.values()) joiner.add(isOpenOn(day) ? labelOn(day) : "");
        return joiner.toString();
    }

    /** Whether it's open at that moment, including a range from the day before that runs past midnight. */
    public boolean isOpenAt(LocalDateTime when) {
        return openRangeAt(when) != null;
    }

    private Range openRangeAt(LocalDateTime when) {
        LocalTime time = when.toLocalTime();
        for (Range r : on(when.getDayOfWeek().minus(1))) {
            if (r.isOpenNextDayAt(time)) return r;
        }
        for (Range r : on(when.getDayOfWeek())) {
            if (r.isOpenAt(time)) return r;
        }
        return null;
    }

    /** Open or closed at that moment, and until when or when it opens next. Null when not known. */
    public Status statusAt(LocalDateTime when) {
        if (!isKnown()) return null;
        Range open = openRangeAt(when);
        if (open != null) {
            return new Status(true, "Open now", "until " + (open.closes().equals(LocalTime.MIDNIGHT)
                    ? "midnight" : open.getClosesText()));
        }
        DayOfWeek today = when.getDayOfWeek();
        String headline = isOpenOn(today) ? "Closed now" : "Closed today";
        LocalTime time = when.toLocalTime();
        for (Range r : on(today)) {
            if (r.opens().isAfter(time)) return new Status(false, headline, "opens at " + r.getOpensText());
        }
        for (int ahead = 1; ahead <= 7; ahead++) {
            DayOfWeek day = today.plus(ahead);
            if (isOpenOn(day)) {
                String dayText = ahead == 1 ? "tomorrow" : ahead == 7 ? "next " + Weekdays.fullName(day)
                        : Weekdays.fullName(day);
                return new Status(false, headline, "opens " + dayText + " at " + on(day).get(0).getOpensText());
            }
        }
        return new Status(false, headline, null);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof OpeningHours other && days.equals(other.days);
    }

    @Override
    public int hashCode() {
        return days.hashCode();
    }

    @Override
    public String toString() {
        return String.valueOf(format());
    }
}
