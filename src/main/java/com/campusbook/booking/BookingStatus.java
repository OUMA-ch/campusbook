package com.campusbook.booking;

import java.util.Set;

public enum BookingStatus {
    EN_ATTENTE("En attente"),
    CONFIRMEE("Confirmée"),
    REFUSEE("Refusée"),
    ANNULEE("Annulée");

    /** Statuses that keep the room busy. Same list as the constraint bookings_no_overlap. */
    public static final Set<BookingStatus> BLOCKING = Set.of(EN_ATTENTE, CONFIRMEE);

    private final String label;

    BookingStatus(String label) {
        this.label = label;
    }

    /** The text shown to the users. */
    public String label() {
        return label;
    }
}
