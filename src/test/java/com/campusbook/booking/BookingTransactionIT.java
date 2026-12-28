package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.campusbook.IntegrationTest;
import com.campusbook.error.ConflictException;
import com.campusbook.notification.NotificationRepository;
import com.campusbook.notification.NotificationService;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/**
 * Real transactions in the real database, so a rollback of the test is impossible here: the rows
 * are saved, then deleted by id after each test.
 */
@IntegrationTest
class BookingTransactionIT {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private NotificationRepository notificationRepository;

    /** Free, and inside the 14 days of the student. The real clock is used here. */
    private static final LocalDateTime TOMORROW =
            LocalDate.now(ZoneId.of("Africa/Casablanca")).plusDays(1).atTime(10, 0);

    private Room otherRoom;
    private User student;
    private User admin;
    private Room room;
    private Booking booking;

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString();
        student = userRepository.save(new User("TEST tx student", "test-s-" + unique + "@campus.test", "x", Role.ETUDIANT));
        admin = userRepository.save(new User("TEST tx admin", "test-a-" + unique + "@campus.test", "x", Role.ADMIN));
        room = roomRepository.save(new Room("TEST tx " + unique, 10, Set.of()));
        LocalDateTime start = LocalDateTime.of(2090, 3, 5, 10, 0);
        booking = bookingRepository.save(new Booking(room, student, new TimeSlot(start, start.plusHours(1)),
                "TEST", BookingStatus.EN_ATTENTE, start.minusDays(1)));
    }

    @AfterEach
    void deleteOnlyMyRows() {
        for (Room used : new Room[] {room, otherRoom}) {
            if (used != null) {
                jdbc.update("delete from notifications where booking_id in (select id from bookings where room_id = ?)",
                        used.getId());
                jdbc.update("delete from bookings where room_id = ?", used.getId());
                jdbc.update("delete from rooms where id = ?", used.getId());
            }
        }
        for (User user : new User[] {student, admin}) {
            if (user != null) {
                jdbc.update("delete from users where id = ?", user.getId());
            }
        }
    }

    @Test
    void approvalAndItsNotificationAreSavedTogether() {
        run("approve");

        assertThat(status()).isEqualTo("CONFIRMEE");
        assertThat(notifications()).isEqualTo(1);
    }

    @Test
    void approvalIsUndoneWhenItsNotificationFails() {
        doThrow(new DataIntegrityViolationException("simulated")).when(notificationRepository).save(any());

        assertThatThrownBy(() -> run("approve")).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(status()).isEqualTo("EN_ATTENTE");
        assertThat(notifications()).isZero();
    }

    @Test
    void notificationCannotBeSentOutsideATransaction() {
        assertThatThrownBy(() -> notificationService.send(student, booking.getId(), "TEST"))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /** The second action starts, and really waits for the lock, before the first one is committed. */
    @ParameterizedTest(name = "{0} then {1}")
    @CsvSource({
            "approve, cancel,  CONFIRMEE, 1",
            "cancel,  approve, ANNULEE,   0",
            "approve, approve, CONFIRMEE, 1",
            "approve, reject,  CONFIRMEE, 1",
            "reject,  approve, REFUSEE,   1",
    })
    void onlyOneOfTwoSimultaneousActionsPasses(String first, String second, String finalStatus, int notifications) {
        CompletableFuture<Void> waiting = transaction.execute(tx -> {
            run(first);
            bookingRepository.flush();
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> run(second));
            waitUntilBlockedByMe(other);
            return other;
        });

        assertThatThrownBy(() -> waiting.orTimeout(10, TimeUnit.SECONDS).join())
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(ConflictException.class);
        assertThat(status()).isEqualTo(finalStatus);
        assertThat(notifications()).isEqualTo(notifications);
    }

    /** Two people, one room: the second one waits for the room, then finds it taken. */
    @Test
    void onlyOneOfTwoSimultaneousBookingsOfARoomPasses() {
        assertSecondBookingIsRefused(admin, room, student, room, "La salle est réservée de 10:00 à 12:00.");
    }

    /** One student, two rooms: without the lock on the user, both would pass and give 4 hours. */
    @Test
    void twoSimultaneousBookingsOfAStudentRespectTheDailyLimit() {
        otherRoom = roomRepository.save(new Room("TEST tx other " + UUID.randomUUID(), 10, Set.of()));
        assertSecondBookingIsRefused(student, room, student, otherRoom, "Limite de 2 h par jour dépassée");
    }

    private void assertSecondBookingIsRefused(User firstUser, Room firstRoom, User secondUser, Room secondRoom,
                                              String message) {
        CompletableFuture<Void> waiting = transaction.execute(tx -> {
            book(firstUser, firstRoom);
            bookingRepository.flush();
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> book(secondUser, secondRoom));
            waitUntilBlockedByMe(other);
            return other;
        });

        assertThatThrownBy(() -> waiting.orTimeout(10, TimeUnit.SECONDS).join())
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(ConflictException.class)
                .hasMessageContaining(message);
        assertThat(jdbc.queryForObject("select count(*) from bookings where start_time = ?", Integer.class, TOMORROW))
                .isEqualTo(1);
    }

    private void book(User user, Room bookedRoom) {
        bookingService.create(user.getEmail(),
                new BookingRequest(bookedRoom.getId(), TOMORROW, TOMORROW.plusHours(2), "TEST"));
    }

    private void waitUntilBlockedByMe(CompletableFuture<Void> other) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from pg_locks
                               where not granted and pg_backend_pid() = any (pg_blocking_pids(pid)))""",
                Boolean.class))) {
            assertThat(other).as("the second action must wait").isNotDone();
            assertThat(System.nanoTime()).as("the second action never waited").isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    /** cancel is done by the student, the rest by the admin. */
    private void run(String action) {
        User actor = action.equals("cancel") ? student : admin;
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(actor.getEmail(), null, "ROLE_" + actor.getRole()));
        try {
            switch (action) {
                case "approve" -> bookingService.approve(actor.getEmail(), booking.getId());
                case "reject" -> bookingService.reject(actor.getEmail(), booking.getId(), new RejectionRequest("TEST"));
                default -> bookingService.cancel(actor.getEmail(), booking.getId());
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String status() {
        return jdbc.queryForObject("select status from bookings where id = ?", String.class, booking.getId());
    }

    private int notifications() {
        return jdbc.queryForObject("select count(*) from notifications where booking_id = ?", Integer.class,
                booking.getId());
    }
}
