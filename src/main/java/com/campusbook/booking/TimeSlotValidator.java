package com.campusbook.booking;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.stereotype.Component;

import com.campusbook.error.InvalidRequestException;
import com.campusbook.user.Role;

/** Date rules shared by the booking and the search, so both always give the same answer. */
@Component
public class TimeSlotValidator {

    private final Clock clock;
    private final BookingProperties properties;

    public TimeSlotValidator(Clock clock, BookingProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public TimeSlot validSlot(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            throw new InvalidRequestException("Start and end times are required");
        }
        if (!end.isAfter(start)) {
            throw new InvalidRequestException("End time must be after start time");
        }
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw new InvalidRequestException("Start and end must be on the same day");
        }
        if (start.isBefore(LocalDateTime.now(clock))) {
            throw new InvalidRequestException("Start time must not be in the past");
        }
        return new TimeSlot(start, end);
    }

    /** Only the date counts: on the last allowed day, every hour is accepted. */
    public void checkAdvanceLimit(Role role, TimeSlot slot) {
        if (role != Role.ETUDIANT) {
            return;
        }
        LocalDate lastDay = LocalDate.now(clock).plusDays(properties.studentMaxAdvanceDays());
        if (slot.start().toLocalDate().isAfter(lastDay)) {
            throw new InvalidRequestException("A student can book at most "
                    + properties.studentMaxAdvanceDays() + " days in advance");
        }
    }
}
