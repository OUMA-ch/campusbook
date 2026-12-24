package com.campusbook.booking;

/** A booking seen by its owner, with the right to cancel it now. */
public record MyBooking(BookingResponse booking, boolean cancellable) {
}
