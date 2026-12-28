package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.Set;

import org.hamcrest.Matcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.campusbook.FixedClock;
import com.campusbook.IntegrationTest;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/**
 * The life of a booking through the API, from the HTTP request to PostgreSQL, without any mock.
 * Each request commits like in production, so the rows are deleted after each test.
 * Simultaneous requests are in BookingTransactionIT.
 */
@IntegrationTest
class BookingJourneyIT {

    private static final String PASSWORD = "password-1";
    private static final String STUDENT = "test-journey-student@campus.test";
    private static final String PROF = "test-journey-prof@campus.test";
    private static final String ADMIN = "test-journey-admin@campus.test";
    private static final String DAY = "2030-03-05T";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    /** The day before the bookings. */
    @TestBean(methodName = FixedClock.MARCH_4_2030_AT_9)
    private Clock clock;

    private Long roomId;

    @BeforeEach
    void setUp() {
        String hash = passwordEncoder.encode(PASSWORD);
        userRepository.save(new User("TEST journey student", STUDENT, hash, Role.ETUDIANT));
        userRepository.save(new User("TEST journey prof", PROF, hash, Role.PROF));
        userRepository.save(new User("TEST journey admin", ADMIN, hash, Role.ADMIN));
        roomId = roomRepository.save(new Room("TEST journey", 30, Set.of())).getId();
    }

    @AfterEach
    void deleteOnlyMyRows() {
        jdbc.update("delete from notifications where booking_id in (select id from bookings where room_id = ?)", roomId);
        jdbc.update("delete from bookings where room_id = ?", roomId);
        jdbc.update("delete from rooms where id = ?", roomId);
        jdbc.update("delete from users where email in (?, ?, ?)", STUDENT, PROF, ADMIN);
    }

    @Test
    void studentAsksAdminAcceptsStudentIsNotified() throws Exception {
        book(STUDENT, "10:00", "12:00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"));
        lastNotificationOf(ADMIN, containsString("TEST journey student"));

        call(ADMIN, post("/api/bookings/{id}/approve", onlyBooking())).andExpect(status().isOk());

        call(STUDENT, get("/api/bookings/mine"))
                .andExpect(jsonPath("$.content[0].status").value("CONFIRMEE"));
        lastNotificationOf(STUDENT, allOf(containsString("est confirmée"), containsString("05/03/2030"),
                containsString("TEST journey")));
        call(STUDENT, get("/api/notifications/unread-count")).andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void adminRejectsWithAReasonAndTheRoomIsFreeAgain() throws Exception {
        book(STUDENT, "10:00", "12:00").andExpect(status().isCreated());
        freeRooms("10:00", "12:00", not(hasItem(roomId.intValue())));

        call(ADMIN, post("/api/bookings/{id}/reject", onlyBooking())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Travaux dans la salle\"}"))
                .andExpect(status().isOk());

        call(STUDENT, get("/api/bookings/mine"))
                .andExpect(jsonPath("$.content[0].status").value("REFUSEE"))
                .andExpect(jsonPath("$.content[0].rejectionReason").value("Travaux dans la salle"));
        lastNotificationOf(STUDENT, containsString("Raison : Travaux dans la salle"));
        freeRooms("10:00", "12:00", hasItem(roomId.intValue()));
        book(PROF, "10:00", "12:00").andExpect(status().isCreated());
    }

    @Test
    void overlapIsAConflictButNoonSharpIsAccepted() throws Exception {
        book(PROF, "10:00", "12:00").andExpect(status().isCreated());

        book(ADMIN, "11:59", "13:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La salle est réservée de 10:00 à 12:00."));
        book(ADMIN, "12:00", "14:00").andExpect(status().isCreated());
        assertThat(bookings()).isEqualTo(2);
    }

    /** The limit counts what is really saved: a cancelled booking gives its time back. */
    @Test
    void studentHasTwoHoursPerDay() throws Exception {
        book(STUDENT, "08:00", "10:00").andExpect(status().isCreated());
        Long first = onlyBooking();

        book(STUDENT, "14:00", "15:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("vous avez déjà réservé 2 h le 05/03/2030")));
        assertThat(bookings()).isEqualTo(1);

        call(STUDENT, post("/api/bookings/{id}/cancel", first)).andExpect(status().isOk());
        book(STUDENT, "14:00", "15:00").andExpect(status().isCreated());
    }

    /** All the addresses are in SecurityIT, with mocks. Here: the accounts of the database, and nothing is saved. */
    @Test
    void withoutLoginOrWithTheWrongRoleNothingChanges() throws Exception {
        MockHttpServletRequestBuilder anonymous = booking("10:00", "12:00");
        mvc.perform(anonymous).andExpect(status().isUnauthorized());
        mvc.perform(booking("10:00", "12:00").with(httpBasic(STUDENT, "wrong-password")))
                .andExpect(status().isUnauthorized());
        assertThat(bookings()).isZero();

        book(STUDENT, "10:00", "12:00").andExpect(status().isCreated());
        Long id = onlyBooking();
        for (String email : new String[] {STUDENT, PROF}) {
            call(email, post("/api/bookings/{id}/approve", id)).andExpect(status().isForbidden());
        }
        call(PROF, post("/api/bookings/{id}/cancel", id)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select status from bookings where id = ?", String.class, id))
                .isEqualTo("EN_ATTENTE");
    }

    private ResultActions book(String email, String start, String end) throws Exception {
        return call(email, booking(start, end));
    }

    private MockHttpServletRequestBuilder booking(String start, String end) {
        return post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                {"roomId":%d,"startTime":"%s","endTime":"%s","purpose":"TEST"}"""
                .formatted(roomId, DAY + start, DAY + end));
    }

    private ResultActions call(String email, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(httpBasic(email, PASSWORD)));
    }

    private void lastNotificationOf(String email, Matcher<String> message) throws Exception {
        call(email, get("/api/notifications")).andExpect(jsonPath("$.content[0].message").value(message));
    }

    private void freeRooms(String start, String end, Matcher<?> ids) throws Exception {
        call(PROF, get("/api/rooms/available").param("start", DAY + start).param("end", DAY + end))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].id").value(ids));
    }

    private Long onlyBooking() {
        return jdbc.queryForObject("select id from bookings where room_id = ?", Long.class, roomId);
    }

    private int bookings() {
        return jdbc.queryForObject("select count(*) from bookings where room_id = ?", Integer.class, roomId);
    }
}
