package com.campusbook.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

@Service
public class BookingService {

    static final int MAX_PURPOSE_LENGTH = 255;

    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final UserRepository userRepository;
    private final TimeSlotValidator slotValidator;
    private final BookingProperties properties;
    private final Clock clock;

    public BookingService(BookingRepository bookingRepository, RoomRepository roomRepository,
                          UserRepository userRepository, TimeSlotValidator slotValidator,
                          BookingProperties properties, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.roomRepository = roomRepository;
        this.userRepository = userRepository;
        this.slotValidator = slotValidator;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Locks the user, then the room, always in this order (another order could cause a deadlock).
     * A simultaneous request waits here, then sees the booking saved by the first one.
     *
     * @param email the logged-in user, never a value of the request
     */
    @Transactional
    public BookingResponse create(String email, BookingRequest request) {
        if (request.roomId() == null) {
            throw new InvalidRequestException("Room id is required");
        }
        String purpose = validPurpose(request.purpose());
        TimeSlot slot = slotValidator.validSlot(request.startTime(), request.endTime());

        User user = userRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new NotFoundException("User not found"));
        slotValidator.checkAdvanceLimit(user.getRole(), slot);
        Room room = roomRepository.findByIdForUpdate(request.roomId())
                .filter(Room::isActive)
                .orElseThrow(() -> new NotFoundException("Room " + request.roomId() + " not found"));

        checkRoomIsFree(room, slot);
        if (user.getRole() == Role.ETUDIANT) {
            checkDailyLimit(user, slot);
        }
        BookingStatus status = user.getRole() == Role.ETUDIANT
                ? BookingStatus.EN_ATTENTE
                : BookingStatus.CONFIRMEE;
        Booking booking = bookingRepository.save(
                new Booking(room, user, slot, purpose, status, LocalDateTime.now(clock)));
        return BookingResponse.from(booking);
    }

    private void checkRoomIsFree(Room room, TimeSlot slot) {
        boolean busy = bookingRepository.findByRoomBetween(room.getId(), BookingStatus.BLOCKING,
                        slot.startOfDay(), slot.startOfNextDay()).stream()
                .anyMatch(existing -> existing.getSlot().overlaps(slot));
        if (busy) {
            throw new ConflictException("Room '" + room.getName() + "' is already booked during this slot");
        }
    }

    private void checkDailyLimit(User user, TimeSlot slot) {
        List<Booking> sameDay = bookingRepository.findByUserBetween(user.getId(), BookingStatus.BLOCKING,
                slot.startOfDay(), slot.startOfNextDay());
        Duration total = sameDay.stream()
                .map(booking -> booking.getSlot().duration())
                .reduce(slot.duration(), Duration::plus);
        if (total.compareTo(properties.studentMaxPerDay()) > 0) {
            throw new ConflictException("A student can book at most "
                    + properties.studentMaxPerDay().toMinutes() + " minutes per day");
        }
    }

    private static String validPurpose(String rawPurpose) {
        if (rawPurpose == null || rawPurpose.isBlank()) {
            throw new InvalidRequestException("Purpose is required");
        }
        String purpose = rawPurpose.strip();
        if (purpose.codePointCount(0, purpose.length()) > MAX_PURPOSE_LENGTH) {
            throw new InvalidRequestException(
                    "Purpose must be at most " + MAX_PURPOSE_LENGTH + " characters");
        }
        return purpose;
    }
}
