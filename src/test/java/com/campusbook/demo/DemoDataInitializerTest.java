package com.campusbook.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import com.campusbook.booking.Booking;
import com.campusbook.booking.BookingRepository;
import com.campusbook.booking.BookingService;
import com.campusbook.booking.BookingStatus;
import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.notification.NotificationRepository;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.room.RoomService;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;
import com.campusbook.user.UserService;

/** Real services with their rules; the repositories are small fakes, so the database is not touched. */
@SpringBootTest
@ActiveProfiles("demo")
@ExtendWith(OutputCaptureExtension.class)
class DemoDataInitializerTest {

    private static final String PASSWORD = "s3cret-${value}";
    private static final Set<String> DEMO_EMAILS = Set.of("admin@demo.campusbook.test",
            "prof@demo.campusbook.test", "etudiant@demo.campusbook.test");

    @Autowired
    private RoomService roomService;
    @Autowired
    private EquipmentService equipmentService;
    @Autowired
    private UserService userService;
    @Autowired
    private BookingService bookingService;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private Clock clock;
    @Autowired
    private PasswordEncoder passwordEncoder;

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

    private final List<User> users = new ArrayList<>();
    private final List<Room> rooms = new ArrayList<>();
    private final List<Equipment> equipments = new ArrayList<>();
    private final List<Booking> bookings = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong();

    @BeforeEach
    void setUp() {
        when(userRepository.save(any())).thenAnswer(call -> store(users, call.getArgument(0)));
        when(roomRepository.save(any())).thenAnswer(call -> store(rooms, call.getArgument(0)));
        when(equipmentRepository.save(any())).thenAnswer(call -> store(equipments, call.getArgument(0)));
        when(bookingRepository.save(any())).thenAnswer(call -> store(bookings, call.getArgument(0)));
        when(equipmentRepository.findAllById(any())).thenAnswer(call -> equipments.stream()
                .filter(equipment -> ((Set<?>) call.getArgument(0)).contains(equipment.getId())).toList());
        when(userRepository.findByEmailIgnoreCase(any())).thenAnswer(call -> user(call.getArgument(0)));
        when(userRepository.findByEmailForUpdate(any())).thenAnswer(call -> user(call.getArgument(0)));
        when(roomRepository.findByIdForUpdate(any())).thenAnswer(call -> rooms.stream()
                .filter(room -> room.getId().equals(call.getArgument(0))).findFirst());
        when(bookingRepository.findByIdForUpdate(any())).thenAnswer(call -> booking(call.getArgument(0)));
        when(bookingRepository.findStatusById(any()))
                .thenAnswer(call -> booking(call.getArgument(0)).map(Booking::getStatus));
    }

