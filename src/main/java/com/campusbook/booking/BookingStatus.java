package com.campusbook.booking;

import java.util.Set;

public enum BookingStatus {
    EN_ATTENTE,
    CONFIRMEE,
    REFUSEE,
    ANNULEE;

    /** Statuses that keep the room busy. Same list as the constraint bookings_no_overlap. */
    public static final Set<BookingStatus> BLOCKING = Set.of(EN_ATTENTE, CONFIRMEE);
}
