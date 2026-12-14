package com.nameapp.service;

import com.nameapp.model.WrappedSeason;
import com.nameapp.repository.WrappedSeasonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Storing the days of a year's Wrapped from /wrapped/setup. */
class WrappedSeasonServiceTest {

    private WrappedSeasonRepository repo;
    private WrappedSeasonService service;

    @BeforeEach
    void setUp() {
        repo = mock(WrappedSeasonRepository.class);
        when(repo.findById(any())).thenReturn(Optional.empty());
        // Sunday, 20 December 2026, 23:30 UTC: already Monday in Berlin
        Clock clock = Clock.fixed(Instant.parse("2026-12-20T23:30:00Z"), ZoneId.of("Europe/Berlin"));
        service = new WrappedSeasonService(repo, clock);
    }

    @Test
    void todayGoesByTheRestaurantsTimeZone() {
        assertEquals(LocalDate.of(2026, 12, 21), service.today());
    }

    @Test
    void savesANewYear() {
        service.save(2026, LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 31));

        ArgumentCaptor<WrappedSeason> saved = ArgumentCaptor.forClass(WrappedSeason.class);
        verify(repo).save(saved.capture());
        assertEquals(2026, saved.getValue().getReviewYear());
        assertEquals(LocalDate.of(2026, 12, 21), saved.getValue().getStartDate());
        assertEquals(LocalDate.of(2027, 1, 31), saved.getValue().getEndDate());
    }

    @Test
    void changesAYearAlreadySet() {
        WrappedSeason existing = new WrappedSeason(2026, LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 31));
        when(repo.findById(2026)).thenReturn(Optional.of(existing));

        service.save(2026, LocalDate.of(2026, 12, 22), LocalDate.of(2027, 2, 7));

        verify(repo).save(existing);
        assertEquals(LocalDate.of(2026, 12, 22), existing.getStartDate());
        assertEquals(LocalDate.of(2027, 2, 7), existing.getEndDate());
    }

    @Test
    void refusesDaysThatDoNotFit() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.save(2026, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 1)));
        assertEquals("The hint can't end before Wrapped 2026 opens.", e.getMessage());
        verify(repo, never()).save(any());
    }

    @Test
    void resetGoesBackToTheDefault() {
        service.reset(2026);
        verify(repo).deleteById(2026);
    }
}
