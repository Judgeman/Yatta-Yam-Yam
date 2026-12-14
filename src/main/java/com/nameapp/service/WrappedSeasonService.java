package com.nameapp.service;

import com.nameapp.model.WrappedSeason;
import com.nameapp.repository.WrappedSeasonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Reads and stores when the year-end review of a year is offered (see WrappedSeasons).
 * The day goes by the restaurants' time zone (the Clock from TimeConfig), so a review
 * opens at midnight there, not at midnight of the server.
 */
@Service
public class WrappedSeasonService {

    private final WrappedSeasonRepository repo;
    private final Clock clock;

    public WrappedSeasonService(WrappedSeasonRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    /** Today where the restaurants are. */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** The seasons as currently set (a handful of rows at most). */
    @Transactional(readOnly = true)
    public WrappedSeasons seasons() {
        return WrappedSeasons.of(repo.findAll());
    }

    /** Sets start and end for this year. Throws IllegalArgumentException with a readable message if they don't fit. */
    @Transactional
    public void save(int year, LocalDate start, LocalDate end) {
        WrappedSeasons.problem(year, start, end).ifPresent(problem -> {
            throw new IllegalArgumentException(problem);
        });
        WrappedSeason season = repo.findById(year).orElseGet(() -> new WrappedSeason(year, start, end));
        season.setStartDate(start);
        season.setEndDate(end);
        repo.save(season);
    }

    /** Back to the default for this year (15 December to 31 January). */
    @Transactional
    public void reset(int year) {
        repo.deleteById(year);
    }
}
