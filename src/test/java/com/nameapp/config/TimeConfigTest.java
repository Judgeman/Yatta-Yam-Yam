package com.nameapp.config;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

/** Opening hours go by the restaurants' clock, not the server's. */
class TimeConfigTest {

    @Test
    void theClockRunsInTheZoneConfigured() {
        assertEquals(ZoneId.of("Europe/Berlin"), new TimeConfig().clock("Europe/Berlin").getZone());
        assertEquals(ZoneId.of("Europe/Lisbon"), new TimeConfig().clock(" Europe/Lisbon ").getZone());
    }

    @Test
    void withoutAZoneItIsBerlin() {
        assertEquals(ZoneId.of("Europe/Berlin"), new TimeConfig().clock("").getZone());
        assertEquals(ZoneId.of("Europe/Berlin"), new TimeConfig().clock(null).getZone());
    }

    @Test
    void anUnknownZoneStopsTheStartWithAMessage() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> new TimeConfig().clock("Kassel"));
        assertTrue(e.getMessage().contains("Kassel"), e.getMessage());
    }

    @Test
    void berlinIsAheadOfUtcByAnHourInWinterAndTwoInSummer() {
        ZoneId berlin = TimeConfig.zone("Europe/Berlin");
        assertEquals(LocalDateTime.of(2026, 12, 7, 12, 0),
                LocalDateTime.ofInstant(Instant.parse("2026-12-07T11:00:00Z"), berlin));
        assertEquals(LocalDateTime.of(2026, 7, 6, 13, 0),
                LocalDateTime.ofInstant(Instant.parse("2026-07-06T11:00:00Z"), berlin));
    }
}
