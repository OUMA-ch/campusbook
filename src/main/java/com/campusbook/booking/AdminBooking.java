package com.campusbook.booking;

import java.time.LocalDateTime;

/** A booking seen by an admin, with the actions that would work now. */
public record AdminBooking(OwnedBookingResponse booking, boolean approvable, boolean cancellable) {

    /** Must be called inside a transaction: it reads the room and the user. */
    static AdminBooking from(Booking booking, LocalDateTime now) {
        return new AdminBooking(OwnedBookingResponse.from(booking), booking.isApprovable(now),
                booking.isCancellable(true, now));
    }
}
