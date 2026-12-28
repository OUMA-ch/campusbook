package com.campusbook.user;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

@Service
public class UserService {

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_EMAIL_LENGTH = 255;
    static final int MIN_PASSWORD_LENGTH = 8;
    /** BCrypt ignores everything after 72 bytes, so a longer password must be refused. */
    static final int MAX_PASSWORD_BYTES = 72;

    /** No ':' because HTTP Basic uses it to separate the email from the password. */
    private static final Pattern EMAIL = Pattern.compile("[^\\s@:]+@[^\\s@:]+\\.[^\\s@:]+");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public UserResponse findByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(UserResponse::from)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return userRepository.findAllSortedByName().stream().map(UserResponse::from).toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse create(UserRequest request) {
        return UserResponse.from(
                save(request.name(), request.email(), request.password(), validRole(request.role())));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse update(Long id, UserUpdateRequest request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> userNotFound(id));
        String name = validName(request.name());
        Role role = validRole(request.role());
        String newPassword = request.password() == null ? null : validPassword(request.password());
        if (user.getRole() == Role.ADMIN && role != Role.ADMIN) {
            requireAnotherAdmin(id);
        }
        user.update(name, role);
        if (newPassword != null) {
            user.changePasswordHash(passwordEncoder.encode(newPassword));
        }
        return UserResponse.from(user);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {
        return userRepository.findById(id).map(UserResponse::from).orElseThrow(() -> userNotFound(id));
    }

    /** Locked: the save writes the whole row, and must not undo a role changed at the same moment. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse changePassword(Long id, String newPassword) {
        User user = userRepository.findByIdForUpdate(id).orElseThrow(() -> userNotFound(id));
        user.changePasswordHash(passwordEncoder.encode(validPassword(newPassword)));
        return UserResponse.from(user);
    }

    @Transactional(readOnly = true)
    public boolean adminExists() {
        return userRepository.existsByRole(Role.ADMIN);
    }

    /**
     * Called at startup, when nobody is logged in, so there is no role check.
     * It is safe because it refuses to run once an admin exists.
     */
    @Transactional
    public void createFirstAdmin(String name, String email, String password) {
        if (adminExists()) {
            throw new ConflictException("Un administrateur existe déjà.");
        }
        save(name, email, password, Role.ADMIN);
    }

    private User save(String rawName, String rawEmail, String rawPassword, Role role) {
        String name = validName(rawName);
        String email = validEmail(rawEmail);
        String password = validPassword(rawPassword);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("L'email « " + email + " » est déjà utilisé.");
        }
        User user = new User(name, email, passwordEncoder.encode(password), role);
        userRepository.save(user);
        return user;
    }

    private static NotFoundException userNotFound(Long id) {
        return new NotFoundException("Utilisateur " + id + " introuvable.");
    }

    private void requireAnotherAdmin(Long id) {
        boolean anotherAdmin = userRepository.findAllByRoleForUpdate(Role.ADMIN).stream()
                .anyMatch(admin -> !admin.getId().equals(id));
        if (!anotherAdmin) {
            throw new ConflictException("Le dernier administrateur ne peut pas perdre son rôle.");
        }
    }

    private static String validName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new InvalidRequestException("Le nom est obligatoire.");
        }
        String name = rawName.strip();
        if (name.length() > MAX_NAME_LENGTH) {
            throw new InvalidRequestException(
                    "Le nom ne doit pas dépasser " + MAX_NAME_LENGTH + " caractères.");
        }
        return name;
    }

    private static String validEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new InvalidRequestException("L'email est obligatoire.");
        }
        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
        if (email.length() > MAX_EMAIL_LENGTH) {
            throw new InvalidRequestException(
                    "L'email ne doit pas dépasser " + MAX_EMAIL_LENGTH + " caractères.");
        }
        if (!EMAIL.matcher(email).matches()) {
            throw new InvalidRequestException("L'email n'est pas valide.");
        }
        return email;
    }

    /** The messages never repeat the password. It is not trimmed: spaces are part of it. */
    private static String validPassword(String password) {
        if (password == null || password.isBlank()) {
            throw new InvalidRequestException("Le mot de passe est obligatoire.");
        }
        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_LENGTH) {
            throw new InvalidRequestException(
                    "Le mot de passe doit avoir au moins " + MIN_PASSWORD_LENGTH + " caractères.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidRequestException(
                    "Le mot de passe est trop long (" + MAX_PASSWORD_BYTES + " octets au maximum).");
        }
        return password;
    }

    private static Role validRole(String rawRole) {
        for (Role role : Role.values()) {
            if (role.name().equals(rawRole)) {
                return role;
            }
        }
        throw new InvalidRequestException("Le rôle doit être ADMIN, PROF ou ETUDIANT.");
    }
}
