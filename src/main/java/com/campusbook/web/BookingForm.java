package com.campusbook.web;

/** The fields of the booking page, as typed. There is no user: it comes from the login. */
public record BookingForm(Long roomId, String date, String start, String end, String purpose) {
}
