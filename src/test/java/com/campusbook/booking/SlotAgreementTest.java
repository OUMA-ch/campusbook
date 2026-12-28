package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.booking.PlanningResponse.Cell;
import com.campusbook.error.ConflictException;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/**
 * The planning, the search and the booking use three different queries: they must give the same
 * answer. Real database, rolled back after the test.
 */
@SpringBootTest
@Transactional
class SlotAgreementTest {

    private static final String EMAIL = "test-agreement@campus.test";
    private static final LocalDateTime ONE_PM = LocalDateTime.of(2030, 3, 5, 13, 0);

    @Autowired
    private PlanningService planningService;

    @Autowired
    private AvailabilityService availabilityService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private UserRepository userRepository;

    @TestBean
    private Clock clock;

    static Clock clock() {
        ZoneId zone = ZoneId.of("Africa/Casablanca");
        return Clock.fixed(LocalDateTime.of(2030, 3, 4, 9, 0).atZone(zone).toInstant(), zone);
    }

    private Room room;

    /** Free at 13:00, booked from 14:00 to 16:00. */
    @BeforeEach
    void setUp() {
        User prof = userRepository.save(new User("TEST agreement", EMAIL, "not-a-hash", Role.PROF));
        room = roomRepository.save(new Room("TEST agreement", 10, Set.of()));
        bookingRepository.saveAndFlush(new Booking(room, prof,
                new TimeSlot(ONE_PM.plusHours(1), ONE_PM.plusHours(3)), "TEST", BookingStatus.CONFIRMEE,
                ONE_PM.minusDays(1)));
    }

    @Test
    void planningSearchAndBookingAgree() {
        assertThat(cell(13).bookable()).isTrue();
        assertThat(cell(14).bookable()).isFalse();
        assertThat(cell(14).bookings()).hasSize(1);
        assertThat(isFound(1)).isTrue();
        assertThat(isFound(3)).isFalse();

        assertThat(book(1).status()).isEqualTo(BookingStatus.CONFIRMEE);
        assertThatThrownBy(() -> book(3))
                .isInstanceOf(ConflictException.class)
                .hasMessage("La salle est réservée de 13:00 à 14:00 et de 14:00 à 16:00.");

        // The accepted booking is now seen by the two others.
        assertThat(cell(13).bookable()).isFalse();
        assertThat(isFound(1)).isFalse();
    }

    /** The same refusal when 13:00 is still free: only the part from 14:00 is taken. */
    @Test
    void partlyTakenSlotIsRefused() {
        assertThatThrownBy(() -> book(3)).hasMessage("La salle est réservée de 14:00 à 16:00.");
    }

    private Cell cell(int hour) {
        PlanningResponse planning = planningService.findByDate(EMAIL, ONE_PM.toLocalDate());
        return planning.rooms().stream()
                .filter(row -> row.id().equals(room.getId()))
                .findFirst().orElseThrow()
                .cells().get(planning.hours().indexOf(hour));
    }

    private boolean isFound(int hours) {
        return availabilityService.findAvailable(EMAIL, ONE_PM, ONE_PM.plusHours(hours), null, List.of()).stream()
                .anyMatch(found -> found.id().equals(room.getId()));
    }

    private BookingResponse book(int hours) {
        return bookingService.create(EMAIL,
                new BookingRequest(room.getId(), ONE_PM, ONE_PM.plusHours(hours), "TEST"));
    }
}
