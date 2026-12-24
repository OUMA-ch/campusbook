package com.campusbook.booking;

import java.time.LocalDateTime;

import com.campusbook.booking.BookingResponse.BookedRoom;

/** A booking with its owner, for the admin only. */
public record OwnedBookingResponse(Long id, Owner owner, BookedRoom room, LocalDateTime startTime,
                                   LocalDateTime endTime, String purpose, BookingStatus status,
                                   String rejectionReason, LocalDateTime createdAt) {

    public record Owner(Long id, String name, String email) {
    }

    /** Must be called inside a transaction: it reads the room and the user. */
    public static OwnedBookingResponse from(Booking booking) {
        BookingResponse common = BookingResponse.from(booking);
        Owner owner = new Owner(booking.getUser().getId(), booking.getUser().getName(),
                booking.getUser().getEmail());
        return new OwnedBookingResponse(common.id(), owner, common.room(), common.startTime(), common.endTime(),
                common.purpose(), common.status(), common.rejectionReason(), common.createdAt());
    }
}
