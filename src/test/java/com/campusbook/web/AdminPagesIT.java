package com.campusbook.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.campusbook.IntegrationTest;
import com.campusbook.booking.Booking;
import com.campusbook.booking.BookingFilter;
import com.campusbook.booking.BookingRepository;
import com.campusbook.booking.BookingService;
import com.campusbook.booking.BookingStatus;
import com.campusbook.booking.TimeSlot;
import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.equipment.EquipmentRequest;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.notification.Notification;
import com.campusbook.notification.NotificationRepository;
import com.campusbook.page.PageQuery;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.room.RoomRequest;
import com.campusbook.room.RoomService;
import com.campusbook.security.AccountDetails;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;
import com.campusbook.user.UserService;

import jakarta.servlet.RequestDispatcher;

/**
 * The pages of the admin: real filters, pages and services; only the repositories are mocks.
 * On the campus it is always 2030-03-04 09:00.
 */
@IntegrationTest
class AdminPagesIT {

    private static final LocalDateTime NOW = LocalDateTime.of(2030, 3, 4, 9, 0);
    private static final LocalDateTime TOMORROW = LocalDateTime.of(2030, 3, 5, 10, 0);
    private static final String XSS = "<script>alert(1)</script>";
    private static final String SECRET = "secret-password-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RoomService roomService;

    @Autowired
    private EquipmentService equipmentService;

