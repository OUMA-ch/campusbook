package com.campusbook.booking;

import java.time.Duration;
import java.time.LocalDateTime;

/** The end is excluded: 10:00-12:00 and 12:00-14:00 do not overlap. */
public record TimeSlot(LocalDateTime start, LocalDateTime end) {

    public boolean overlaps(TimeSlot other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }

    public LocalDateTime startOfDay() {
        return start.toLocalDate().atStartOfDay();
    }

    public LocalDateTime startOfNextDay() {
        return startOfDay().plusDays(1);
    }
}
