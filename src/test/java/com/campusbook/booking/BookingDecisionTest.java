package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Clock;
import java.time.Duration;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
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

/** Approve, reject, cancel, and who is notified. Booking 7 is from 10:00 to 12:00; the time is fixed. */
@ExtendWith(MockitoExtension.class)
class BookingDecisionTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static final String BEFORE = "09:59:59";
    private static final String STARTED = "10:00:00";
    private static final String LAST_SECOND = "11:59:59";
    private static final String ENDED = "12:00:00";

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    private final User admin = user(1L, "admin", Role.ADMIN);
    private final User otherAdmin = user(2L, "admin2", Role.ADMIN);
    private final User student = user(3L, "student", Role.ETUDIANT);
    private final User prof = user(4L, "prof", Role.PROF);
    private final Room room = new Room("A101", 30, Set.of());

    @BeforeEach
    void setUp() {
        for (User user : List.of(admin, otherAdmin, student, prof)) {
            lenient().when(userRepository.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
            lenient().when(userRepository.findByEmailForUpdate(user.getEmail())).thenReturn(Optional.of(user));
        }
        lenient().when(userRepository.findAllByRoleOrderById(Role.ADMIN)).thenReturn(List.of(admin, otherAdmin));
        lenient().when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(room));
        lenient().when(bookingRepository.save(any())).thenAnswer(call -> {
            Booking saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 7L);
            return saved;
        });
    }

    // ---- approve and reject ----

    @Test
    void pendingBookingIsApprovedAndItsOwnerNotified() {
        Booking booking = existing(student, BookingStatus.EN_ATTENTE);

        assertThat(at(BEFORE).approve("admin", 7L).status()).isEqualTo(BookingStatus.CONFIRMEE);

        assertThat(booking.getDecidedBy()).isSameAs(admin);
        verify(notificationService).send(eq(student), eq(7L), contains("confirmée : 05/03/2030, 10:00-12:00, salle « A101 »"));
        verifyNoMoreInteractions(notificationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {STARTED, ENDED})
    void startedBookingCannotBeApproved(String now) {
        Booking booking = existing(student, BookingStatus.EN_ATTENTE);

        assertRefused(booking, () -> at(now).approve("admin", 7L));
    }

    @ParameterizedTest
    @ValueSource(strings = {BEFORE, ENDED})
    void pendingBookingIsRejectedAndItsOwnerGetsTheReason(String now) {
        Booking booking = existing(student, BookingStatus.EN_ATTENTE);

        BookingResponse response = at(now).reject("admin", 7L, new RejectionRequest("  Travaux "));

        assertThat(response.status()).isEqualTo(BookingStatus.REFUSEE);
        assertThat(response.rejectionReason()).isEqualTo("Travaux");
        assertThat(booking.getDecidedBy()).isSameAs(admin);
        verify(notificationService).send(eq(student), eq(7L), contains("Raison : Travaux"));
        verifyNoMoreInteractions(notificationService);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "EN_ATTENTE")
    void onlyAPendingBookingCanBeDecided(BookingStatus status) {
        Booking booking = existing(student, status);

        assertRefused(booking, () -> at(BEFORE).approve("admin", 7L));
        assertRefused(booking, () -> at(BEFORE).reject("admin", 7L, new RejectionRequest("Travaux")));
        assertThat(booking.getDecidedBy()).isNull();
        assertThat(booking.getRejectionReason()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void reasonIsRequired(String reason) {
        assertThatThrownBy(() -> at(BEFORE).reject("admin", 7L, new RejectionRequest(reason)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void reasonHasAtMost255Characters() {
        existing(student, BookingStatus.EN_ATTENTE);

        assertThatThrownBy(() -> at(BEFORE).reject("admin", 7L, new RejectionRequest("x".repeat(256))))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(at(BEFORE).reject("admin", 7L, new RejectionRequest("x".repeat(255))).rejectionReason())
                .hasSize(255);
    }

    // ---- cancel ----

    @ParameterizedTest(name = "{0} cancels {1} at {2}")
    @CsvSource({
            "student, EN_ATTENTE, " + BEFORE,
            "student, CONFIRMEE,  " + BEFORE,
            "admin,   EN_ATTENTE, " + BEFORE,
            "admin,   CONFIRMEE,  " + BEFORE,
            "admin,   EN_ATTENTE, " + LAST_SECOND,
            "admin,   CONFIRMEE,  " + LAST_SECOND,
    })
    void cancelIsAccepted(String actor, BookingStatus status, String now) {
        Booking booking = existing(student, status);

        assertThat(at(now).cancel(actor, 7L).status()).isEqualTo(BookingStatus.ANNULEE);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.ANNULEE);
        if (actor.equals("admin")) {
            verify(notificationService).send(eq(student), eq(7L), contains("annulée par un administrateur"));
        }
        verifyNoMoreInteractions(notificationService);
        verify(bookingRepository, never()).delete(any());
    }

    @ParameterizedTest(name = "{0} cancels {1} at {2}")
    @CsvSource({
            "student, EN_ATTENTE, " + STARTED,
            "student, CONFIRMEE,  " + STARTED,
            "admin,   EN_ATTENTE, " + ENDED,
            "admin,   CONFIRMEE,  " + ENDED,
            "student, REFUSEE,    " + BEFORE,
            "student, ANNULEE,    " + BEFORE,
            "admin,   REFUSEE,    " + BEFORE,
            "admin,   ANNULEE,    " + BEFORE,
    })
    void cancelIsAConflict(String actor, BookingStatus status, String now) {
        Booking booking = existing(student, status);

        assertRefused(booking, () -> at(now).cancel(actor, 7L));
    }

    @ParameterizedTest
    @EnumSource(BookingStatus.class)
    void anotherUserCannotCancel(BookingStatus status) {
        Booking booking = existing(student, status);

        assertThatThrownBy(() -> at(BEFORE).cancel("prof", 7L)).isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getStatus()).isEqualTo(status);
        verifyNoInteractions(notificationService);
    }

    @Test
    void adminCancellingTheirOwnBookingIsNotNotified() {
        existing(admin, BookingStatus.CONFIRMEE);

        at(LAST_SECOND).cancel("admin", 7L);

        verifyNoInteractions(notificationService);
    }

    // ---- for every action ----

    @Test
    void unknownBookingIsNotFound() {
        assertThatThrownBy(() -> at(BEFORE).approve("admin", 99L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> at(BEFORE).reject("admin", 99L, new RejectionRequest("Travaux")))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> at(BEFORE).cancel("student", 99L)).isInstanceOf(NotFoundException.class);
    }

    /** The approval was saved while this cancellation was waiting for the lock. */
    @Test
    void bookingChangedDuringTheWaitIsAConflict() {
        Booking booking = existing(student, BookingStatus.CONFIRMEE);
        lenient().when(bookingRepository.findStatusById(7L)).thenReturn(Optional.of(BookingStatus.EN_ATTENTE));

        assertRefused(booking, () -> at(BEFORE).cancel("student", 7L));
    }

    // ---- request ----

    @Test
    void requestOfAStudentNotifiesEveryAdmin() {
        at(BEFORE).create("student", request());

        verify(notificationService).send(eq(admin), eq(7L), contains("par student"));
        verify(notificationService).send(eq(otherAdmin), eq(7L), contains("par student"));
        verifyNoMoreInteractions(notificationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"prof", "admin"})
    void bookingConfirmedDirectlyNotifiesNobody(String email) {
        at(BEFORE).create(email, request());

        verifyNoInteractions(notificationService);
    }

    private void assertRefused(Booking booking, Runnable action) {
        BookingStatus before = booking.getStatus();
        assertThatThrownBy(action::run).isInstanceOf(ConflictException.class);
        assertThat(booking.getStatus()).isEqualTo(before);
        verifyNoInteractions(notificationService);
    }

    private BookingService at(String time) {
        Clock clock = Clock.fixed(LocalDateTime.parse("2030-03-05T" + time).atZone(ZONE).toInstant(), ZONE);
        BookingProperties properties = new BookingProperties(14, Duration.ofHours(2));
        return new BookingService(bookingRepository, roomRepository, userRepository,
                new TimeSlotValidator(clock, properties), properties, clock,
                new BookingNotifier(notificationService, userRepository));
    }

    private Booking existing(User owner, BookingStatus status) {
        LocalDateTime start = LocalDateTime.parse("2030-03-05T10:00");
        Booking booking = new Booking(room, owner, new TimeSlot(start, start.plusHours(2)), "TD", status,
                start.minusDays(1));
        ReflectionTestUtils.setField(booking, "id", 7L);
        lenient().when(bookingRepository.findStatusById(7L)).thenReturn(Optional.of(status));
        lenient().when(bookingRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(booking));
        return booking;
    }

    private static BookingRequest request() {
        LocalDateTime start = LocalDateTime.parse("2030-03-05T14:00");
        return new BookingRequest(1L, start, start.plusHours(1), "TD");
    }

    private static User user(Long id, String name, Role role) {
        User user = new User(name, name, "not-a-hash", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
