package com.campusbook.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The only source of "now": the server may run in another time zone, and tests need a fixed time.
 * Never call LocalDateTime.now() without this clock.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock(@Value("${campusbook.time-zone}") ZoneId zone) {
        return Clock.system(zone);
    }
}
