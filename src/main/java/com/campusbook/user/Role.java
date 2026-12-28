package com.campusbook.user;

public enum Role {
    ADMIN("Administrateur"),
    PROF("Professeur"),
    ETUDIANT("Étudiant");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    /** The text shown to the users. */
    public String label() {
        return label;
    }
}
