package com.campusbook.error;

/** What the user reads about an HTTP error: no technical detail. Shared by the API and the error page. */
record ErrorText(String title, String message) {

    static ErrorText forStatus(int status) {
        return switch (status) {
            case 400 -> new ErrorText("Demande incorrecte",
                    "L'adresse ou une valeur envoyée n'est pas correcte.");
            case 403 -> new ErrorText("Accès refusé",
                    "Vous n'avez pas le droit de faire cette action, ou la page est restée ouverte trop longtemps.");
            case 404 -> new ErrorText("Page introuvable",
                    "Cette adresse n'existe pas, ou l'élément demandé n'existe plus.");
            case 405 -> new ErrorText("Action impossible",
                    "Cette adresse ne permet pas cette action.");
            default -> new ErrorText("Une erreur est survenue",
                    "La demande n'a pas pu être traitée. Réessayez dans un moment.");
        };
    }
}
