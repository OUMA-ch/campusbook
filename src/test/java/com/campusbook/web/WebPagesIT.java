package com.campusbook.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.campusbook.IntegrationTest;
import com.campusbook.booking.Booking;
import com.campusbook.booking.BookingRepository;
import com.campusbook.booking.BookingStatus;
import com.campusbook.booking.TimeSlot;
import com.campusbook.demo.DemoDataInitializer;
import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.notification.Notification;
import com.campusbook.notification.NotificationRepository;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.security.AccountDetails;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

import jakarta.servlet.RequestDispatcher;

/**
 * Real filters, pages and services; only the repositories are mocks, like in SecurityIT.
 * On the campus it is always 2030-03-04 09:00.
 */
@IntegrationTest
class WebPagesIT {

    private static final String PASSWORD = "password-1";
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);
    private static final String XSS = "<script>alert(1)</script>";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApplicationContext context;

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

    static Clock clock() {
        ZoneId zone = ZoneId.of("Africa/Casablanca");
        return Clock.fixed(LocalDateTime.of(2030, 3, 4, 9, 0).atZone(zone).toInstant(), zone);
    }

    private User student;
    private User prof;
    private Room room;

    @BeforeEach
    void setUp() {
        student = account(1L, Role.ETUDIANT);
        prof = account(2L, Role.PROF);
        account(3L, Role.ADMIN);
        Equipment projector = withId(new Equipment("Projecteur"), 5L);
        room = withId(new Room("Salle A101", 30, Set.of(projector)), 1L);
        when(roomRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of(room));
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(room));
        when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(room));
        when(equipmentRepository.findAllByOrderByNameAsc()).thenReturn(List.of(projector));
        when(bookingRepository.save(any())).thenAnswer(call -> withId(call.getArgument(0), 50L));
        myBookings();
        myNotifications();
    }

    // ---- access ----

    @ParameterizedTest
    @ValueSource(strings = {"/", "/salles", "/reserver?roomId=1", "/mes-reservations",
            "/mes-reservations/7/annuler", "/notifications", "/unknown"})
    void withoutLoginEveryPageLeadsToTheLoginPage(String url) throws Exception {
        mvc.perform(get(url).accept(MediaType.TEXT_HTML))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("/login")));
    }

    @ParameterizedTest
    @CsvSource({
            "/,                  Planning du",
            "/salles,            Chercher une salle",
            "/reserver?roomId=1, Réserver une salle",
            "/mes-reservations,  Mes réservations",
            "/notifications,     Notifications",
    })
    void everyRoleSeesThePagesAndOnlyTheAdminSeesTheAdminMenu(String url, String title) throws Exception {
        for (Role role : Role.values()) {
            mvc.perform(get(url).with(as(role)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("text/html;charset=UTF-8"))
                    .andExpect(content().string(allOf(containsString("<h1>" + title),
                            containsString("Se déconnecter"), containsString("name=\"_csrf\""),
                            containsString("Nom " + role), containsString(role.label()),
                            role == Role.ADMIN ? containsString("/admin/demandes") : not(containsString("admin/")))));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reserver", "/mes-reservations/7/annuler", "/notifications/9/lue", "/logout"})
    void formWithoutCsrfTokenIsForbidden(String url) throws Exception {
        mvc.perform(post(url).with(as(Role.ETUDIANT)).param("roomId", "1").param("purpose", "TD"))
                .andExpect(status().isForbidden());
        verify(bookingRepository, never()).save(any());
        verify(bookingRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void filesOfThePagesArePublicAndNothingComesFromElsewhere() throws Exception {
        for (String file : List.of("/css/app.css", "/js/app.js", "/icon.svg")) {
            mvc.perform(get(file)).andExpect(status().isOk());
        }
        mvc.perform(get("/login"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")));
    }

    // ---- login ----

    @Test
    void loginPageIsOursAndDoesNotSayWhatIsWrong() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Mot de passe"),
                        not(containsString("incorrect")), not(containsString("Se déconnecter")))));
        mvc.perform(get("/login").param("error", "")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Email ou mot de passe incorrect.")));
        for (String email : List.of(email(Role.PROF), "unknown@campus.test")) {
            mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "wrong"))
                    .andExpect(redirectedUrl("/login?error"));
        }
    }

    @Test
    void loggedInUserDoesNotSeeTheLoginPageAgain() throws Exception {
        mvc.perform(get("/login").with(as(Role.PROF))).andExpect(redirectedUrl("/"));
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        mvc.perform(post("/logout").with(as(Role.PROF)).with(csrf()))
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(unauthenticated());
        mvc.perform(get("/login").param("logout", ""))
                .andExpect(content().string(containsString("Vous êtes déconnecté.")));
    }

    // ---- planning ----

    @Test
    void planningShowsMineApartAndNothingPrivateOfTheOthers() throws Exception {
        dayHas(booking(7L, prof, "10:00", "12:00", BookingStatus.CONFIRMEE),
                booking(8L, student, "14:00", "15:00", BookingStatus.EN_ATTENTE));

        mvc.perform(get("/").param("date", "2030-03-05").with(as(Role.ETUDIANT)))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Planning du <span>05/03/2030</span>"),
                        containsString("Réservé"), containsString("Ma réservation"), containsString("En attente"),
                        containsString("10:00–12:00"),
                        containsString("/?date=2030-03-04"), containsString("/?date=2030-03-06"),
                        containsString("/reserver?roomId=1&amp;date=2030-03-05&amp;start=09:00&amp;end=10:00"),
                        not(containsString("start=10:00")),
                        not(containsString("Motif privé")), not(containsString("Nom PROF")),
                        not(containsString(email(Role.PROF))))));
    }

    /** At 09:00 only 08:00 is over. A booked hour keeps its status, and a day too far away is not past. */
    @Test
    void planningSaysPastOnlyForAFreeHourAlreadyStarted() throws Exception {
        String past = "<span class=\"slot closed\">Passé</span>";
        String tooFar = "<span class=\"slot closed\">Libre</span>";

        mvc.perform(get("/").with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString(past), not(containsString(tooFar)),
                        containsString("start=09:00"), not(containsString("start=08:00")))));
        mvc.perform(get("/").param("date", "2030-03-19").with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString(tooFar), not(containsString(past)))));

        dayHas(new Booking(room, prof, new TimeSlot(LocalDateTime.of(2030, 3, 4, 8, 0),
                LocalDateTime.of(2030, 3, 4, 9, 0)), "Motif privé", BookingStatus.CONFIRMEE,
                LocalDateTime.of(2030, 3, 1, 9, 0)));
        mvc.perform(get("/").with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString("Réservé"), not(containsString(past)))));
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void planningOfTheApiHidesPrivateDataFromEveryRole(Role role) throws Exception {
        dayHas(booking(7L, prof, "10:00", "12:00", BookingStatus.CONFIRMEE));

        mvc.perform(get("/api/planning").param("date", "2030-03-05").with(httpBasic(email(role), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2030-03-05"))
                .andExpect(jsonPath("$.hours.length()").value(12))
                .andExpect(jsonPath("$.rooms[0].cells[2].bookable").value(false))
                .andExpect(jsonPath("$.rooms[0].cells[2].bookings[0].length()").value(4))
                .andExpect(jsonPath("$.rooms[0].cells[2].bookings[0].mine").value(role == Role.PROF))
                .andExpect(jsonPath("$.rooms[0].cells[4].bookable").value(true))
                .andExpect(content().string(allOf(not(containsString("Motif")), not(containsString("Nom")),
                        not(containsString("@")))));
    }

    @Test
    void planningOfTheApiNeedsALoginAndAValidDate() throws Exception {
        mvc.perform(get("/api/planning")).andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"));
        for (String date : List.of("demain", "05/03/2030", "+999999999-12-31")) {
            mvc.perform(get("/api/planning").param("date", date).with(httpBasic(email(Role.PROF), PASSWORD)))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }
    }

    @Test
    void planningWithoutRoomExplainsWhy() throws Exception {
        when(roomRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of());

        mvc.perform(get("/").with(as(Role.PROF)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aucune salle pour le moment")));
    }

    @Test
    void planningWithABadDateAnswers400() throws Exception {
        mvc.perform(get("/").param("date", "demain").with(as(Role.PROF))).andExpect(status().isBadRequest());
        mvc.perform(get("/").param("date", "9999-12-31").with(as(Role.PROF))).andExpect(status().isBadRequest());
    }

    // ---- search ----

    @Test
    void searchListsTheFreeRoomsWithALinkToBook() throws Exception {
        when(bookingRepository.findAvailableRooms(any(), any(), anyInt(), any(), anyLong(), any()))
                .thenReturn(List.of(room));

        mvc.perform(search("10:00", "12:00").param("capacity", "20").param("equipmentIds", "5")
                        .with(as(Role.ETUDIANT)))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("1 salle libre"),
                        containsString("checked=\"checked\""),
                        containsString("/reserver?roomId=1&amp;date=2030-03-05&amp;start=10:00&amp;end=12:00"))));
    }

    @Test
    void searchWithoutResultGivesAdvice() throws Exception {
        mvc.perform(search("10:00", "12:00").with(as(Role.PROF)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aucune salle libre")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12:00 | 10:00 | 20  | L&#39;heure de fin doit être après",
            "10:00 | ''    | 20  | Le début et la fin sont obligatoires.",
            "10h   | 12:00 | 20  | n&#39;a pas le bon format",
            "10:00 | 12:00 | abc | La capacité doit être un nombre entier.",
            "10:00 | 12:00 | 0   | La capacité minimale",
    })
    void wrongSearchAnswers400AndKeepsTheFields(String start, String end, String capacity, String message)
            throws Exception {
        mvc.perform(search(start, end).param("capacity", capacity).with(as(Role.PROF)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(containsString(message),
                        containsString("value=\"" + start + "\""), containsString("value=\"" + capacity + "\""))));
    }

    // ---- booking ----

    @ParameterizedTest
    @CsvSource({"ETUDIANT, Votre demande est envoyée.", "PROF, Votre réservation est confirmée."})
    void validBookingRedirectsToMyBookings(Role role, String message) throws Exception {
        mvc.perform(book("10:00", "11:00", "Révision").with(as(role)).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/mes-reservations"))
                .andExpect(flash().attribute("success", containsString(message)));
        verify(bookingRepository).save(any());
    }

    @Test
    void onlyTheStudentSeesTheLimits() throws Exception {
        mvc.perform(bookingPage().with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString("2 h par jour"), containsString("18/03/2030"),
                        containsString("validation d'un administrateur"), containsString("Envoyer la demande"),
                        containsString("05/03/2030, de 10:00 à 11:00"))));
        mvc.perform(bookingPage().with(as(Role.PROF)))
                .andExpect(content().string(not(containsString("2 h par jour"))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "10:00 | 11:00 | ''       | Le motif est obligatoire.",
            "11:00 | 10:00 | Révision | L&#39;heure de fin doit être après",
            "''    | 10:00 | Révision | Le début et la fin sont obligatoires.",
            "abc   | 10:00 | Révision | n&#39;a pas le bon format",
    })
    void invalidBookingAnswers400AndKeepsTheFields(String start, String end, String purpose, String message)
            throws Exception {
        mvc.perform(book(start, end, purpose).with(as(Role.PROF)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(containsString(message), containsString("Corrigez les champs"),
                        containsString("value=\"" + end + "\""), containsString(purpose + "</textarea>"))));
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void takenSlotAnswers409AndKeepsTheTextSafely() throws Exception {
        when(bookingRepository.findByRoomBetween(any(), any(), any(), any()))
                .thenReturn(List.of(booking(7L, prof, "10:00", "12:00", BookingStatus.CONFIRMEE)));

        mvc.perform(book("11:00", "12:00", XSS).with(as(Role.ETUDIANT)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(
                        containsString("La salle est réservée de 10:00 à 12:00."), not(containsString("Motif privé")),
                        not(containsString("Nom PROF")),
                        containsString("cherchez une autre salle libre"),
                        containsString("&lt;script&gt;alert(1)&lt;/script&gt;</textarea>"),
                        not(containsString(XSS)))));
    }

    @Test
    void slotTakenAtTheSameMomentAnswers409() throws Exception {
        // doThrow: when(...) would first run the answer of setUp.
        doThrow(new DataIntegrityViolationException("bookings_no_overlap")).when(bookingRepository).save(any());

        mvc.perform(book("10:00", "11:00", "Révision").with(as(Role.PROF)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("vient d&#39;être réservé"),
                        not(containsString("bookings_no_overlap")))));
    }

    @Test
    void bookingPageOfAnUnknownRoomAnswers404() throws Exception {
        mvc.perform(get("/reserver").param("roomId", "99").with(as(Role.PROF))).andExpect(status().isNotFound());
        mvc.perform(get("/reserver").with(as(Role.PROF))).andExpect(redirectedUrl("/salles"));
    }

    // ---- my bookings ----

    @Test
    void myBookingsShowTheReasonAndCancelOnlyWhenAllowed() throws Exception {
        Booking rejected = booking(8L, student, "14:00", "15:00", BookingStatus.EN_ATTENTE);
        rejected.reject(prof, "Travaux");
        myBookings(booking(7L, student, "10:00", "11:00", BookingStatus.CONFIRMEE), rejected);

        mvc.perform(get("/mes-reservations").with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString("Confirmée"), containsString("Refusée"),
                        containsString("Raison du refus : Travaux"), containsString("05/03/2030, de 10:00 à 11:00"),
                        containsString("/mes-reservations/7/annuler"),
                        not(containsString("/mes-reservations/8/annuler")))));
    }

    @Test
    void myBookingsHaveAnEmptyCaseAndPages() throws Exception {
        mvc.perform(get("/mes-reservations").with(as(Role.PROF)))
                .andExpect(content().string(allOf(containsString("Aucune réservation"),
                        not(containsString("Page suivante")))));

        when(bookingRepository.findByUserId(any(), any())).thenReturn(new PageImpl<>(
                List.of(booking(7L, prof, "10:00", "11:00", BookingStatus.CONFIRMEE)), PageRequest.of(1, 20), 45));
        mvc.perform(get("/mes-reservations").param("page", "1").with(as(Role.PROF)))
                .andExpect(content().string(allOf(containsString("Page 2 sur 3"),
                        containsString("/mes-reservations?page=0"), containsString("/mes-reservations?page=2"))));
        mvc.perform(get("/mes-reservations").param("page", "-1").with(as(Role.PROF)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cancellingAsksFirstThenRedirects() throws Exception {
        Booking mine = stored(booking(7L, student, "10:00", "11:00", BookingStatus.CONFIRMEE));

        mvc.perform(get("/mes-reservations/7/annuler").with(as(Role.ETUDIANT)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Oui, annuler")));
        assertThat(mine.getStatus()).isEqualTo(BookingStatus.CONFIRMEE);

        mvc.perform(post("/mes-reservations/7/annuler").with(as(Role.ETUDIANT)).with(csrf()))
                .andExpect(redirectedUrl("/mes-reservations"))
                .andExpect(flash().attribute("success", containsString("est annulée")));
        assertThat(mine.getStatus()).isEqualTo(BookingStatus.ANNULEE);

        mvc.perform(post("/mes-reservations/7/annuler").with(as(Role.ETUDIANT)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("déjà annulée"),
                        not(containsString("Oui, annuler")))));
    }

    @Test
    void bookingOfSomeoneElseIsNeitherShownNorCancelled() throws Exception {
        Booking other = stored(booking(7L, student, "10:00", "11:00", BookingStatus.CONFIRMEE));

        mvc.perform(get("/mes-reservations/7/annuler").with(as(Role.PROF))).andExpect(status().isNotFound());
        mvc.perform(post("/mes-reservations/7/annuler").with(as(Role.PROF)).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(other.getStatus()).isEqualTo(BookingStatus.CONFIRMEE);
    }

    // ---- notifications ----

    @Test
    void notificationsShowTheUnreadOnesAndTheirNumberInTheMenu() throws Exception {
        Notification read = withId(new Notification(student, 1L, "Ancienne", NOW), 8L);
        read.markAsRead();
        myNotifications(withId(new Notification(student, 1L, XSS, NOW), 9L), read);
        when(notificationRepository.countByUserIdAndReadFalse(1L)).thenReturn(3L);

        mvc.perform(get("/notifications").with(as(Role.ETUDIANT)))
                .andExpect(content().string(allOf(containsString("Non lue"), containsString("/notifications/9/lue"),
                        not(containsString("/notifications/8/lue")), containsString("04/03/2030 09:00"),
                        containsString("<span>3</span>"), not(containsString(XSS)))));
    }

    @Test
    void notificationsHaveAnEmptyCase() throws Exception {
        mvc.perform(get("/notifications").with(as(Role.PROF)))
                .andExpect(content().string(containsString("Aucune notification")));
    }

    @Test
    void markingAsReadComesBackToTheSamePage() throws Exception {
        Notification mine = withId(new Notification(student, 1L, "Bonjour", NOW), 9L);
        when(notificationRepository.findByIdAndUserId(9L, 1L)).thenReturn(Optional.of(mine));

        mvc.perform(post("/notifications/9/lue").param("page", "2").with(as(Role.ETUDIANT)).with(csrf()))
                .andExpect(redirectedUrl("/notifications?page=2"));
        assertThat(mine.isRead()).isTrue();
        mvc.perform(post("/notifications/9/lue").with(as(Role.PROF)).with(csrf())).andExpect(status().isNotFound());
    }

    // ---- error pages ----

    @ParameterizedTest
    @CsvSource({"403, Accès refusé", "404, Page introuvable", "400, Demande incorrecte", "500, Une erreur est survenue"})
    void errorPagesHaveOurStyleWithoutTechnicalDetail(int code, String title) throws Exception {
        mvc.perform(error(code, "/mes-reservations").with(as(Role.PROF)))
                .andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(allOf(containsString("<h1>" + title), containsString("app.css"),
                        not(containsString("secret detail")), not(containsString("Exception")))));
        mvc.perform(error(code, "/api/rooms/x").with(as(Role.PROF)))
                .andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(not(containsString("secret detail"))));
    }

    @Test
    void demoDataIsNotActiveByDefault() {
        assertThat(context.getBeansOfType(DemoDataInitializer.class)).isEmpty();
    }

    // ---- helpers ----

    private static final LocalDateTime NOW = LocalDateTime.of(2030, 3, 4, 9, 0);

    private static MockHttpServletRequestBuilder error(int code, String uri) {
        return get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, code)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, uri)
                .requestAttr(RequestDispatcher.ERROR_MESSAGE, "secret detail")
                .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("secret detail"));
    }

    private static MockHttpServletRequestBuilder search(String start, String end) {
        return get("/salles").param("date", "2030-03-05").param("start", start).param("end", end);
    }

    private static MockHttpServletRequestBuilder bookingPage() {
        return get("/reserver").param("roomId", "1").param("date", "2030-03-05")
                .param("start", "10:00").param("end", "11:00");
    }

    private static MockHttpServletRequestBuilder book(String start, String end, String purpose) {
        return post("/reserver").param("roomId", "1").param("date", "2030-03-05")
                .param("start", start).param("end", end).param("purpose", purpose);
    }

    /** Logged in like with the real form: SessionAccountFilter refuses any other kind of account. */
    private RequestPostProcessor as(Role role) {
        return user(new AccountDetails(userRepository.findByEmailIgnoreCase(email(role)).orElseThrow()));
    }

    private static String email(Role role) {
        return role.name().toLowerCase() + "@campus.test";
    }

    private User account(Long id, Role role) {
        User account = withId(new User("Nom " + role, email(role), HASH, role), id);
        when(userRepository.findByEmailIgnoreCase(email(role))).thenReturn(Optional.of(account));
        when(userRepository.findByEmailForUpdate(email(role))).thenReturn(Optional.of(account));
        return account;
    }

    private Booking booking(Long id, User owner, String start, String end, BookingStatus status) {
        TimeSlot slot = new TimeSlot(LocalDateTime.parse("2030-03-05T" + start),
                LocalDateTime.parse("2030-03-05T" + end));
        return withId(new Booking(room, owner, slot, "Motif privé", status, NOW), id);
    }

    private void dayHas(Booking... bookings) {
        when(bookingRepository.findInActiveRoomsBetween(any(), any(), any())).thenReturn(List.of(bookings));
    }

    private void myBookings(Booking... bookings) {
        when(bookingRepository.findByUserId(any(), any())).thenReturn(new PageImpl<>(List.of(bookings)));
    }

    private void myNotifications(Notification... notifications) {
        when(notificationRepository.findByUserId(any(), any())).thenReturn(new PageImpl<>(List.of(notifications)));
    }

    private Booking stored(Booking booking) {
        when(bookingRepository.findByIdAndUserId(booking.getId(), booking.getUser().getId()))
                .thenReturn(Optional.of(booking));
        when(bookingRepository.findStatusById(booking.getId())).thenAnswer(call -> Optional.of(booking.getStatus()));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        return booking;
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
