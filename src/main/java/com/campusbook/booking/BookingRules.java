package com.campusbook.booking;

import java.time.LocalDate;

/**
 * What a user must know before booking.
 *
 * @param needsApproval the booking waits for the decision of an admin
 * @param lastDay       last day that can be booked, null without limit
 * @param maxPerDay     longest total time per day ("2 h"), null without limit
 */
public record BookingRules(boolean needsApproval, LocalDate today, LocalDate lastDay, String maxPerDay) {
}
