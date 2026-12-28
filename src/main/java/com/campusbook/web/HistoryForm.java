package com.campusbook.web;

import org.springframework.web.util.UriComponentsBuilder;

import com.campusbook.booking.BookingFilter;

/** The filters of the history, as typed. */
public record HistoryForm(String status, String roomId, String date) {

    BookingFilter toFilter() {
        return new BookingFilter(FormValues.status(status), FormValues.id("La salle choisie", roomId),
                FormValues.date(date));
    }

    /** The address of the list with its filters, so the links to the other pages keep them. */
    static String path(BookingFilter filter) {
        UriComponentsBuilder path = UriComponentsBuilder.fromPath("/admin/historique");
        if (filter.status() != null) {
            path.queryParam("status", filter.status());
        }
        if (filter.roomId() != null) {
            path.queryParam("roomId", filter.roomId());
        }
        if (filter.date() != null) {
            path.queryParam("date", filter.date());
        }
        return path.toUriString();
    }
}
