package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.booking.PlanningResponse.Cell;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/** The time is fixed: on the campus it is always 2030-03-04 09:30. */
@ExtendWith(MockitoExtension.class)
class PlanningServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 3, 4, 9, 30);
    private static final LocalDate TOMORROW = LocalDate.of(2030, 3, 5);

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private UserRepository userRepository;

    private PlanningService service;
    private final Room room = withId(new Room("A101", 30, Set.of()), 1L);
    private final Room otherRoom = withId(new Room("B202", 20, Set.of()), 2L);
    private final User student = withId(new User("student", "student", "x", Role.ETUDIANT), 1L);
    private final User prof = withId(new User("prof", "prof", "x", Role.PROF), 2L);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        BookingProperties properties = new BookingProperties(14, Duration.ofHours(2));
        service = new PlanningService(bookingRepository, roomRepository, userRepository,
                new TimeSlotValidator(clock, properties), clock);
        lenient().when(userRepository.findByEmailIgnoreCase("student")).thenReturn(Optional.of(student));
        lenient().when(userRepository.findByEmailIgnoreCase("prof")).thenReturn(Optional.of(prof));
        lenient().when(roomRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of(room, otherRoom));
    }

    @Test
    void withoutDateItIsTodayFrom8To20AndPastHoursAreClosed() {
        PlanningResponse planning = service.findByDate("prof", null);

        assertThat(planning.date()).isEqualTo(LocalDate.of(2030, 3, 4));
        assertThat(planning.hours()).hasSize(12).startsWith(8).endsWith(19);
        // 9:00 has already started at 9:30.
        assertThat(cell(planning, 9).bookable()).isFalse();
        assertThat(cell(planning, 9).past()).isTrue();
        assertThat(cell(planning, 10).bookable()).isTrue();
        assertThat(cell(planning, 10).past()).isFalse();
    }

    @ParameterizedTest(name = "{0}-{1}: columns {2} to {3}")
    @CsvSource({
            "10:00, 12:00, 8,  19",
            "07:30, 08:30, 7,  19",
            "19:00, 20:00, 8,  19",
            "19:30, 20:01, 8,  20",
            "06:00, 23:59, 6,  23",
    })
    void hoursGrowOnlyWhenABookingIsOutside(String start, String end, int first, int last) {
        dayHas(booking(room, prof, start, end));

        assertThat(service.findByDate("prof", TOMORROW).hours()).startsWith(first).endsWith(last);
    }

    /** A booking must end the same day: 23:00-24:00 cannot be booked. */
    @Test
    void lastHourOfTheDayIsNotBookable() {
        dayHas(booking(room, prof, "22:00", "23:30"));

        Cell last = service.findByDate("prof", TOMORROW).rooms().get(1).cells().getLast();

        assertThat(last.hour()).isEqualTo(23);
        assertThat(last.bookings()).isEmpty();
        assertThat(last.bookable()).isFalse();
    }

    @Test
    void eachBookingIsInItsRoomAndItsHours() {
        dayHas(booking(room, prof, "10:30", "12:00"), booking(room, student, "12:00", "13:00"));

        PlanningResponse planning = service.findByDate("student", TOMORROW);

        assertThat(cell(planning, 9).bookable()).isTrue();
        assertThat(cell(planning, 10).bookable()).isFalse();
        assertThat(cell(planning, 11).bookings()).singleElement().matches(busy -> !busy.mine());
        assertThat(cell(planning, 12).bookings()).singleElement().matches(PlanningResponse.BusySlot::mine);
        assertThat(cell(planning, 13).bookings()).isEmpty();
        assertThat(planning.rooms().get(1).cells()).allMatch(cell -> cell.bookings().isEmpty());
    }

    @Test
    void studentCannotClickAfterTheLastAllowedDay() {
        assertThat(cell(service.findByDate("student", LocalDate.of(2030, 3, 18)), 10).bookable()).isTrue();
        assertThat(cell(service.findByDate("student", LocalDate.of(2030, 3, 19)), 10))
                .matches(cell -> !cell.bookable() && !cell.past());
        assertThat(cell(service.findByDate("prof", LocalDate.of(2030, 3, 19)), 10).bookable()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1999-12-31", "2101-01-01", "+999999999-12-31"})
    void dateTooFarAwayIsRefused(LocalDate date) {
        assertThatThrownBy(() -> service.findByDate("prof", date)).isInstanceOf(InvalidRequestException.class);
    }

    private static Cell cell(PlanningResponse planning, int hour) {
        return planning.rooms().getFirst().cells().get(planning.hours().indexOf(hour));
    }

    private void dayHas(Booking... bookings) {
        lenient().when(bookingRepository.findInActiveRoomsBetween(any(), any(), any())).thenReturn(List.of(bookings));
    }

    private static Booking booking(Room room, User owner, String start, String end) {
        TimeSlot slot = new TimeSlot(LocalDateTime.parse("2030-03-05T" + start),
                LocalDateTime.parse("2030-03-05T" + end));
        return new Booking(room, owner, slot, "TD", BookingStatus.CONFIRMEE, NOW);
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
