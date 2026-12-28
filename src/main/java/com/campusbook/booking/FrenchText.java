package com.campusbook.booking;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Small texts shown to the users. */
final class FrenchText {

    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private FrenchText() {
    }

    /** "2 h", "1 h 30" or "45 min". */
    static String duration(Duration duration) {
        long hours = duration.toHours();
        int minutes = duration.toMinutesPart();
        if (hours == 0) {
            return minutes + " min";
        }
        return minutes == 0 ? hours + " h" : "%d h %02d".formatted(hours, minutes);
    }

    /** "de 10:00 à 12:00, de 14:00 à 15:00 et de 16:00 à 17:00". */
    static String periods(List<TimeSlot> slots) {
        List<String> texts = slots.stream()
                .map(slot -> "de " + TIME.format(slot.start()) + " à " + TIME.format(slot.end()))
                .toList();
        int last = texts.size() - 1;
        return last < 1
                ? String.join("", texts)
                : String.join(", ", texts.subList(0, last)) + " et " + texts.get(last);
    }
}
