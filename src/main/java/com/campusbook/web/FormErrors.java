package com.campusbook.web;

import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;

import jakarta.servlet.http.HttpServletResponse;

/** Shows the same page again with the reason: 400 for a wrong value, 409 for a conflict. */
final class FormErrors {

    /** Two admins at the same moment: the UNIQUE constraint of the database refused the second one. */
    static final String NAME_JUST_TAKEN = "Ce nom vient d'être utilisé par quelqu'un d'autre.";

    private FormErrors() {
    }

    static void invalid(Model model, HttpServletResponse response, String message) {
        show(model, response, HttpStatus.BAD_REQUEST, message);
    }

    static void conflict(Model model, HttpServletResponse response, String message) {
        show(model, response, HttpStatus.CONFLICT, message);
    }

    private static void show(Model model, HttpServletResponse response, HttpStatus status, String message) {
        model.addAttribute("error", message);
        response.setStatus(status.value());
    }
}
