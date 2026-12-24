package com.campusbook.booking;

/** Body of POST /api/bookings/{id}/reject. */
public record RejectionRequest(String reason) {
}
