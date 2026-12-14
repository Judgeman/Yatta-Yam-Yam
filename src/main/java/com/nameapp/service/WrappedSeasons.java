package com.nameapp.service;

import com.nameapp.model.WrappedSeason;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * When the year-end review ("Wrapped") of a year is offered. A year's review opens
 * before Christmas with the orders so far and stays through January, when its figures
 * are final: by default from 15 December of that year (start) to 31 January of the
 * next (end). From the start on, /wrapped offers that year (and keeps it for good);
 * from start to end every page also shows a small hint linking to it.
 *
 * Start and end can be set per year on /wrapped/setup (table wrapped_season), e.g.
 * Wrapped 2026 only from Monday, 21 December 2026. Years without a setting follow the
 * default. An instance holds the settings read at one moment; WrappedSeasonService
 * reads them.
 */
public final class WrappedSeasons {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    /**
     * One year's season: from start on the review of that year is offered, up to and
     * including end the hint shows. custom: set on /wrapped/setup instead of the default.
     */
    public record Season(int year, LocalDate start, LocalDate end, boolean custom) {

        /** Whether the hint shows on this day. */
        public boolean contains(LocalDate day) {
            return !day.isBefore(start) && !day.isAfter(end);
        }

        public boolean hasOpened(LocalDate today) {
            return !today.isBefore(start);
        }

        public boolean isOver(LocalDate today) {
            return today.isAfter(end);
        }

        public LocalDate defaultStart() {
            return WrappedSeasons.defaultStart(year);
        }

        public LocalDate defaultEnd() {
            return WrappedSeasons.defaultEnd(year);
        }
    }

    private final Map<Integer, Season> custom;

    private WrappedSeasons(Map<Integer, Season> custom) {
        this.custom = custom;
    }

    /** Every year with the default season. */
    public static WrappedSeasons defaults() {
        return new WrappedSeasons(Map.of());
    }

    /** The default, except for the years set on /wrapped/setup. */
    public static WrappedSeasons of(Collection<WrappedSeason> settings) {
        Map<Integer, Season> custom = new HashMap<>();
        for (WrappedSeason s : settings) {
            custom.put(s.getReviewYear(), new Season(s.getReviewYear(), s.getStartDate(), s.getEndDate(), true));
        }
        return new WrappedSeasons(custom);
    }

    // ── Default and limits ────────────────────────────────────────────────────

    /** The usual start: 15 December of the year. */
    public static LocalDate defaultStart(int year) {
        return LocalDate.of(year, 12, 15);
    }

    /** The usual end: 31 January of the next year. */
    public static LocalDate defaultEnd(int year) {
        return LocalDate.of(year + 1, 1, 31);
    }

    /** A review opens at the earliest on 1 November of its year (guards against a slip of the month)… */
    public static LocalDate earliestStart(int year) {
        return LocalDate.of(year, 11, 1);
    }

    /** …and at the latest on 31 March of the next year. */
    public static LocalDate latestStart(int year) {
        return LocalDate.of(year + 1, 3, 31);
    }

    /** The hint shows at the latest until 31 December of the next year. */
    public static LocalDate latestEnd(int year) {
        return LocalDate.of(year + 1, 12, 31);
    }

    /** What is wrong with a season for this year, or empty if it can be saved. */
    public static Optional<String> problem(int year, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            return Optional.of("Please enter both days.");
        }
        if (start.isBefore(earliestStart(year)) || start.isAfter(latestStart(year))) {
            return Optional.of("Wrapped " + year + " can open between " + DAY.format(earliestStart(year))
                    + " and " + DAY.format(latestStart(year)) + ".");
        }
        if (end.isBefore(start)) {
            return Optional.of("The hint can't end before Wrapped " + year + " opens.");
        }
        if (end.isAfter(latestEnd(year))) {
            return Optional.of("The hint for Wrapped " + year + " can show until "
                    + DAY.format(latestEnd(year)) + " at the latest.");
        }
        return Optional.empty();
    }

    // ── The rules ─────────────────────────────────────────────────────────────

    /** The season of this year: as set on /wrapped/setup, else the default. */
    public Season season(int year) {
        Season season = custom.get(year);
        return season != null ? season : new Season(year, defaultStart(year), defaultEnd(year), false);
    }

    /** The day the review of this year opens. */
    public LocalDate start(int year) {
        return season(year).start();
    }

    /** Whether the review of this year may be shown: from its start on, for good. */
    public boolean isAvailable(int year, LocalDate today) {
        return season(year).hasOpened(today);
    }

    /** Whether the year is not over yet (its review shows the orders so far). */
    public static boolean isRunning(int year, LocalDate today) {
        return year >= today.getYear();
    }

    /**
     * The year whose hint shows on every page today, or null outside every season: in
     * December the running year (orders so far), in January the past one (final figures).
     * Should two seasons overlap, the newer year wins.
     */
    public Integer hintYear(LocalDate today) {
        for (int year = today.getYear(); year >= today.getYear() - 1; year--) {
            if (season(year).contains(today)) return year;
        }
        return null;
    }

    /** The next review to open after today: last year's if it opens late, else this or next year's. */
    public Season next(LocalDate today) {
        for (int year = today.getYear() - 1; year <= today.getYear() + 1; year++) {
            if (!season(year).hasOpened(today)) return season(year);
        }
        return season(today.getYear() + 1);
    }

    /**
     * The day the test preview (WrappedPreview) acts as if it were: the start of the next
     * review to open, as long as that is the running year's or last year's. Once those
     * have opened, the real day.
     */
    public LocalDate previewDate(LocalDate today) {
        Season next = next(today);
        return next.year() <= today.getYear() ? next.start() : today;
    }
}
