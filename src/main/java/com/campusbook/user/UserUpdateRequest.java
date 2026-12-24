package com.campusbook.user;

/** Body of PUT /api/users/{id}. A missing password keeps the current one. */
public record UserUpdateRequest(String name, String role, String password) {

    /** The generated toString() would show the password if the request is ever logged. */
    @Override
    public String toString() {
        return "UserUpdateRequest[name=" + name + ", role=" + role + ", password=***]";
    }
}
