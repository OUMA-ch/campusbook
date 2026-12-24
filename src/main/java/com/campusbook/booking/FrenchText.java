package com.campusbook.booking;

import java.time.Duration;

/** Small texts shown to the users. */
final class FrenchText {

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
}
