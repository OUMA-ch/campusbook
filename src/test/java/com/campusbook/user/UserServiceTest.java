package com.campusbook.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String PASSWORD = "password-1";

    @Mock
    private UserRepository userRepository;

    /** Real BCrypt with the lowest cost, so the tests stay fast. */
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder);
    }

    // ---- read ----

    @Test
    void findAllKeepsRepositoryOrder() {
        when(userRepository.findAllSortedByName())
                .thenReturn(List.of(user(2L, "Amina", Role.PROF), user(1L, "Zineb", Role.ADMIN)));

        assertThat(userService.findAll()).extracting(UserResponse::name).containsExactly("Amina", "Zineb");
    }

    @Test
    void findByEmailThrowsNotFoundForUnknownEmail() {
        when(userRepository.findByEmailIgnoreCase("x@campus.test")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.findByEmail("x@campus.test"))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- create ----

    @Test
    void createNormalizesDataAndHashesPassword() {
        UserResponse result = userService.create(
                new UserRequest("  Amina  ", "  Amina@Campus.TEST ", PASSWORD, "PROF"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(result).isEqualTo(new UserResponse(null, "Amina", "amina@campus.test", Role.PROF));
        assertThat(saved.getValue().getPasswordHash()).startsWith("$2a$").isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void createRejectsDuplicateEmailIgnoringCase() {
        when(userRepository.existsByEmailIgnoreCase("amina@campus.test")).thenReturn(true);

        assertThatThrownBy(() -> create("Amina", "AMINA@campus.test", PASSWORD, "PROF"))
                .isInstanceOf(ConflictException.class);
        verify(userRepository, never()).save(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void createRejectsMissingName(String name) {
        assertInvalid(name, "a@campus.test", PASSWORD, "PROF");
    }

    @Test
    void createRejectsNameLongerThan100Characters() {
        assertInvalid("x".repeat(101), "a@campus.test", PASSWORD, "PROF");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "amina", "amina@campus", "@campus.test", "a b@campus.test", "a:b@campus.test",
            "a@b@campus.test"})
    void createRejectsInvalidEmail(String email) {
        assertInvalid("Amina", email, PASSWORD, "PROF");
    }

    @Test
    void createRejectsEmailLongerThan255Characters() {
        assertInvalid("Amina", "a".repeat(250) + "@b.com", PASSWORD, "PROF");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1234567", "          "})
    void createRejectsMissingOrShortPassword(String password) {
        assertInvalid("Amina", "a@campus.test", password, "PROF");
    }

    @Test
    void createCountsPasswordLimitInBytesNotCharacters() {
        // "é" is 1 character but 2 bytes: 36 of them fit in 72 bytes, 37 do not.
        assertInvalid("Amina", "a@campus.test", "x".repeat(73), "PROF");
        assertInvalid("Amina", "a@campus.test", "\u00e9".repeat(37), "PROF");

        assertThat(create("Amina", "a@campus.test", "\u00e9".repeat(36), "PROF")).isNotNull();
        assertThat(create("Amina", "a@campus.test", "12345678", "PROF")).isNotNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "admin", "0", "DIRECTEUR"})
    void createRejectsUnknownRole(String role) {
        assertInvalid("Amina", "a@campus.test", PASSWORD, role);
    }

    // ---- update ----

    @Test
    void updateWithoutPasswordKeepsTheCurrentOne() {
        User prof = existing(user(1L, "Amina", Role.PROF));
        String oldHash = prof.getPasswordHash();

        UserResponse result = userService.update(1L, new UserUpdateRequest("Amina B", "ETUDIANT", null));

        assertThat(result.name()).isEqualTo("Amina B");
        assertThat(result.role()).isEqualTo(Role.ETUDIANT);
        assertThat(prof.getPasswordHash()).isEqualTo(oldHash);
    }

    @Test
    void updateHashesTheNewPassword() {
        User prof = existing(user(1L, "Amina", Role.PROF));

        userService.update(1L, new UserUpdateRequest("Amina", "PROF", "new-password"));

        assertThat(passwordEncoder.matches("new-password", prof.getPasswordHash())).isTrue();
    }

    @Test
    void updateWithInvalidPasswordChangesNothing() {
        User prof = existing(user(1L, "Amina", Role.PROF));

        assertThatThrownBy(() -> userService.update(1L, new UserUpdateRequest("Other", "PROF", "short")))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(prof.getName()).isEqualTo("Amina");
    }

    @Test
    void updateThrowsNotFoundForUnknownUser() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.update(99L, new UserUpdateRequest("Amina", "PROF", null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRefusesToDemoteTheLastAdmin() {
        User admin = existing(user(1L, "Zineb", Role.ADMIN));
        when(userRepository.findAllByRoleForUpdate(Role.ADMIN)).thenReturn(List.of(admin));

        assertThatThrownBy(() -> userService.update(1L, new UserUpdateRequest("Zineb", "PROF", null)))
                .isInstanceOf(ConflictException.class);
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void updateDemotesAnAdminWhenAnotherOneExists() {
        User admin = existing(user(1L, "Zineb", Role.ADMIN));
        when(userRepository.findAllByRoleForUpdate(Role.ADMIN))
                .thenReturn(List.of(admin, user(2L, "Omar", Role.ADMIN)));

        assertThat(userService.update(1L, new UserUpdateRequest("Zineb", "PROF", null)).role())
                .isEqualTo(Role.PROF);
    }

    @Test
    void updateLetsTheLastAdminChangeTheirName() {
        existing(user(1L, "Zineb", Role.ADMIN));

        assertThat(userService.update(1L, new UserUpdateRequest("Zineb B", "ADMIN", null)).name())
                .isEqualTo("Zineb B");
    }

    // ---- first admin and secrets ----

    @Test
    void createFirstAdminRefusesWhenAnAdminExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        assertThatThrownBy(() -> userService.createFirstAdmin("Eve", "eve@campus.test", PASSWORD))
                .isInstanceOf(ConflictException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void requestsNeverPrintThePassword() {
        assertThat(new UserRequest("Amina", "a@campus.test", PASSWORD, "PROF").toString())
                .doesNotContain(PASSWORD);
        assertThat(new UserUpdateRequest("Amina", "PROF", PASSWORD).toString()).doesNotContain(PASSWORD);
    }

    private UserResponse create(String name, String email, String password, String role) {
        return userService.create(new UserRequest(name, email, password, role));
    }

    private void assertInvalid(String name, String email, String password, String role) {
        assertThatThrownBy(() -> create(name, email, password, role))
                .isInstanceOf(InvalidRequestException.class);
        verify(userRepository, never()).save(any());
    }

    private User existing(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private User user(Long id, String name, Role role) {
        User user = new User(name, name.toLowerCase() + "@campus.test", passwordEncoder.encode(PASSWORD), role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
