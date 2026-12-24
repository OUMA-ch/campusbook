package com.campusbook.booking;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;
import com.campusbook.room.RoomResponse;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/** In this package and not in "room": bookings depend on rooms, never the opposite. */
@Service
public class AvailabilityService {

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final TimeSlotValidator slotValidator;

    public AvailabilityService(BookingRepository bookingRepository, UserRepository userRepository,
                               TimeSlotValidator slotValidator) {
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.slotValidator = slotValidator;
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> findAvailable(String email, LocalDateTime start, LocalDateTime end,
                                            Integer minCapacity, List<Long> equipmentIds) {
        TimeSlot slot = slotValidator.validSlot(start, end);
        if (minCapacity != null && minCapacity <= 0) {
            throw new InvalidRequestException("La capacité minimale doit être supérieure à 0.");
        }
        Set<Long> wantedIds = validEquipmentIds(equipmentIds);
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
        // Same limit as the booking: do not propose a room that the student cannot book.
        slotValidator.checkAdvanceLimit(user.getRole(), slot);

        return bookingRepository.findAvailableRooms(slot.start(), slot.end(),
                        minCapacity == null ? 1 : minCapacity,
                        wantedIds, wantedIds.size(), BookingStatus.BLOCKING).stream()
                .map(RoomResponse::from)
                .toList();
    }

    private static Set<Long> validEquipmentIds(List<Long> equipmentIds) {
        if (equipmentIds == null) {
            return Set.of();
        }
        if (equipmentIds.stream().anyMatch(Objects::isNull)) {
            throw new InvalidRequestException("Un équipement choisi n'est pas valide.");
        }
        return equipmentIds.stream().collect(Collectors.toSet());
    }
}
