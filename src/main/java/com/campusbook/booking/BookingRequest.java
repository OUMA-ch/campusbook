package com.campusbook.booking;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.OptBoolean;

/**
 * Body of POST /api/bookings. There is no user here on purpose: it comes from the login.
 * Times are campus local times. A time zone ("Z", "+01:00") is refused instead of being silently
 * ignored, which would book the wrong hour.
 */
public record BookingRequest(
        Long roomId,
        @JsonFormat(pattern = TIME_PATTERN, lenient = OptBoolean.FALSE) LocalDateTime startTime,
        @JsonFormat(pattern = TIME_PATTERN, lenient = OptBoolean.FALSE) LocalDateTime endTime,
        String purpose) {

    static final String TIME_PATTERN = "uuuu-MM-dd'T'HH:mm[:ss]";
}
