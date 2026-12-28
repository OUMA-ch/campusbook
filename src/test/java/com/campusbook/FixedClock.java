package com.campusbook;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** For @TestBean: classes that name the same method also share the same Spring context, which starts once. */
public final class FixedClock {

    public static final String MARCH_4_2030_AT_9 = "com.campusbook.FixedClock#march4At9";

    private FixedClock() {
    }

    static Clock march4At9() {
        ZoneId zone = ZoneId.of("Africa/Casablanca");
        return Clock.fixed(LocalDateTime.of(2030, 3, 4, 9, 0).atZone(zone).toInstant(), zone);
    }
}
