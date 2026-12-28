package com.campusbook.booking;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The filters of the history. Each one is optional: null means "all".
 *
 * @param date the day of the slot, not the day of the request
 */
public record BookingFilter(BookingStatus status, Long roomId, LocalDate date) {

    public BookingFilter {
        if (date != null) {
            PlanningService.checkYear(date);
        }
    }

    LocalDateTime from() {
        return date == null ? null : date.atStartOfDay();
    }

    LocalDateTime to() {
        return date == null ? null : date.plusDays(1).atStartOfDay();
    }
}