    @Test
    void emptyApplicationIsFilledWithoutLoggingThePassword(CapturedOutput output) {
        run(Map.of("APP_DEMO_PASSWORD", PASSWORD));

        assertThat(users).extracting(User::getRole).containsExactly(Role.ADMIN, Role.PROF, Role.ETUDIANT);
        assertThat(users).allMatch(user -> user.getEmail().endsWith("@demo.campusbook.test"))
                .allMatch(user -> passwordEncoder.matches(PASSWORD, user.getPasswordHash()));
        assertThat(rooms).hasSize(5);
        assertThat(equipments).isNotEmpty();
        LocalDateTime now = LocalDateTime.now(clock);
        assertThat(bookings).isNotEmpty().allMatch(booking -> booking.getSlot().start().isAfter(now));
        assertThat(bookings).extracting(Booking::getStatus)
                .contains(BookingStatus.EN_ATTENTE, BookingStatus.CONFIRMEE, BookingStatus.REFUSEE);
        assertThat(output).contains("Demo data created", "etudiant@demo.campusbook.test").doesNotContain(PASSWORD);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void withoutPasswordNothingIsCreatedAndTheLogSaysIt(CapturedOutput output) {
        run(Map.of());

        assertNothingCreated();
        assertThat(output).contains("WARN", "Demo data not created", "APP_DEMO_PASSWORD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "short"})
    void invalidPasswordCreatesNothing(String password, CapturedOutput output) {
        run(Map.of("APP_DEMO_PASSWORD", password));

        assertNothingCreated();
        assertThat(output).contains("Demo data not created");
    }

    /** Even an inactive room counts: this is not an empty application. */
    @Test
    void applicationWithARoomIsNeverChanged(CapturedOutput output) {
        when(roomRepository.findAllByOrderByNameAsc()).thenReturn(List.of(new Room("TEST", 10, Set.of())));

        run(Map.of("APP_DEMO_PASSWORD", PASSWORD));

        assertNothingCreated();
        assertThat(output).contains("already contains rooms");
    }

    @Test
    void existingDemoAccountsGetThePasswordAndNothingElseChanges(CapturedOutput output) {
        demoAccountsExist();

        run(Map.of("APP_DEMO_PASSWORD", PASSWORD));

        assertThat(users).filteredOn(user -> user.getEmail().endsWith("@demo.campusbook.test")).hasSize(4);
        for (User user : users) {
            if (DEMO_EMAILS.contains(user.getEmail())) {
                assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
            } else {
                assertThat(user.getPasswordHash()).isEqualTo("old-hash");
            }
            assertThat(user.getName()).isEqualTo("Nom");
            assertThat(user.getRole()).isEqualTo(Role.PROF);
        }
        assertNothingCreated();
        verifyNoInteractions(bookingRepository, notificationRepository, equipmentRepository);
        assertThat(output).contains("Demo accounts whose password is now the value of APP_DEMO_PASSWORD: 3.")
                .doesNotContain(PASSWORD);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "short7!"})
    void invalidPasswordResetsNothing(String password, CapturedOutput output) {
        demoAccountsExist();

        run(Map.of("APP_DEMO_PASSWORD", password));

        assertThat(users).allMatch(user -> user.getPasswordHash().equals("old-hash"));
        assertThat(output).contains("not reset").doesNotContain("short7!");
    }

    @Test
    void existingAccountIsKept(CapturedOutput output) {
        when(userRepository.existsByEmailIgnoreCase("admin@demo.campusbook.test")).thenReturn(true);

        run(Map.of("APP_DEMO_PASSWORD", PASSWORD));

        assertNothingCreated();
        assertThat(output).contains("Demo data not created, nothing was changed");
    }

    /** The three demo accounts and two others, in an application that already has a room. */
    private void demoAccountsExist() {
        for (String email : List.of("admin@demo.campusbook.test", "prof@demo.campusbook.test",
                "etudiant@demo.campusbook.test", "other@demo.campusbook.test", "admin@campus.test")) {
            store(users, new User("Nom", email, "old-hash", Role.PROF));
        }
        when(userRepository.findAllSortedByName()).thenReturn(users);
        when(userRepository.findByIdForUpdate(any())).thenAnswer(call -> users.stream()
                .filter(user -> user.getId().equals(call.getArgument(0))).findFirst());
        when(roomRepository.findAllByOrderByNameAsc()).thenReturn(List.of(new Room("TEST", 10, Set.of())));
    }

    private void assertNothingCreated() {
        verify(userRepository, never()).save(any());
        verify(roomRepository, never()).save(any());
        verify(bookingRepository, never()).save(any());
    }

    private void run(Map<String, String> environment) {
        new DemoDataInitializer(roomService, equipmentService, userService, bookingService, transaction, clock,
                environment).run(null);
    }

    private <T> T store(List<T> list, T entity) {
        ReflectionTestUtils.setField(entity, "id", ids.incrementAndGet());
        list.add(entity);
        return entity;
    }

    private Optional<User> user(String email) {
        return users.stream().filter(user -> user.getEmail().equals(email)).findFirst();
    }

    private Optional<Booking> booking(Long id) {
        return bookings.stream().filter(booking -> booking.getId().equals(id)).findFirst();
    }
}
