package com.campusbook.booking;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.booking.PlanningResponse.BusySlot;
import com.campusbook.booking.PlanningResponse.Cell;
import com.campusbook.booking.PlanningResponse.RoomRow;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/** The planning of one day: shared by the home page and GET /api/planning. */
@Service
public class PlanningService {

    static final int FIRST_HOUR = 8;
    static final int LAST_HOUR = 20;
    static final int MIN_YEAR = 2000;
    static final int MAX_YEAR = 2100;

    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final UserRepository userRepository;
    private final TimeSlotValidator slotValidator;
    private final Clock clock;

    public PlanningService(BookingRepository bookingRepository, RoomRepository roomRepository,
                           UserRepository userRepository, TimeSlotValidator slotValidator, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.roomRepository = roomRepository;
        this.userRepository = userRepository;
        this.slotValidator = slotValidator;
        this.clock = clock;
    }

    /** @param wantedDate null for today */
    @Transactional(readOnly = true)
    public PlanningResponse findByDate(String email, LocalDate wantedDate) {
        LocalDate date = wantedDate == null ? LocalDate.now(clock) : wantedDate;
        checkYear(date);
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
        LocalDateTime midnight = date.atStartOfDay();
        List<Room> rooms = roomRepository.findAllByActiveTrueOrderByNameAsc();
        List<Booking> bookings = bookingRepository.findInActiveRoomsBetween(BookingStatus.BLOCKING,
                midnight, midnight.plusDays(1));

        List<Integer> hours = hours(midnight, bookings);
        // The date rules are the same for all the rooms: checked once per hour.
        Set<Integer> bookableHours = hours.stream()
                .filter(hour -> slotValidator.isBookable(user.getRole(),
                        midnight.plusHours(hour), midnight.plusHours(hour + 1)))
                .collect(Collectors.toSet());
        Set<Integer> pastHours = hours.stream()
                .filter(hour -> slotValidator.isPast(midnight.plusHours(hour)))
                .collect(Collectors.toSet());
        Map<Long, List<Booking>> byRoom = bookings.stream()
                .collect(Collectors.groupingBy(booking -> booking.getRoom().getId()));

        List<RoomRow> rows = rooms.stream()
                .map(room -> new RoomRow(room.getId(), room.getName(), room.getCapacity(),
                        cells(midnight, hours, bookableHours, pastHours,
                                byRoom.getOrDefault(room.getId(), List.of()), user)))
                .toList();
        return new PlanningResponse(date, hours, rows);
    }

    /** A date too far away does not fit in the database, and the next day may not even exist. */
    static void checkYear(LocalDate date) {
        if (date.getYear() < MIN_YEAR || date.getYear() > MAX_YEAR) {
            throw new InvalidRequestException(
                    "L'année doit être entre " + MIN_YEAR + " et " + MAX_YEAR + ".");
        }
    }

    /** From 8 to 20, wider when a booking is outside. */
    private static List<Integer> hours(LocalDateTime midnight, List<Booking> bookings) {
        int first = FIRST_HOUR;
        int end = LAST_HOUR;
        for (Booking booking : bookings) {
            TimeSlot slot = booking.getSlot();
            LocalDateTime nextMidnight = midnight.plusDays(1);
            first = Math.min(first, slot.start().isBefore(midnight) ? 0 : slot.start().getHour());
            // 21:30 needs the column that ends at 22:00.
            end = Math.max(end, slot.end().isBefore(nextMidnight)
                    ? slot.end().minusNanos(1).getHour() + 1
                    : 24);
        }
        return IntStream.range(first, end).boxed().toList();
    }

    private static List<Cell> cells(LocalDateTime midnight, List<Integer> hours, Set<Integer> bookableHours,
                                    Set<Integer> pastHours, List<Booking> bookings, User user) {
        return hours.stream().map(hour -> {
            TimeSlot cell = new TimeSlot(midnight.plusHours(hour), midnight.plusHours(hour + 1));
            List<BusySlot> busy = bookings.stream()
                    .filter(booking -> booking.getSlot().overlaps(cell))
                    .map(booking -> new BusySlot(booking.getSlot().start(), booking.getSlot().end(),
                            booking.getStatus(), booking.getUser().getId().equals(user.getId())))
                    .toList();
            return new Cell(hour, busy.isEmpty() && bookableHours.contains(hour), pastHours.contains(hour), busy);
        }).toList();
    }
}
