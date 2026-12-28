package com.campusbook.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.IntegrationTest;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

import jakarta.servlet.RequestDispatcher;

/** An admin changes an account while its owner is logged in: the open sessions follow at once. */
@IntegrationTest
@Transactional
class SessionAccountIT {

    private static final String ADMIN = "test-session-admin@campus.test";
    private static final String PERSON = "test-session-person@campus.test";
    private static final String PASSWORD = "password-1";
    private static final String NEW_PASSWORD = "password-2";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Long personId;

    @BeforeEach
    void setUp() {
        String hash = passwordEncoder.encode(PASSWORD);
        userRepository.save(new User("TEST session admin", ADMIN, hash, Role.ADMIN));
        personId = userRepository.save(new User("TEST session person", PERSON, hash, Role.PROF)).getId();
    }

    @Test
    void newRoleAppliesToTheNextRequestInBothDirections() throws Exception {
        MockHttpSession admin = login(ADMIN, PASSWORD);
        MockHttpSession person = login(PERSON, PASSWORD);
        mvc.perform(get("/admin/salles").session(person)).andExpect(status().isForbidden());

        changeRole(admin, Role.ADMIN);
        mvc.perform(get("/admin/salles").session(person)).andExpect(status().isOk());

        changeRole(admin, Role.ETUDIANT);
        mvc.perform(get("/admin/salles").session(person)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/equipements").param("name", "TEST").session(person).with(csrf()))
                .andExpect(status().isForbidden());
        // Still logged in: only the rights have changed.
        mvc.perform(get("/").session(person)).andExpect(status().isOk());
    }

    /** The error page skips the filter, so the new role must also be in the session. */
    @Test
    void errorPageKnowsTheNewRole() throws Exception {
        MockHttpSession admin = login(ADMIN, PASSWORD);
        MockHttpSession person = login(PERSON, PASSWORD);
        changeRole(admin, Role.ADMIN);
        mvc.perform(get("/admin/salles").session(person)).andExpect(status().isOk());

        changeRole(admin, Role.ETUDIANT);
        mvc.perform(get("/admin/salles").session(person)).andExpect(status().isForbidden());
        mvc.perform(get("/error").session(person)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/admin/salles")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403))
                .andExpect(status().isForbidden())
                .andExpect(authenticated().withRoles("ETUDIANT"))
                .andExpect(content().string(not(containsString("/admin/demandes"))));
    }

    @Test
    void newPasswordEndsAllTheSessionsOfThePersonOnly() throws Exception {
        MockHttpSession admin = login(ADMIN, PASSWORD);
        MockHttpSession computer = login(PERSON, PASSWORD);
        MockHttpSession phone = login(PERSON, PASSWORD);

        mvc.perform(post("/admin/utilisateurs/{id}/mot-de-passe", personId).param("password", NEW_PASSWORD)
                        .session(admin).with(csrf()))
                .andExpect(redirectedUrl("/admin/utilisateurs"));

        mvc.perform(get("/").session(computer).accept(MediaType.TEXT_HTML))
                .andExpect(redirectedUrl("/login"))
                .andExpect(unauthenticated());
        // An action is refused too, not only the reading of a page.
        mvc.perform(post("/reserver").session(phone).with(csrf()).accept(MediaType.TEXT_HTML))
                .andExpect(redirectedUrl("/login"))
                .andExpect(unauthenticated());
        mvc.perform(get("/").session(admin)).andExpect(status().isOk());

        mvc.perform(formLogin().user(PERSON).password(PASSWORD)).andExpect(unauthenticated());
        mvc.perform(get("/").session(login(PERSON, NEW_PASSWORD))).andExpect(status().isOk());
    }

    /** A new role replaces the account of the session: the password must still be compared after that. */
    @Test
    void newPasswordEndsTheSessionEvenAfterANewRole() throws Exception {
        MockHttpSession admin = login(ADMIN, PASSWORD);
        MockHttpSession person = login(PERSON, PASSWORD);
        changeRole(admin, Role.ETUDIANT);
        mvc.perform(get("/").session(person)).andExpect(status().isOk());

        mvc.perform(post("/admin/utilisateurs/{id}/mot-de-passe", personId).param("password", NEW_PASSWORD)
                .session(admin).with(csrf()));

        mvc.perform(get("/").session(person).accept(MediaType.TEXT_HTML)).andExpect(redirectedUrl("/login"));
    }

    /** The login page must be shown: with the old account it would lead back to the planning. */
    @Test
    void passwordChangedByTheApiAlsoEndsTheSession() throws Exception {
        MockHttpSession person = login(PERSON, PASSWORD);

        mvc.perform(put("/api/users/{id}", personId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST session person\",\"role\":\"PROF\",\"password\":\"password-2\"}")
                        .with(httpBasic(ADMIN, PASSWORD)))
                .andExpect(status().isOk());

        mvc.perform(get("/login").session(person)).andExpect(status().isOk()).andExpect(unauthenticated());
    }

    @Test
    void changingOnlyTheNameKeepsTheSession() throws Exception {
        MockHttpSession person = login(PERSON, PASSWORD);

        changeRole(login(ADMIN, PASSWORD), Role.PROF);

        mvc.perform(get("/").session(person)).andExpect(status().isOk())
                .andExpect(content().string(containsString("TEST renamed")));
    }

    private void changeRole(MockHttpSession admin, Role role) throws Exception {
        mvc.perform(post("/admin/utilisateurs/{id}/modifier", personId)
                        .param("name", "TEST renamed").param("role", role.name())
                        .session(admin).with(csrf()))
                .andExpect(redirectedUrl("/admin/utilisateurs"));
    }

    private MockHttpSession login(String email, String password) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user(email).password(password))
                .andExpect(authenticated())
                .andReturn().getRequest().getSession(false);
    }
}
