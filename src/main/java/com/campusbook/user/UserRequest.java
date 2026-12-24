package com.campusbook.user;

/** Body of POST /api/users. The role is a String so the service can give a clear 400 message. */
public record UserRequest(String name, String email, String password, String role) {

    /** The generated toString() would show the password if the request is ever logged. */
    @Override
    public String toString() {
        return "UserRequest[name=" + name + ", email=" + email + ", password=***, role=" + role + "]";
    }
}