    @Autowired
    private UserService userService;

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
        return Clock.fixed(NOW.atZone(zone).toInstant(), zone);
    }

    private User student;
    private User admin;
    private Room room;
    private Equipment projector;

    @BeforeEach
    void setUp() {
        student = account(1L, Role.ETUDIANT);
        account(2L, Role.PROF);
        admin = account(3L, Role.ADMIN);
        projector = withId(new Equipment("Projecteur"), 5L);
        room = withId(new Room("Salle A101", 30, Set.of(projector)), 1L);
        when(userRepository.findAllSortedByName()).thenReturn(List.of(admin, student));
        when(userRepository.findAllByRoleForUpdate(Role.ADMIN)).thenReturn(List.of(admin));
        when(userRepository.save(any())).thenAnswer(call -> withId(call.getArgument(0), 60L));
        when(roomRepository.findAllByOrderByNameAsc()).thenReturn(List.of(room));
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(room));
        when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(room));
        when(roomRepository.save(any())).thenAnswer(call -> withId(call.getArgument(0), 61L));
        when(equipmentRepository.findAllByOrderByNameAsc()).thenReturn(List.of(projector));
        when(equipmentRepository.findById(5L)).thenReturn(Optional.of(projector));
        when(equipmentRepository.findAllById(any())).thenReturn(List.of(projector));
        when(equipmentRepository.save(any())).thenAnswer(call -> withId(call.getArgument(0), 62L));
        requests();
        history();
        stored(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE));
    }

    // ---- rights ----

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin/demandes", "/admin/demandes/7/refuser", "/admin/salles",
            "/admin/salles/nouvelle", "/admin/salles/1/modifier", "/admin/salles/1/desactiver",
            "/admin/equipements", "/admin/equipements/5/renommer", "/admin/utilisateurs",
            "/admin/utilisateurs/nouveau", "/admin/utilisateurs/1/modifier", "/admin/utilisateurs/1/mot-de-passe",
            "/admin/historique", "/admin/historique/7/annuler"})
    void pagesAreForTheAdminOnly(String url) throws Exception {
        mvc.perform(get(url).accept(MediaType.TEXT_HTML))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("/login")));
        for (Role role : List.of(Role.ETUDIANT, Role.PROF)) {
            mvc.perform(get(url).with(as(role))).andExpect(status().isForbidden());
        }
        if (url.equals("/admin")) {
            mvc.perform(get(url).with(as(Role.ADMIN))).andExpect(redirectedUrl("/admin/demandes"));
        } else {
            mvc.perform(get(url).with(as(Role.ADMIN)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(allOf(containsString("aria-current=\"page\""),
                            containsString("Administrateur"), containsString("app.css"))));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/demandes/7/accepter", "/admin/demandes/7/refuser", "/admin/salles/nouvelle",
            "/admin/salles/1/modifier", "/admin/salles/1/desactiver", "/admin/salles/1/reactiver",
            "/admin/equipements", "/admin/equipements/5/renommer", "/admin/utilisateurs/nouveau",
            "/admin/utilisateurs/1/modifier", "/admin/utilisateurs/1/mot-de-passe", "/admin/historique/7/annuler"})
    void actionsNeedTheAdminAndTheCsrfToken(String url) throws Exception {
        mvc.perform(action(url).with(csrf()).accept(MediaType.TEXT_HTML))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("/login")));
        for (Role role : List.of(Role.ETUDIANT, Role.PROF)) {
            mvc.perform(action(url).with(as(role)).with(csrf())).andExpect(status().isForbidden());
        }
        mvc.perform(action(url).with(as(Role.ADMIN))).andExpect(status().isForbidden());

        verify(bookingRepository, never()).findByIdForUpdate(any());
        verify(roomRepository, never()).findByIdForUpdate(any());
        verify(roomRepository, never()).save(any());
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByIdForUpdate(any());
        verifyNoInteractions(equipmentRepository);
    }

    /** The second check: it still protects if a URL is forgotten in SecurityConfig. */
    @Test
    @WithMockUser(roles = "PROF")
    void servicesRefuseTheOtherRolesToo() {
        PageQuery page = new PageQuery(null, null);
        List<ThrowingCallable> calls = List.of(
                () -> bookingService.findPending(page),
                () -> bookingService.countPending(),
                () -> bookingService.search(new BookingFilter(null, null, null), page),
                () -> bookingService.findById(7L),
                () -> bookingService.countUnfinished(1L),
                () -> roomService.updateDetails(1L, new RoomRequest("X", 1, null)),
                () -> roomService.changeActive(1L, false),
                () -> equipmentService.findById(5L),
                () -> equipmentService.update(5L, new EquipmentRequest("X")),
                () -> userService.findById(1L),
                () -> userService.changePassword(1L, SECRET));

        assertThat(calls).allSatisfy(call -> assertThatThrownBy(call).isInstanceOf(AccessDeniedException.class));
    }

    @Test
    void unknownElementsAnswer404() throws Exception {
        for (String url : List.of("/admin/demandes/99/refuser", "/admin/salles/99/modifier",
                "/admin/salles/99/desactiver", "/admin/equipements/99/renommer", "/admin/utilisateurs/99/modifier",
                "/admin/utilisateurs/99/mot-de-passe", "/admin/historique/99/annuler")) {
            mvc.perform(get(url).with(as(Role.ADMIN))).andExpect(status().isNotFound());
        }
        mvc.perform(admin("/admin/demandes/99/accepter")).andExpect(status().isNotFound());
        mvc.perform(admin("/admin/salles/99/reactiver")).andExpect(status().isNotFound());
    }

    // ---- requests ----

    @Test
    void requestsShowTheirDetailsAndTheirNumberInTheMenu() throws Exception {
        requests(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE), booking(8L, NOW.minusHours(1), BookingStatus.EN_ATTENTE));
        when(bookingRepository.countByStatus(BookingStatus.EN_ATTENTE)).thenReturn(12L);

        mvc.perform(get("/admin/demandes").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(
                        containsString("Nom ETUDIANT"), containsString("etudiant@campus.test"),
                        containsString("Salle A101"), containsString("05/03/2030, de 10:00 à 12:00"),
                        containsString("&lt;script&gt;"), not(containsString(XSS)),
                        containsString("/admin/demandes/7/accepter"), containsString("/admin/demandes/7/refuser"),
                        // Already started: it can only be rejected.
                        containsString("a déjà commencé"), not(containsString("/admin/demandes/8/accepter")),
                        containsString("/admin/demandes/8/refuser"), containsString("<span>12</span>"))));
        mvc.perform(get("/").with(as(Role.PROF))).andExpect(content().string(not(containsString("<span>12</span>"))));
    }

    @Test
    void acceptingConfirmsAndNotifies() throws Exception {
        Booking request = stored(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE));

        mvc.perform(admin("/admin/demandes/7/accepter"))
                .andExpect(redirectedUrl("/admin/demandes"))
                .andExpect(flash().attribute("success", containsString("acceptée")));

        assertThat(request.getStatus()).isEqualTo(BookingStatus.CONFIRMEE);
        assertThat(request.getDecidedBy()).isEqualTo(admin);
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void rejectingNeedsAReason() throws Exception {
        Booking request = stored(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE));

        mvc.perform(admin("/admin/demandes/7/refuser").param("reason", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("La raison du refus est obligatoire.")));
        mvc.perform(admin("/admin/demandes/7/refuser").param("reason", "x".repeat(256)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("x".repeat(256) + "</textarea>")));
        assertThat(request.getStatus()).isEqualTo(BookingStatus.EN_ATTENTE);

        mvc.perform(admin("/admin/demandes/7/refuser").param("reason", "Travaux"))
                .andExpect(redirectedUrl("/admin/demandes"));
        assertThat(request.getStatus()).isEqualTo(BookingStatus.REFUSEE);
        assertThat(request.getRejectionReason()).isEqualTo("Travaux");
    }

    @ParameterizedTest
    @ValueSource(strings = {"accepter", "refuser"})
    void requestAlreadyDecidedByAnotherAdminShowsItsCurrentState(String action) throws Exception {
        Booking request = stored(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE));
        request.reject(admin, "Travaux");

        mvc.perform(admin("/admin/demandes/7/" + action).param("reason", "Autre"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("plus en attente : elle est refusée."),
                        containsString("Voici l'état actuel"), containsString("Refusée"),
                        containsString("Travaux"), not(containsString("<textarea")))));
    }

    @Test
    void startedRequestCannotBeAcceptedButTheFormToRejectIsProposed() throws Exception {
        stored(booking(7L, NOW, BookingStatus.EN_ATTENTE));

        mvc.perform(admin("/admin/demandes/7/accepter"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("a déjà commencé"),
                        containsString("Refuser la demande"), containsString("<textarea"))));
    }

    // ---- rooms ----

    @Test
    void roomsShowTheInactiveOnes() throws Exception {
        Room closed = withId(new Room("Salle fermée", 1, Set.of()), 2L);
        closed.changeActive(false);
        when(roomRepository.findAllByOrderByNameAsc()).thenReturn(List.of(room, closed));

        mvc.perform(get("/admin/salles").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("Désactivée"), containsString("Projecteur"),
                        containsString("/admin/salles/1/desactiver"), containsString("/admin/salles/2/reactiver"),
                        not(containsString("/admin/salles/2/desactiver")))));
    }

    @Test
    void roomIsAddedThenListed() throws Exception {
        mvc.perform(admin("/admin/salles/nouvelle").param("name", " Salle B1 ").param("capacity", "20")
                        .param("equipmentIds", "5"))
                .andExpect(redirectedUrl("/admin/salles"))
                .andExpect(flash().attribute("success", "La salle « Salle B1 » est ajoutée."));
        verify(roomRepository).save(any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''    | 20  | 400 | Le nom de la salle est obligatoire.",
            "Salle | abc | 400 | La capacité doit être un nombre entier.",
            "Salle | 0   | 400 | La capacité de la salle doit être supérieure à 0.",
            "Prise | 20  | 409 | La salle « Prise » existe déjà.",
    })
    void wrongRoomKeepsTheFields(String name, String capacity, int code, String message) throws Exception {
        when(roomRepository.existsByNameIgnoreCase("Prise")).thenReturn(true);
        when(roomRepository.existsByNameIgnoreCaseAndIdNot("Prise", 1L)).thenReturn(true);

        for (String url : List.of("/admin/salles/nouvelle", "/admin/salles/1/modifier")) {
            mvc.perform(admin(url).param("name", name).param("capacity", capacity).param("equipmentIds", "5"))
                    .andExpect(status().is(code))
                    .andExpect(content().string(allOf(containsString(message),
                            containsString("value=\"" + name + "\""), containsString("value=\"" + capacity + "\""),
                            containsString("checked=\"checked\""), containsString("action=\"" + url + "\""))));
        }
        assertThat(room.getName()).isEqualTo("Salle A101");
    }

    @Test
    void sameNameAtTheSameMomentIsExplained() throws Exception {
        doThrow(new DataIntegrityViolationException("rooms_name_lower_key")).when(roomRepository).save(any());

        mvc.perform(admin("/admin/salles/nouvelle").param("name", "Salle").param("capacity", "2"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("vient d&#39;être utilisé"),
                        not(containsString("rooms_name_lower_key")))));
    }

    /** Another admin has just closed the room: editing its name must not open it again. */
    @Test
    void editingARoomKeepsItsState() throws Exception {
        room.changeActive(false);

        mvc.perform(admin("/admin/salles/1/modifier").param("name", "Salle A1").param("capacity", "12"))
                .andExpect(redirectedUrl("/admin/salles"));

        assertThat(room.getName()).isEqualTo("Salle A1");
        assertThat(room.getCapacity()).isEqualTo(12);
        assertThat(room.getEquipments()).isEmpty();
        assertThat(room.isActive()).isFalse();
    }

    @Test
    void closingARoomWithBookingsAsksFirstAndKeepsThem() throws Exception {
        Booking request = stored(booking(7L, TOMORROW, BookingStatus.EN_ATTENTE));
        when(bookingRepository.countByRoomIdAndStatusInAndEndTimeAfter(1L, BookingStatus.BLOCKING, NOW)).thenReturn(3L);

        mvc.perform(admin("/admin/salles/1/desactiver")).andExpect(redirectedUrl("/admin/salles/1/desactiver"));
        assertThat(room.isActive()).isTrue();
        mvc.perform(get("/admin/salles/1/desactiver").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("3 réservations"),
                        containsString("Elles restent valables"), containsString("/admin/historique?roomId=1"))));

        mvc.perform(admin("/admin/salles/1/desactiver").param("confirmed", "true"))
                .andExpect(redirectedUrl("/admin/salles"));
        assertThat(room.isActive()).isFalse();
        assertThat(request.getStatus()).isEqualTo(BookingStatus.EN_ATTENTE);
    }

    @Test
    void roomWithoutBookingIsClosedDirectlyThenOpenedAgain() throws Exception {
        mvc.perform(admin("/admin/salles/1/desactiver")).andExpect(redirectedUrl("/admin/salles"));
        assertThat(room.isActive()).isFalse();
        mvc.perform(admin("/admin/salles/1/reactiver")).andExpect(redirectedUrl("/admin/salles"));
        assertThat(room.isActive()).isTrue();
    }

    @Test
    void roomAlreadyClosedByAnotherAdminShowsTheList() throws Exception {
        room.changeActive(false);

        mvc.perform(admin("/admin/salles/1/desactiver"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("est déjà désactivée."),
                        containsString("/admin/salles/1/reactiver"))));
    }

    // ---- equipments ----

    @Test
    void equipmentIsAddedAndRenamed() throws Exception {
        mvc.perform(admin("/admin/equipements").param("name", "Tableau"))
                .andExpect(redirectedUrl("/admin/equipements"));
        verify(equipmentRepository).save(any());

        mvc.perform(admin("/admin/equipements/5/renommer").param("name", " Vidéoprojecteur "))
                .andExpect(redirectedUrl("/admin/equipements"));
        assertThat(projector.getName()).isEqualTo("Vidéoprojecteur");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''   | 400 | équipement est obligatoire.",
            "Pris | 409 | équipement « Pris » existe déjà.",
    })
    void wrongEquipmentNameIsExplained(String name, int code, String message) throws Exception {
        when(equipmentRepository.existsByNameIgnoreCase("Pris")).thenReturn(true);
        when(equipmentRepository.existsByNameIgnoreCaseAndIdNot("Pris", 5L)).thenReturn(true);

        for (String url : List.of("/admin/equipements", "/admin/equipements/5/renommer")) {
            mvc.perform(admin(url).param("name", name))
                    .andExpect(status().is(code))
                    .andExpect(content().string(allOf(containsString(message),
                            containsString("value=\"" + name + "\""))));
        }
        assertThat(projector.getName()).isEqualTo("Projecteur");
    }

    // ---- users ----

    @Test
    void usersAreListedWithoutAnyHash() throws Exception {
        mvc.perform(get("/admin/utilisateurs").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("etudiant@campus.test"),
                        containsString("Étudiant"), not(containsString("old-hash")))));
    }

    @Test
    void accountIsCreatedWithAHashedPassword() throws Exception {
        mvc.perform(admin("/admin/utilisateurs/nouveau").param("name", "Sara").param("email", "Sara@Campus.test")
                        .param("role", "PROF").param("password", SECRET))
                .andExpect(redirectedUrl("/admin/utilisateurs"))
                .andExpect(flash().attribute("success", "Le compte de Sara est créé."));
        verify(userRepository).save(argThat(saved ->
                saved.getEmail().equals("sara@campus.test") && saved.getRole() == Role.PROF
                        && passwordEncoder.matches(SECRET, saved.getPasswordHash())));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''   | a@campus.test    | PROF | 400 | Le nom est obligatoire.",
            "Sara | not-an-email     | PROF | 400 | email n&#39;est pas valide.",
            "Sara | a@campus.test    | BOSS | 400 | Le rôle doit être",
            "Sara | used@campus.test | PROF | 409 | est déjà utilisé.",
    })
    void wrongAccountKeepsTheFieldsButNeverThePassword(String name, String email, String role, int code,
                                                       String message) throws Exception {
        when(userRepository.existsByEmailIgnoreCase("used@campus.test")).thenReturn(true);

        mvc.perform(admin("/admin/utilisateurs/nouveau").param("name", name).param("email", email)
                        .param("role", role).param("password", SECRET))
                .andExpect(status().is(code))
                .andExpect(model().attributeDoesNotExist("password"))
                .andExpect(content().string(allOf(containsString(message),
                        containsString("value=\"" + name + "\""), containsString("value=\"" + email + "\""),
                        not(containsString(SECRET)))));
        verify(userRepository, never()).save(any());
    }

    @Test
    void nameAndRoleChangeButNotTheEmailNorThePassword() throws Exception {
        mvc.perform(admin("/admin/utilisateurs/1/modifier").param("name", "Nouveau").param("role", "PROF")
                        .param("email", "other@campus.test").param("password", SECRET))
                .andExpect(redirectedUrl("/admin/utilisateurs"));

        assertThat(student.getName()).isEqualTo("Nouveau");
        assertThat(student.getRole()).isEqualTo(Role.PROF);
        assertThat(student.getEmail()).isEqualTo("etudiant@campus.test");
        assertThat(student.getPasswordHash()).isEqualTo("old-hash");
    }

    @Test
    void lastAdminKeepsTheirRole() throws Exception {
        mvc.perform(admin("/admin/utilisateurs/3/modifier").param("name", "Autre").param("role", "PROF"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(
                        containsString("Le dernier administrateur ne peut pas perdre son rôle."),
                        containsString("value=\"Autre\""))));
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getName()).isEqualTo("Nom ADMIN");
    }

    @Test
    void newPasswordIsHashedAndNeverShown() throws Exception {
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(student));

        mvc.perform(admin("/admin/utilisateurs/1/mot-de-passe").param("password", "short7!"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(containsString("au moins 8 caractères"),
                        not(containsString("short7!")))));
        assertThat(student.getPasswordHash()).isEqualTo("old-hash");

        mvc.perform(admin("/admin/utilisateurs/1/mot-de-passe").param("password", SECRET))
                .andExpect(redirectedUrl("/admin/utilisateurs"))
                .andExpect(flash().attribute("success", not(containsString(SECRET))));
        assertThat(passwordEncoder.matches(SECRET, student.getPasswordHash())).isTrue();
    }

    // ---- history ----

    @Test
    void historyKeepsTheFiltersInThePagination() throws Exception {
        when(bookingRepository.findHistory(any(), any(), any(), any(), any())).thenReturn(new PageImpl<>(
                List.of(booking(7L, TOMORROW, BookingStatus.CONFIRMEE)), PageRequest.of(1, 20), 45));

        mvc.perform(get("/admin/historique").param("status", "CONFIRMEE").param("roomId", "1")
                        .param("date", "2030-03-05").param("page", "1").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("45 réservations"), containsString("Page 2 sur 3"),
                        containsString("?status=CONFIRMEE&amp;roomId=1&amp;date=2030-03-05&amp;page=0"),
                        containsString("?status=CONFIRMEE&amp;roomId=1&amp;date=2030-03-05&amp;page=2"),
                        stringContainsInOrder("value=\"CONFIRMEE\"", "selected=\"selected\"", "value=\"1\"",
                                "selected=\"selected\"", "value=\"2030-03-05\""))));
    }

    @Test
    void historyProposesToCancelOnlyWhenItWorks() throws Exception {
        history(booking(7L, TOMORROW, BookingStatus.CONFIRMEE), booking(8L, TOMORROW, BookingStatus.ANNULEE),
                booking(9L, NOW.minusHours(2), BookingStatus.CONFIRMEE), booking(10L, NOW.minusHours(1), BookingStatus.CONFIRMEE));

        mvc.perform(get("/admin/historique").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("/admin/historique/7/annuler"),
                        not(containsString("/admin/historique/8/annuler")),
                        not(containsString("/admin/historique/9/annuler")), // finished at 09:00
                        containsString("/admin/historique/10/annuler"))));
    }

    @Test
    void historyWithoutResultOrWithEmptyFieldsIsNotAnError() throws Exception {
        mvc.perform(get("/admin/historique").param("status", "").param("roomId", "").param("date", "")
                        .with(as(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aucune réservation ne correspond")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "status | BOSS       | Le statut choisi",
            "roomId | abc        | La salle choisie",
            "date   | demain     | La date n&#39;a pas le bon format.",
            "date   | 9999-12-31 | année doit être entre",
    })
    void wrongFilterIsExplained(String filter, String value, String message) throws Exception {
        mvc.perform(get("/admin/historique").param(filter, value).with(as(Role.ADMIN)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(containsString(message), containsString("Effacer les filtres"))));
    }

    @Test
    void cancellingAsksFirstNotifiesAndExplainsASecondTry() throws Exception {
        Booking booking = stored(booking(7L, TOMORROW, BookingStatus.CONFIRMEE));

        mvc.perform(get("/admin/historique/7/annuler").with(as(Role.ADMIN)))
                .andExpect(content().string(allOf(containsString("Oui, annuler"), containsString("notification"))));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMEE);

        mvc.perform(admin("/admin/historique/7/annuler")).andExpect(redirectedUrl("/admin/historique"));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.ANNULEE);
        verify(notificationRepository).save(any(Notification.class));

        mvc.perform(admin("/admin/historique/7/annuler"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("déjà annulée"),
                        containsString("Voici l'état actuel"), not(containsString("Oui, annuler")))));
    }

    // ---- header ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void errorPageHasTheSameHeaderAndWorksWithoutTheDatabase(Role role) throws Exception {
        MockHttpServletRequestBuilder error = get("/error").with(as(role))
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/salles")
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500);
        mvc.perform(error).andExpect(content().string(allOf(containsString("Nom " + role),
                containsString(role.label()))));

        when(userRepository.findByEmailIgnoreCase(anyString()))
                .thenThrow(new DataAccessResourceFailureException("secret detail"));
        mvc.perform(error).andExpect(status().is(500))
                .andExpect(content().string(allOf(containsString("Une erreur est survenue"),
                        containsString(email(role)), not(containsString("secret detail")))));
    }

    // ---- helpers ----

    /** A complete and valid form for every action, so only the rights can refuse it. */
    private static MockHttpServletRequestBuilder action(String url) {
        return post(url).param("reason", "Travaux").param("name", "Nom").param("capacity", "10")
                .param("email", "new@campus.test").param("role", "PROF").param("password", SECRET)
                .param("confirmed", "true");
    }

    private MockHttpServletRequestBuilder admin(String url) {
        return post(url).with(as(Role.ADMIN)).with(csrf());
    }

    /** Logged in like with the real form: SessionAccountFilter refuses any other kind of account. */
    private RequestPostProcessor as(Role role) {
        return user(new AccountDetails(userRepository.findByEmailIgnoreCase(email(role)).orElseThrow()));
    }

    private static String email(Role role) {
        return role.name().toLowerCase() + "@campus.test";
    }

    private User account(Long id, Role role) {
        User account = withId(new User("Nom " + role, email(role), "old-hash", role), id);
        when(userRepository.findByEmailIgnoreCase(email(role))).thenReturn(Optional.of(account));
        when(userRepository.findById(id)).thenReturn(Optional.of(account));
        return account;
    }

    private Booking booking(Long id, LocalDateTime start, BookingStatus status) {
        return withId(new Booking(room, student, new TimeSlot(start, start.plusHours(2)), XSS, status, NOW), id);
    }

    private void requests(Booking... bookings) {
        when(bookingRepository.findNearestFirst(any(), any(), any())).thenReturn(new PageImpl<>(List.of(bookings)));
    }

    private void history(Booking... bookings) {
        when(bookingRepository.findHistory(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(bookings)));
    }

    private Booking stored(Booking booking) {
        when(bookingRepository.findWithRoomAndUserById(booking.getId())).thenReturn(Optional.of(booking));
        when(bookingRepository.findStatusById(booking.getId())).thenAnswer(call -> Optional.of(booking.getStatus()));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        return booking;
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
