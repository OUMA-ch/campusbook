package com.campusbook.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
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

    @BeforeEach
    void setUp() {
        long id = 1;
        for (Role role : Role.values()) {
            User user = new User(role.name(), email(role), HASH, role);
            ReflectionTestUtils.setField(user, "id", id++);
            when(userRepository.findByEmailIgnoreCase(email(role))).thenReturn(Optional.of(user));
            when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        }
        Room active = new Room("A101", 30, Set.of());
        Room inactive = new Room("B202", 20, Set.of());
        inactive.update("B202", 20, Set.of(), false);
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(active));
        when(roomRepository.findWithEquipmentsById(2L)).thenReturn(Optional.of(inactive));
        when(roomRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(equipmentRepository.save(any())).thenAnswer(call -> call.getArgument(0));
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
            "GET  | /api/users                     | -                                                    | 403 | 403 | 200",
            "POST | /api/users                     | {\"name\":\"A\",\"email\":\"a@b.test\",\"password\":\"12345678\",\"role\":\"PROF\"} | 403 | 403 | 201",
            "PUT  | /api/users/2                   | {\"name\":\"A\",\"role\":\"PROF\"}                   | 403 | 403 | 200",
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
                    .andExpect(jsonPath("$.detail").value("A valid email and password are required"));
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

    private static String email(Role role) {
        return role.name().toLowerCase() + "@campus.test";
    }
}
