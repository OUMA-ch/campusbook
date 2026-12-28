package com.campusbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.page.PageQuery;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

import jakarta.persistence.EntityManager;

/** Checks the queries and the constraint in the real database. Each test is rolled back. */
@SpringBootTest
@Transactional
class BookingRepositoryTest {

    private static final LocalDateTime TEN = LocalDateTime.of(2030, 3, 5, 10, 0);
    private static final LocalDateTime NOON = TEN.plusHours(2);

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EquipmentRepository equipmentRepository;

    @Autowired
    private EntityManager entityManager;

    private User user;
    private Equipment projector;
    private Equipment board;
    private Room small;
    private Room big;

    @BeforeEach
    void setUp() {
        user = userRepository.save(new User("TEST repo", "test-booking-repo@campus.test", "not-a-hash", Role.PROF));
        projector = equipmentRepository.save(new Equipment("TEST repo projector"));
        board = equipmentRepository.save(new Equipment("TEST repo board"));
        big = roomRepository.save(new Room("TEST repo b", 50, Set.of(projector, board)));
        small = roomRepository.save(new Room("TEST repo A", 10, Set.of(projector)));
        Room inactive = roomRepository.save(new Room("TEST repo c", 50, Set.of(projector, board)));
        inactive.update("TEST repo c", 50, Set.of(projector, board), false);
    }

    @Test
    void databaseRefusesAnOverlap() {
        book(small, TEN, NOON, BookingStatus.EN_ATTENTE);

        assertThatThrownBy(() -> book(small, TEN.plusHours(1), NOON.plusHours(1), BookingStatus.CONFIRMEE))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("bookings_no_overlap");
    }

    @Test
    void planningQueryKeepsOnlyBlockingBookingsOfActiveRoomsOnThatDay() {
        book(small, NOON, NOON.plusHours(1), BookingStatus.EN_ATTENTE);
        book(big, TEN, NOON, BookingStatus.CONFIRMEE);
        book(small, TEN, NOON, BookingStatus.REFUSEE);
        book(small, TEN.plusDays(1), NOON.plusDays(1), BookingStatus.CONFIRMEE);
        entityManager.flush();
        small.update(small.getName(), small.getCapacity(), Set.of(), false);
        entityManager.flush();

        LocalDateTime midnight = TEN.toLocalDate().atStartOfDay();
        assertThat(bookingRepository.findInActiveRoomsBetween(BookingStatus.BLOCKING, midnight, midnight.plusDays(1)))
                .filteredOn(booking -> booking.getUser().getId().equals(user.getId()))
                .extracting(booking -> booking.getRoom().getId())
                .containsExactly(big.getId());
    }

