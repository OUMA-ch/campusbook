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
            throw new InvalidRequestException("Le début et la fin sont obligatoires.");
        }
        if (!end.isAfter(start)) {
            throw new InvalidRequestException("L'heure de fin doit être après l'heure de début.");
        }
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw new InvalidRequestException("Le début et la fin doivent être le même jour.");
        }
        if (isPast(start)) {
            throw new InvalidRequestException("Le début ne doit pas être dans le passé.");
        }
        return new TimeSlot(start, end);
    }

    /** A slot that has already started cannot be booked any more. */
    public boolean isPast(LocalDateTime start) {
        return start.isBefore(LocalDateTime.now(clock));
    }

    /** Would this slot respect the date rules? Used to show what can be clicked in the planning. */
    public boolean isBookable(Role role, LocalDateTime start, LocalDateTime end) {
        try {
            checkAdvanceLimit(role, validSlot(start, end));
            return true;
        } catch (InvalidRequestException ex) {
            return false;
        }
    }

    public BookingRules rulesFor(Role role) {
        LocalDate today = LocalDate.now(clock);
        return role == Role.ETUDIANT
                ? new BookingRules(true, today, lastDayOfStudent(), FrenchText.duration(properties.studentMaxPerDay()))
                : new BookingRules(false, today, null, null);
    }

    private LocalDate lastDayOfStudent() {
        return LocalDate.now(clock).plusDays(properties.studentMaxAdvanceDays());
    }

    /** Only the date counts: on the last allowed day, every hour is accepted. */
    public void checkAdvanceLimit(Role role, TimeSlot slot) {
        if (role != Role.ETUDIANT) {
            return;
        }
        if (slot.start().toLocalDate().isAfter(lastDayOfStudent())) {
            throw new InvalidRequestException("Un étudiant peut réserver au maximum "
                    + properties.studentMaxAdvanceDays() + " jours à l'avance.");
        }
    }
}
