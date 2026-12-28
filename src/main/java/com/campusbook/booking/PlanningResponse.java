package com.campusbook.booking;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The planning of one day, for every logged-in user. Never add the name, the email or the purpose
 * of a booking here: most of them belong to someone else.
 *
 * @param hours the columns: 8 means from 08:00 to 09:00
 */
public record PlanningResponse(LocalDate date, List<Integer> hours, List<RoomRow> rooms) {

    /** One cell per hour, in the same order as the columns. */
    public record RoomRow(Long id, String name, int capacity, List<Cell> cells) {
    }

    /**
     * @param bookings empty when the room is free during the whole hour
     * @param bookable free, and the date rules allow this user to book this hour
     * @param past     the hour has already started, so nobody can book it any more
     */
    public record Cell(int hour, boolean bookable, boolean past, List<BusySlot> bookings) {
    }

    /** @param mine the booking belongs to the user who asks */
    public record BusySlot(LocalDateTime startTime, LocalDateTime endTime, BookingStatus status, boolean mine) {
    }
}
