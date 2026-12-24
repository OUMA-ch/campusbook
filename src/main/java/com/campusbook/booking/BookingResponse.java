package com.campusbook.booking;

import java.time.LocalDateTime;

public record BookingResponse(Long id, BookedRoom room, LocalDateTime startTime, LocalDateTime endTime,
                              String purpose, BookingStatus status, String rejectionReason,
                              LocalDateTime createdAt) {

    public record BookedRoom(Long id, String name) {
    }

    /** Must be called inside a transaction: it reads the room. */
    public static BookingResponse from(Booking booking) {
        return new BookingResponse(booking.getId(),
                new BookedRoom(booking.getRoom().getId(), booking.getRoom().getName()),
                booking.getSlot().start(), booking.getSlot().end(),
                booking.getPurpose(), booking.getStatus(), booking.getRejectionReason(),
                booking.getCreatedAt());
    }
}
