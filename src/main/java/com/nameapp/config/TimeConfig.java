package com.nameapp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;

/**
 * The clock for what depends on the time of day where the restaurants are, such as whether
 * one is open right now. It runs in the restaurants' time zone (yatta.time-zone, default
 * Europe/Berlin), not the server's: a server on UTC would be an hour off in winter and two
 * in summer, and around midnight even on the wrong day.
 */
@Configuration
public class TimeConfig {

    public static final String DEFAULT_ZONE = "Europe/Berlin";

    @Bean
    public Clock clock(@Value("${yatta.time-zone:" + DEFAULT_ZONE + "}") String zone) {
        return Clock.system(zone(zone));
    }

    /** The zone named, e.g. "Europe/Berlin"; Europe/Berlin when empty. Refuses unknown names. */
    static ZoneId zone(String name) {
        if (name == null || name.isBlank()) return ZoneId.of(DEFAULT_ZONE);
        try {
            return ZoneId.of(name.trim());
        } catch (DateTimeException e) {
            throw new IllegalStateException("yatta.time-zone (YATTA_TIME_ZONE): \"" + name.trim()
                    + "\" is not a time zone. Use a name like " + DEFAULT_ZONE + ".", e);
        }
    }
}
