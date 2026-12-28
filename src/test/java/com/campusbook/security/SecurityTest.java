package com.campusbook.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.campusbook.booking.Booking;
import com.campusbook.booking.BookingRepository;
import com.campusbook.booking.BookingStatus;
import com.campusbook.booking.TimeSlot;
import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.notification.Notification;
import com.campusbook.notification.NotificationRepository;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/**
 * Real filters, controllers and services. Only the repositories are mocks, so these tests
 * neither read nor write the accounts of the database.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityTest {

    private static final String PASSWORD = "password-1";
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RoomRepository roomRepository;

    @MockitoBean
    private EquipmentRepository equipmentRepository;

    @MockitoBean
    private BookingRepository bookingRepository;

    @MockitoBean
    private NotificationRepository notificationRepository;

    @TestBean
    private Clock clock;

    /** 2030-03-04 09:00 on the campus, so the dates below are always in the future. */
    static Clock clock() {
        ZoneId zone = ZoneId.of("Africa/Casablanca");
        return Clock.fixed(LocalDateTime.of(2030, 3, 4, 9, 0).atZone(zone).toInstant(), zone);
    }

    @BeforeEach
    void setUp() {
        long id = 1;
        for (Role role : Role.values()) {
            User user = new User(role.name(), email(role), HASH, role);
            ReflectionTestUtils.setField(user, "id", id++);
            when(userRepository.findByEmailIgnoreCase(email(role))).thenReturn(Optional.of(user));
            when(userRepository.findByEmailForUpdate(email(role))).thenReturn(Optional.of(user));
            when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        }
        Room active = new Room("A101", 30, Set.of());
        Room inactive = new Room("B202", 20, Set.of());
        inactive.update("B202", 20, Set.of(), false);
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(active));
        when(roomRepository.findWithEquipmentsById(2L)).thenReturn(Optional.of(inactive));
        when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(active));
        when(roomRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(inactive));
        User student = userRepository.findByEmailIgnoreCase(email(Role.ETUDIANT)).orElseThrow();
        when(bookingRepository.findStatusById(1L)).thenReturn(Optional.of(BookingStatus.EN_ATTENTE));
        when(bookingRepository.findByIdForUpdate(1L)).thenAnswer(call -> Optional.of(pending(active, student)));
        Page<Booking> bookings = new PageImpl<>(List.of(pending(active, student)), PageRequest.of(0, 20), 1);
        when(bookingRepository.findByUserId(any(), any())).thenReturn(bookings);
        when(bookingRepository.findAllBy(any())).thenReturn(bookings);
        when(bookingRepository.findAllByStatus(any(), any())).thenReturn(bookings);
        Notification notification = new Notification(student, 1L, "Hello", LocalDateTime.of(2030, 3, 4, 9, 0));
        when(notificationRepository.findByUserId(any(), any())).thenReturn(new PageImpl<>(List.of(notification)));
        when(notificationRepository.findByIdAndUserId(1L, student.getId())).thenReturn(Optional.of(notification));
        when(bookingRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(roomRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(equipmentRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(equipmentRepository.findById(1L)).thenReturn(Optional.of(new Equipment("Ancien nom")));
        when(equipmentRepository.existsByNameIgnoreCaseAndIdNot("Tableau", 1L)).thenReturn(true);
    }

    // ---- API: rights of each role ----

    @ParameterizedTest(name = "{0} {1}: ETUDIANT {3}, PROF {4}, ADMIN {5}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', nullValues = "-", value = {
            "GET  | /api/me                        | -                                                    | 200 | 200 | 200",
            "GET  | /api/rooms                     | -                                                    | 200 | 200 | 200",
            "GET  | /api/rooms/1                   | -                                                    | 200 | 200 | 200",
            "GET  | /api/rooms/2                   | -                                                    | 403 | 403 | 200",
            "GET  | /api/rooms?includeInactive=true | -                                                   | 403 | 403 | 200",
            "POST | /api/rooms                     | {\"name\":\"C303\",\"capacity\":10}                  | 403 | 403 | 201",
            "PUT  | /api/rooms/1                   | {\"name\":\"C303\",\"capacity\":10,\"active\":true}  | 403 | 403 | 200",
            "GET  | /api/equipments                | -                                                    | 200 | 200 | 200",
            "POST | /api/equipments                | {\"name\":\"Projecteur\"}                            | 403 | 403 | 201",
            "PUT  | /api/equipments/1              | {\"name\":\"Projecteur\"}                            | 403 | 403 | 200",
            "PUT  | /api/equipments/1              | {\"name\":\" \"}                                     | 403 | 403 | 400",
            "PUT  | /api/equipments/1              | {\"name\":\"Tableau\"}                               | 403 | 403 | 409",
            "PUT  | /api/equipments/99             | {\"name\":\"Projecteur\"}                            | 403 | 403 | 404",
            "GET  | /api/users                     | -                                                    | 403 | 403 | 200",
            "POST | /api/users                     | {\"name\":\"A\",\"email\":\"a@b.test\",\"password\":\"12345678\",\"role\":\"PROF\"} | 403 | 403 | 201",
            "PUT  | /api/users/2                   | {\"name\":\"A\",\"role\":\"PROF\"}                   | 403 | 403 | 200",
            "GET  | /api/rooms/available?start=2030-03-05T10:00&end=2030-03-05T12:00 | -                 | 200 | 200 | 200",
            "GET  | /api/rooms/available?start=2030-03-25T10:00&end=2030-03-25T12:00 | -                 | 400 | 200 | 200",
            "POST | /api/bookings | {\"roomId\":1,\"startTime\":\"2030-03-05T10:00\",\"endTime\":\"2030-03-05T12:00\",\"purpose\":\"TD\"} | 201 | 201 | 201",
            "POST | /api/bookings | {\"roomId\":2,\"startTime\":\"2030-03-05T10:00\",\"endTime\":\"2030-03-05T12:00\",\"purpose\":\"TD\"} | 404 | 404 | 404",
            "GET  | /api/bookings/mine               | - | 200 | 200 | 200",
            "GET  | /api/bookings/mine?size=101      | - | 400 | 400 | 400",
            "GET  | /api/bookings                    | - | 403 | 403 | 200",
            "GET  | /api/bookings?status=EN_ATTENTE  | - | 403 | 403 | 200",
            "GET  | /api/bookings?status=UNKNOWN     | - | 403 | 403 | 400",
            "POST | /api/bookings/1/approve          | - | 403 | 403 | 200",
            "POST | /api/bookings/99/approve         | - | 403 | 403 | 404",
            "POST | /api/bookings/1/reject           | {\"reason\":\"Travaux\"} | 403 | 403 | 200",
            "POST | /api/bookings/1/reject           | {} | 403 | 403 | 400",
            "POST | /api/bookings/1/reject           | -  | 403 | 403 | 400",
            // Booking 1 and notification 1 belong to the student.
            "POST | /api/bookings/1/cancel           | - | 200 | 403 | 200",
            "POST | /api/bookings/99/cancel          | - | 404 | 404 | 404",
            "GET  | /api/notifications               | - | 200 | 200 | 200",
            "GET  | /api/notifications?page=-1       | - | 400 | 400 | 400",
            "GET  | /api/notifications/unread-count  | - | 200 | 200 | 200",
            "POST | /api/notifications/1/read        | - | 200 | 404 | 404",
    })
    void eachRoleGetsTheExpectedStatus(String method, String url, String body, int etudiant, int prof, int admin)
            throws Exception {
        mvc.perform(call(method, url, body)).andExpect(status().isUnauthorized());
        mvc.perform(call(method, url, body).with(httpBasic(email(Role.ETUDIANT), PASSWORD)))
                .andExpect(status().is(etudiant));
        mvc.perform(call(method, url, body).with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().is(prof));
        mvc.perform(call(method, url, body).with(httpBasic(email(Role.ADMIN), PASSWORD)))
                .andExpect(status().is(admin));
    }

    @Test
    void forbiddenRequestIsRefusedBeforeItsBodyIsRead() throws Exception {
        mvc.perform(call("POST", "/api/users", "not json").with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
        verify(userRepository, never()).save(any());
    }

    // ---- API: login ----

    @Test
    void apiWithoutLoginAnswers401WithoutRedirectOrSession() throws Exception {
        mvc.perform(get("/api/rooms").accept(MediaType.TEXT_HTML))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().string("WWW-Authenticate", containsString("Basic")))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        for (String email : List.of(email(Role.ADMIN), "unknown@campus.test")) {
            mvc.perform(get("/api/me").with(httpBasic(email, "wrong-password")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Un email et un mot de passe valides sont obligatoires."));
        }
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void meReturnsMyAccountWithoutPasswordOrHash(Role role) throws Exception {
        mvc.perform(get("/api/me").with(httpBasic(email(role), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value(role.name()))
                .andExpect(jsonPath("$.email").value(email(role)))
                .andExpect(jsonPath("$.role").value(role.name()))
                .andExpect(content().string(not(containsString(HASH))));
    }

    @Test
    void duplicateArrivingAtTheSameTimeAnswers409() throws Exception {
        when(equipmentRepository.save(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        mvc.perform(call("POST", "/api/equipments", "{\"name\":\"Projecteur\"}")
                        .with(httpBasic(email(Role.ADMIN), PASSWORD)))
                .andExpect(status().isConflict());
    }

    // ---- API: bookings ----

    @ParameterizedTest
    @CsvSource({"ETUDIANT, EN_ATTENTE", "PROF, CONFIRMEE", "ADMIN, CONFIRMEE"})
    void bookingBelongsToTheLoggedInUserEvenIfTheBodyNamesAnother(Role role, String status) throws Exception {
        String body = """
                {"roomId":1,"startTime":"2030-03-05T10:00","endTime":"2030-03-05T12:00","purpose":" TD ",
                 "userId":99,"email":"other@campus.test","status":"REFUSEE"}""";

        mvc.perform(call("POST", "/api/bookings", body).with(httpBasic(email(role), PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.room.name").value("A101"))
                .andExpect(jsonPath("$.startTime").value("2030-03-05T10:00:00"))
                .andExpect(jsonPath("$.endTime").value("2030-03-05T12:00:00"))
                .andExpect(jsonPath("$.purpose").value("TD"))
                .andExpect(jsonPath("$.status").value(status));
        verify(bookingRepository).save(argThat(booking -> booking.getUser().getEmail().equals(email(role))));
    }

    /** Ignoring the zone would silently book another hour; February 30 must not become February 28. */
    @ParameterizedTest
    @CsvSource({
            // The end is valid for the wrongly corrected start, so only the format can cause the 400.
            "2030-03-05T10:00Z,      2030-03-05T12:00",
            "2030-03-05T10:00+01:00, 2030-03-05T12:00",
            "2031-02-30T10:00,       2031-02-28T12:00",
            "tomorrow,               2030-03-05T12:00",
    })
    void badDateFormatAnswers400(String start, String end) throws Exception {
        String body = "{\"roomId\":1,\"startTime\":\"" + start
                + "\",\"endTime\":\"" + end + "\",\"purpose\":\"TD\"}";

        mvc.perform(call("POST", "/api/bookings", body).with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/rooms/available").param("start", start).param("end", end)
                        .with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void overlapRefusedByTheDatabaseAnswers409() throws Exception {
        when(bookingRepository.save(any())).thenThrow(new DataIntegrityViolationException("bookings_no_overlap"));

        mvc.perform(call("POST", "/api/bookings",
                        "{\"roomId\":1,\"startTime\":\"2030-03-05T10:00\",\"endTime\":\"2030-03-05T12:00\",\"purpose\":\"TD\"}")
                        .with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    /** Same texts as in the pages, and nothing about the person who booked. */
    @Test
    void apiExplainsTheConflictAndTheDailyLimit() throws Exception {
        Room room = roomRepository.findByIdForUpdate(1L).orElseThrow();
        User student = userRepository.findByEmailIgnoreCase(email(Role.ETUDIANT)).orElseThrow();
        when(bookingRepository.findByRoomBetween(any(), any(), any(), any()))
                .thenReturn(List.of(pending(room, student)));
        String body = "{\"roomId\":1,\"startTime\":\"2030-03-05T11:00\",\"endTime\":\"%s\",\"purpose\":\"TD\"}";

        mvc.perform(call("POST", "/api/bookings", body.formatted("2030-03-05T12:00"))
                        .with(httpBasic(email(Role.PROF), PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La salle est réservée de 10:00 à 12:00."));
        mvc.perform(call("POST", "/api/bookings", body.formatted("2030-03-05T14:00"))
                        .with(httpBasic(email(Role.ETUDIANT), PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Limite de 2 h par jour dépassée : "
                        + "vous n'avez encore rien réservé le 05/03/2030, il vous reste 2 h."));
    }

    @Test
    void adminSeesTheOwnerWithoutPasswordOrHash() throws Exception {
        mvc.perform(get("/api/bookings").with(httpBasic(email(Role.ADMIN), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].owner.length()").value(3))
                .andExpect(jsonPath("$.content[0].owner.email").value(email(Role.ETUDIANT)))
                .andExpect(content().string(not(containsString(HASH))))
                .andExpect(content().string(not(containsString("password"))));
    }

    // ---- web pages ----

    @Test
    void pagesRedirectToTheLoginForm() throws Exception {
        mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("/login")));
    }

    @Test
    void formLoginChecksThePassword() throws Exception {
        mvc.perform(formLogin().user(email(Role.PROF)).password(PASSWORD))
                .andExpect(authenticated().withRoles("PROF"));
        mvc.perform(formLogin().user(email(Role.PROF)).password("wrong-password"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void formLoginWithoutCsrfTokenIsForbidden() throws Exception {
        mvc.perform(post("/login").param("username", email(Role.PROF)).param("password", PASSWORD))
                .andExpect(status().isForbidden());
        mvc.perform(post("/login").param("username", email(Role.PROF)).param("password", PASSWORD).with(csrf()))
                .andExpect(authenticated());
    }

    /** This is what makes it safe to disable CSRF on the API. */
    @Test
    void apiIgnoresTheSessionOfTheForm() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc
                .perform(formLogin().user(email(Role.ADMIN)).password(PASSWORD))
                .andReturn().getRequest().getSession(false);

        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyHealthIsPublicInActuator() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator")).andExpect(status().isFound());
    }

    private static MockHttpServletRequestBuilder call(String method, String url, String body) {
        MockHttpServletRequestBuilder request = request(HttpMethod.valueOf(method), url);
        return body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static Booking pending(Room room, User owner) {
        LocalDateTime start = LocalDateTime.of(2030, 3, 5, 10, 0);
        return new Booking(room, owner, new TimeSlot(start, start.plusHours(2)), "TD",
                BookingStatus.EN_ATTENTE, start.minusDays(1));
    }

    private static String email(Role role) {
        return role.name().toLowerCase() + "@campus.test";
    }
}