    @Test
    void databaseAcceptsTouchingSlots() {
        book(small, TEN, NOON, BookingStatus.CONFIRMEE);
        book(small, NOON, NOON.plusHours(2), BookingStatus.CONFIRMEE);

        assertThat(roomBookings()).hasSize(2);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"REFUSEE", "ANNULEE"})
    void refusedAndCancelledBookingsBlockNothing(BookingStatus status) {
        book(small, TEN, NOON, status);

        assertThat(roomBookings()).isEmpty();
        assertThat(bookingRepository.findByUserBetween(user.getId(), BookingStatus.BLOCKING,
                TEN.minusHours(1), NOON)).isEmpty();
        assertThat(available(TEN, NOON, 1)).containsExactly("TEST repo A", "TEST repo b");
        book(small, TEN, NOON, BookingStatus.CONFIRMEE);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"EN_ATTENTE", "CONFIRMEE"})
    void busyRoomIsNotAvailable(BookingStatus status) {
        book(small, TEN, NOON, status);

        assertThat(available(TEN.plusMinutes(30), TEN.plusMinutes(60), 1)).containsExactly("TEST repo b");
        assertThat(available(TEN.minusHours(1), TEN.plusMinutes(1), 1)).containsExactly("TEST repo b");
        assertThat(available(NOON, NOON.plusHours(1), 1)).containsExactly("TEST repo A", "TEST repo b");
        assertThat(available(TEN.minusHours(1), TEN, 1)).containsExactly("TEST repo A", "TEST repo b");
    }

    @Test
    void searchFiltersByCapacityAndByAllEquipments() {
        assertThat(available(TEN, NOON, 10)).containsExactly("TEST repo A", "TEST repo b");
        assertThat(available(TEN, NOON, 11)).containsExactly("TEST repo b");
        assertThat(available(TEN, NOON, 1, projector.getId())).containsExactly("TEST repo A", "TEST repo b");
        assertThat(available(TEN, NOON, 1, projector.getId(), board.getId())).containsExactly("TEST repo b");
        assertThat(available(TEN, NOON, 1, projector.getId(), -1L)).isEmpty();
    }

    @Test
    void searchLoadsAllTheEquipmentsInOneQuery() {
        entityManager.flush();
        entityManager.clear();

        List<Room> rooms = search(TEN, NOON, 1, projector.getId());
        entityManager.clear();

        // Detached now: a collection that was not loaded would throw LazyInitializationException.
        assertThat(rooms).filteredOn(room -> room.getName().equals("TEST repo b"))
                .singleElement()
                .satisfies(room -> assertThat(room.getEquipments()).hasSize(2));
    }

    @Test
    void historyIsNewestFirstAndLoadsRoomAndOwnerInTheSameQuery() {
        book(small, NOON, NOON.plusHours(1), BookingStatus.CONFIRMEE);
        book(big, TEN, NOON, BookingStatus.REFUSEE);
        entityManager.clear();

        Page<Booking> mine = bookingRepository.findByUserId(user.getId(), new PageQuery(0, 1).newestFirst());
        entityManager.clear();
        Page<Booking> refused = bookingRepository.findAllByStatus(BookingStatus.REFUSEE,
                new PageQuery(null, null).newestFirst());
        Page<Booking> all = bookingRepository.findAllBy(new PageQuery(0, 2).newestFirst());
        entityManager.clear();

        // Detached now: a relation that was not loaded would throw LazyInitializationException.
        assertThat(mine.getTotalElements()).isEqualTo(2);
        assertThat(mine).extracting(booking -> booking.getRoom().getName()).containsExactly("TEST repo b");
        assertThat(refused).allMatch(booking -> booking.getStatus() == BookingStatus.REFUSEE);
        assertThat(refused.getContent().getFirst().getUser().getName()).isEqualTo("TEST repo");
        assertThat(all).extracting(booking -> booking.getRoom().getName() + "/" + booking.getUser().getName())
                .containsExactly("TEST repo b/TEST repo", "TEST repo A/TEST repo");
    }

    @Test
    void requestsAreNearestFirstAndStartedOnesLast() {
        book(big, NOON, NOON.plusHours(1), BookingStatus.EN_ATTENTE);
        book(small, TEN, NOON, BookingStatus.EN_ATTENTE);
        book(small, TEN.minusHours(2), TEN.minusHours(1), BookingStatus.EN_ATTENTE);
        book(big, TEN, NOON, BookingStatus.CONFIRMEE);

        Page<Booking> requests = bookingRepository.findNearestFirst(BookingStatus.EN_ATTENTE,
                TEN.minusMinutes(1), new PageQuery(null, 100).unsorted());

        // The database may contain other requests: only the order of ours is checked.
        assertThat(requests).filteredOn(booking -> booking.getUser().getId().equals(user.getId()))
                .extracting(booking -> booking.getSlot().start())
                .containsExactly(TEN, NOON, TEN.minusHours(2));
    }

    @Test
    void historyFiltersWorkAloneAndTogether() {
        book(small, TEN, NOON, BookingStatus.CONFIRMEE);
        book(small, NOON, NOON.plusHours(1), BookingStatus.REFUSEE);
        book(small, TEN.plusDays(1), NOON.plusDays(1), BookingStatus.CONFIRMEE);
        book(big, TEN, NOON, BookingStatus.CONFIRMEE);

        assertThat(history(new BookingFilter(null, null, null))).hasSize(4);
        assertThat(history(new BookingFilter(BookingStatus.REFUSEE, null, null))).hasSize(1);
        assertThat(history(new BookingFilter(null, small.getId(), null))).hasSize(3);
        assertThat(history(new BookingFilter(null, null, TEN.toLocalDate()))).hasSize(3);
        assertThat(history(new BookingFilter(BookingStatus.CONFIRMEE, small.getId(), TEN.toLocalDate())))
                .singleElement().satisfies(booking -> assertThat(booking.getSlot().start()).isEqualTo(TEN));
    }

    @Test
    void onlyUnfinishedBlockingBookingsAreCounted() {
        book(small, TEN, NOON, BookingStatus.CONFIRMEE);
        book(small, NOON, NOON.plusHours(1), BookingStatus.EN_ATTENTE);
        book(small, NOON.plusHours(1), NOON.plusHours(2), BookingStatus.ANNULEE);
        book(big, TEN, NOON, BookingStatus.CONFIRMEE);

        assertThat(countUnfinished(TEN.plusHours(1))).isEqualTo(2);
        assertThat(countUnfinished(NOON)).isEqualTo(1);
    }

    private long countUnfinished(LocalDateTime now) {
        return bookingRepository.countByRoomIdAndStatusInAndEndTimeAfter(small.getId(), BookingStatus.BLOCKING, now);
    }

    private List<Booking> history(BookingFilter filter) {
        return bookingRepository.findHistory(filter.status(), filter.roomId(), filter.from(), filter.to(),
                        new PageQuery(null, 100).newestFirst()).stream()
                .filter(booking -> booking.getUser().getId().equals(user.getId()))
                .toList();
    }

    private void book(Room room, LocalDateTime start, LocalDateTime end, BookingStatus status) {
        bookingRepository.saveAndFlush(new Booking(room, user, new TimeSlot(start, end), "TEST", status, TEN));
    }

    private List<Booking> roomBookings() {
        return bookingRepository.findByRoomBetween(small.getId(), BookingStatus.BLOCKING,
                TEN.minusHours(10), TEN.plusHours(10));
    }

    private List<Room> search(LocalDateTime start, LocalDateTime end, int minCapacity, Long... equipmentIds) {
        return bookingRepository.findAvailableRooms(start, end, minCapacity, List.of(equipmentIds),
                equipmentIds.length, BookingStatus.BLOCKING);
    }

    /** Only the rooms of this test: the database may contain others. */
    private List<String> available(LocalDateTime start, LocalDateTime end, int minCapacity, Long... equipmentIds) {
        return search(start, end, minCapacity, equipmentIds).stream()
                .map(Room::getName)
                .filter(name -> name.startsWith("TEST repo"))
                .toList();
    }
}
