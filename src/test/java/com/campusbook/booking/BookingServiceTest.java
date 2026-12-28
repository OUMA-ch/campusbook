package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;
import com.campusbook.notification.NotificationService;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/** The time is fixed: on the campus it is always 2030-03-04 09:00. */
@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 3, 4, 9, 0);
    private static final String TOMORROW = "2030-03-05";

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    private BookingService service;

    private final Room roomA = room(1L, "A101");
    private final Room roomB = room(2L, "B202");

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        BookingProperties properties = new BookingProperties(14, Duration.ofHours(2));
        service = new BookingService(bookingRepository, roomRepository, userRepository,
                new TimeSlotValidator(clock, properties), properties, clock,
                new BookingNotifier(notificationService, userRepository));

        for (Role role : Role.values()) {
            lenient().when(userRepository.findByEmailForUpdate(role.name())).thenReturn(Optional.of(user(role)));
        }
        lenient().when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(roomA));
        lenient().when(roomRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(roomB));
        lenient().when(bookingRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    // ---- overlap: room A101 is booked from 10:00 to 12:00 ----

    @ParameterizedTest(name = "{0}-{1}: {2}")
    @CsvSource({
            "09:00, 11:00, partial at the start",
            "11:00, 13:00, partial at the end",
            "10:00, 12:00, identical",
            "10:30, 11:30, included",
            "09:30, 12:30, around",
            "11:59, 12:59, one minute",
    })
    void overlappingSlotIsAConflict(String start, String end, String label) {
        roomHas(roomA, "10:00", "12:00");

        assertThatThrownBy(() -> service.create("PROF", request(1L, start, end)))
                .isInstanceOf(ConflictException.class);
        verify(bookingRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({"12:00, 14:00", "08:00, 10:00"})
    void touchingSlotsAreAccepted(String start, String end) {
        roomHas(roomA, "10:00", "12:00");

        assertThatCode(() -> service.create("PROF", request(1L, start, end))).doesNotThrowAnyException();
    }

    @Test
    void sameSlotInAnotherRoomIsAccepted() {
        roomHas(roomA, "10:00", "12:00");

        assertThat(service.create("PROF", request(2L, "10:00", "12:00")).room().name()).isEqualTo("B202");
    }

    @Test
    void onlyPendingAndConfirmedBookingsBlock() {
        assertThat(BookingStatus.BLOCKING)
                .containsExactlyInAnyOrder(BookingStatus.EN_ATTENTE, BookingStatus.CONFIRMEE);
    }

    // ---- invalid requests ----

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "2030-03-05T12:00, 2030-03-05T10:00", // end before start
            "2030-03-05T10:00, 2030-03-05T10:00", // empty slot
            "2030-03-03T10:00, 2030-03-03T11:00", // yesterday
            "2030-03-04T08:59, 2030-03-04T10:00", // one minute ago
            "2030-03-05T23:00, 2030-03-06T01:00", // two days
            "2030-03-05T23:00, 2030-03-06T00:00", // midnight is already the next day
            ", 2030-03-05T10:00",
            "2030-03-05T10:00, ",
    })
    void invalidDatesAreRefused(LocalDateTime start, LocalDateTime end) {
        assertThatThrownBy(() -> service.create("PROF", new BookingRequest(1L, start, end, "TD")))
                .isInstanceOf(InvalidRequestException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void bookingStartingNowIsAccepted() {
        assertThatCode(() -> service.create("PROF", new BookingRequest(1L, NOW, NOW.plusHours(1), "TD")))
                .doesNotThrowAnyException();
    }

    /** 09:00 UTC is 10:00 in a zone at UTC+1: a slot at 09:30 there is already in the past. */
    @Test
    void nowIsReadInTheZoneOfTheClock() {
        Clock clock = Clock.fixed(Instant.parse("2030-03-04T09:00:00Z"), ZoneOffset.ofHours(1));
        TimeSlotValidator validator = new TimeSlotValidator(clock,
                new BookingProperties(14, Duration.ofHours(2)));

        assertThatThrownBy(() -> validator.validSlot(
                LocalDateTime.parse("2030-03-04T09:30"), LocalDateTime.parse("2030-03-04T11:00")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatCode(() -> validator.validSlot(
                LocalDateTime.parse("2030-03-04T10:00"), LocalDateTime.parse("2030-03-04T11:00")))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void purposeIsRequired(String purpose) {
        assertThatThrownBy(() -> service.create("PROF", requestWithPurpose(purpose)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void purposeHasAtMost255Characters() {
        assertThat(service.create("PROF", requestWithPurpose("x".repeat(255))).purpose()).hasSize(255);
        assertThatThrownBy(() -> service.create("PROF", requestWithPurpose("x".repeat(256))))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void roomIdIsRequired() {
        assertThatThrownBy(() -> service.create("PROF", request(null, "10:00", "12:00")))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void unknownOrInactiveRoomIsNotFound() {
        roomB.update("B202", 20, Set.of(), false);

        assertThatThrownBy(() -> service.create("ADMIN", request(2L, "10:00", "12:00")))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.create("ADMIN", request(99L, "10:00", "12:00")))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- limits of the student ----

    @Test
    void studentCanBookExactlyTwoHours() {
        assertThatCode(() -> service.create("ETUDIANT", request(1L, "10:00", "12:00")))
                .doesNotThrowAnyException();
    }

    @Test
    void studentCannotBookMoreThanTwoHours() {
        assertThatThrownBy(() -> service.create("ETUDIANT", request(1L, "10:00", "12:01")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void dailyLimitAddsTheBookingsOfAllRooms() {
        studentHas(roomB, "08:00", "09:30");

        assertThatCode(() -> service.create("ETUDIANT", request(1L, "14:00", "14:30")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> service.create("ETUDIANT", request(1L, "14:00", "14:31")))
                .isInstanceOf(ConflictException.class);
    }

    @ParameterizedTest(name = "{0}-{1} booked, {2}-{3} asked")
    @CsvSource(delimiter = '|', value = {
            "08:00 | 09:30 | 14:00 | 15:00 | vous avez déjà réservé 1 h 30 le 05/03/2030, il vous reste 30 min.",
            "08:00 | 10:00 | 14:00 | 14:30 | vous avez déjà réservé 2 h le 05/03/2030, il ne vous reste plus de temps ce jour-là.",
            "08:00 | 11:00 | 14:00 | 14:30 | vous avez déjà réservé 3 h le 05/03/2030, il ne vous reste plus de temps ce jour-là.",
    })
    void dailyLimitSaysWhatIsBookedAndWhatIsLeft(String from, String to, String start, String end, String message) {
        studentHas(roomB, from, to);

        assertThatThrownBy(() -> service.create("ETUDIANT", request(1L, start, end)))
                .hasMessage("Limite de 2 h par jour dépassée : " + message);
    }

    /** Another hour would not help a request that is too long: the limit is the useful answer. */
    @Test
    void tooLongRequestGetsTheLimitBeforeTheConflict() {
        roomHas(roomA, "10:00", "12:00");

        assertThatThrownBy(() -> service.create("ETUDIANT", request(1L, "10:00", "13:00")))
                .hasMessage("Limite de 2 h par jour dépassée : "
                        + "vous n'avez encore rien réservé le 05/03/2030, il vous reste 2 h.");
        assertThatThrownBy(() -> service.create("ETUDIANT", request(1L, "10:00", "12:00")))
                .hasMessage("La salle est réservée de 10:00 à 12:00.");
    }

    @Test
    void conflictGivesOnlyTheOverlappingHoursInOrder() {
        lenient().when(bookingRepository.findByRoomBetween(any(), any(), any(), any())).thenReturn(List.of(
                booking(roomA, "16:00", "17:00"), booking(roomA, "14:00", "15:00"),
                booking(roomA, "10:00", "11:00"), booking(roomA, "18:00", "19:00")));

        assertThatThrownBy(() -> service.create("PROF", request(1L, "10:30", "18:00")))
                .hasMessage("La salle est réservée de 10:00 à 11:00, de 14:00 à 15:00 et de 16:00 à 17:00.");
    }

    @Test
    void studentCanBook14DaysAheadAtAnyHour() {
        LocalDateTime start = LocalDateTime.parse("2030-03-18T20:00");

        assertThatCode(() -> service.create("ETUDIANT", new BookingRequest(1L, start, start.plusHours(1), "TD")))
                .doesNotThrowAnyException();
    }

    @Test
    void studentCannotBook15DaysAhead() {
        LocalDateTime start = LocalDateTime.parse("2030-03-19T08:00");

        assertThatThrownBy(() -> service.create("ETUDIANT",
                new BookingRequest(1L, start, start.plusHours(1), "TD")))
                .isInstanceOf(InvalidRequestException.class);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"PROF", "ADMIN"})
    void profAndAdminHaveNoLimit(Role role) {
        LocalDateTime start = LocalDateTime.parse("2030-06-01T08:00");

        assertThatCode(() -> service.create(role.name(),
                new BookingRequest(1L, start, start.plusHours(10), "TD"))).doesNotThrowAnyException();
    }

    // ---- status and locks ----

    @ParameterizedTest
    @CsvSource({"ETUDIANT, EN_ATTENTE", "PROF, CONFIRMEE", "ADMIN, CONFIRMEE"})
    void statusDependsOnTheRole(String role, BookingStatus expected) {
        assertThat(service.create(role, request(1L, "10:00", "12:00")).status()).isEqualTo(expected);
    }

    @Test
    void userAndRoomAreLockedBeforeTheChecks() {
        service.create("ETUDIANT", request(1L, "10:00", "12:00"));

        InOrder order = inOrder(userRepository, roomRepository, bookingRepository);
        order.verify(userRepository).findByEmailForUpdate("ETUDIANT");
        order.verify(roomRepository).findByIdForUpdate(1L);
        order.verify(bookingRepository).findByRoomBetween(any(), any(), any(), any());
        order.verify(bookingRepository).findByUserBetween(any(), any(), any(), any());
        order.verify(bookingRepository).save(any());
    }

    private void roomHas(Room room, String start, String end) {
        lenient().when(bookingRepository.findByRoomBetween(eq(room.getId()), eq(BookingStatus.BLOCKING), any(), any()))
                .thenReturn(List.of(booking(room, start, end)));
    }

    private void studentHas(Room room, String start, String end) {
        lenient().when(bookingRepository.findByUserBetween(any(), eq(BookingStatus.BLOCKING),
                        eq(LocalDateTime.parse("2030-03-05T00:00")), eq(LocalDateTime.parse("2030-03-06T00:00"))))
                .thenReturn(List.of(booking(room, start, end)));
    }

    private static Booking booking(Room room, String start, String end) {
        return new Booking(room, user(Role.ETUDIANT), new TimeSlot(tomorrow(start), tomorrow(end)), "TD",
                BookingStatus.EN_ATTENTE, NOW);
    }

    private static BookingRequest request(Long roomId, String start, String end) {
        return new BookingRequest(roomId, tomorrow(start), tomorrow(end), "TD");
    }

    private static BookingRequest requestWithPurpose(String purpose) {
        return new BookingRequest(1L, tomorrow("10:00"), tomorrow("12:00"), purpose);
    }

    private static LocalDateTime tomorrow(String time) {
        return LocalDateTime.parse(TOMORROW + "T" + time);
    }

    private static Room room(Long id, String name) {
        Room room = new Room(name, 30, Set.of());
        ReflectionTestUtils.setField(room, "id", id);
        return room;
    }

    private static User user(Role role) {
        User user = new User(role.name(), role.name(), "not-a-hash", role);
        ReflectionTestUtils.setField(user, "id", role.ordinal() + 1L);
        return user;
    }
}
