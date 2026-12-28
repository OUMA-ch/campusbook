package com.campusbook.web;

/**
 * The fields of an account, as typed. The password is not here on purpose: what is in a form can be
 * shown again, and a password must never be.
 */
public record UserForm(String name, String email, String role) {
}
