package com.campusbook.demo;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.campusbook.booking.BookingRequest;
import com.campusbook.booking.BookingService;
import com.campusbook.booking.RejectionRequest;
import com.campusbook.equipment.EquipmentRequest;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.room.RoomRequest;
import com.campusbook.room.RoomService;
import com.campusbook.user.FirstAdminInitializer;
import com.campusbook.user.Role;
import com.campusbook.user.UserRequest;
import com.campusbook.user.UserResponse;
import com.campusbook.user.UserService;

/**
 * Prepares a demonstration, only with the "demo" profile. First, the demo accounts that already exist
 * get the password of APP_DEMO_PASSWORD, so a forgotten one can be replaced. Then an application
 * without any room is filled: everything is created, or nothing. Nothing else is ever changed.
 */
@Component
@Profile("demo")
@Order(FirstAdminInitializer.ORDER + 1)
public class DemoDataInitializer implements ApplicationRunner {

    static final String PASSWORD = "APP_DEMO_PASSWORD";
    static final String ADMIN = "admin@demo.campusbook.test";
    static final String PROF = "prof@demo.campusbook.test";
    static final String STUDENT = "etudiant@demo.campusbook.test";
    private static final Set<String> ACCOUNTS = Set.of(ADMIN, PROF, STUDENT);

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final RoomService roomService;
    private final EquipmentService equipmentService;
    private final UserService userService;
    private final BookingService bookingService;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final Map<String, String> environment;

    /** The real environment and not @Value, for the same reason as FirstAdminInitializer. */
    @Autowired
    public DemoDataInitializer(RoomService roomService, EquipmentService equipmentService, UserService userService,
                               BookingService bookingService, TransactionTemplate transaction, Clock clock) {
        this(roomService, equipmentService, userService, bookingService, transaction, clock, System.getenv());
    }

    DemoDataInitializer(RoomService roomService, EquipmentService equipmentService, UserService userService,
                        BookingService bookingService, TransactionTemplate transaction, Clock clock,
                        Map<String, String> environment) {
        this.roomService = roomService;
        this.equipmentService = equipmentService;
        this.userService = userService;
        this.bookingService = bookingService;
        this.transaction = transaction;
        this.clock = clock;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        String password = environment.get(PASSWORD);
        if (password == null || password.isBlank()) {
            log.warn("Demo data not created and demo passwords not reset. Set {}, then restart.", PASSWORD);
            return;
        }
        runAsAdmin(() -> {
            resetPasswords(password);
            createIfEmpty(password);
        });
    }

    /** Exact emails only: any other account keeps its password. */
    private void resetPasswords(String password) {
        try {
            // One transaction: the three accounts always have the same password.
            Integer count = transaction.execute(status -> {
                List<UserResponse> accounts = userService.findAll().stream()
                        .filter(user -> ACCOUNTS.contains(user.email()))
                        .toList();
                accounts.forEach(account -> userService.changePassword(account.id(), password));
                return accounts.size();
            });
            log.info("Demo accounts whose password is now the value of {}: {}.", PASSWORD, count);
        } catch (InvalidRequestException ex) {
            log.warn("Demo passwords not reset, nothing was changed: {}", ex.getMessage());
        }
    }

    private void createIfEmpty(String password) {
        if (!roomService.findAll(true).isEmpty()) {
            log.info("Demo data not created: the database already contains rooms. Nothing was changed.");
            return;
        }
        try {
            // One transaction: an error in the middle leaves the database as it was.
            transaction.executeWithoutResult(status -> createAll(password));
            log.info("Demo data created. Accounts: {}, {}, {}. Their password is the value of {}.",
                    ADMIN, PROF, STUDENT, PASSWORD);
        } catch (InvalidRequestException | ConflictException ex) {
            log.warn("Demo data not created, nothing was changed: {}", ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            log.warn("Demo data not created, nothing was changed: it conflicts with existing data.");
        }
    }

    private void createAll(String password) {
        userService.create(new UserRequest("Admin Démo", ADMIN, password, Role.ADMIN.name()));
        userService.create(new UserRequest("Prof Démo", PROF, password, Role.PROF.name()));
        userService.create(new UserRequest("Étudiant Démo", STUDENT, password, Role.ETUDIANT.name()));

        Long projector = equipment("Projecteur");
        Long board = equipment("Tableau blanc");
        Long computers = equipment("Ordinateurs");
        Long video = equipment("Visioconférence");

        Long lectureHall = room("Amphi Ibn Khaldoun", 200, projector, video);
        Long classroom = room("Salle A101", 40, projector, board);
        Long smallClassroom = room("Salle A102", 30, board);
        Long lab = room("Labo informatique B201", 24, projector, computers);
        Long meetingRoom = room("Salle de réunion C301", 10, board, video);

        LocalDate tomorrow = LocalDate.now(clock).plusDays(1);
        book(PROF, lab, tomorrow, 10, 12, "TP de bases de données");
        book(PROF, lectureHall, tomorrow, 14, 16, "Cours de réseaux");
        book(PROF, classroom, tomorrow.plusDays(1), 8, 10, "Travaux dirigés");
        book(ADMIN, meetingRoom, tomorrow.plusDays(1), 15, 17, "Réunion pédagogique");
        // A student: one request waiting, one approved, one rejected.
        book(STUDENT, smallClassroom, tomorrow, 10, 12, "Révision en groupe");
        Long approved = book(STUDENT, meetingRoom, tomorrow.plusDays(1), 9, 11, "Préparation d'un exposé");
        bookingService.approve(ADMIN, approved);
        Long rejected = book(STUDENT, lectureHall, tomorrow.plusDays(2), 13, 14, "Répétition de soutenance");
        bookingService.reject(ADMIN, rejected, new RejectionRequest("Amphi réservé aux cours ce jour-là"));
    }

    private Long equipment(String name) {
        return equipmentService.create(new EquipmentRequest(name)).id();
    }

    private Long room(String name, int capacity, Long... equipmentIds) {
        return roomService.create(new RoomRequest(name, capacity, List.of(equipmentIds))).id();
    }

    private Long book(String email, Long roomId, LocalDate day, int startHour, int endHour, String purpose) {
        LocalDateTime midnight = day.atStartOfDay();
        return bookingService.create(email, new BookingRequest(roomId, midnight.plusHours(startHour),
                midnight.plusHours(endHour), purpose)).id();
    }

    /** Nobody is logged in at startup, but the services check the role. Always removed after. */
    private static void runAsAdmin(Runnable action) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "demo-startup", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        SecurityContextHolder.setContext(context);
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
