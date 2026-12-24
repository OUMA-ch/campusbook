package com.campusbook.web;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import com.campusbook.error.InvalidRequestException;

/**
 * Reads the text of the form fields. The forms keep plain text, so a wrong value can be shown
 * again as it was typed. An empty field gives null: the services decide if it is required.
 */
final class FormValues {

    private FormValues() {
    }

    static LocalDateTime dateTime(String date, String time) {
        if (isEmpty(date) || isEmpty(time)) {
            return null;
        }
        try {
            return LocalDate.parse(date.strip()).atTime(LocalTime.parse(time.strip()));
        } catch (DateTimeException ex) {
            throw new InvalidRequestException("La date ou l'heure n'a pas le bon format.");
        }
    }

    static Integer number(String label, String value) {
        if (isEmpty(value)) {
            return null;
        }
        try {
            return Integer.valueOf(value.strip());
        } catch (NumberFormatException ex) {
            throw new InvalidRequestException(label + " doit être un nombre entier.");
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isBlank();
    }
}
