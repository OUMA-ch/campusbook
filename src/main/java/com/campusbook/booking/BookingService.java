package com.campusbook.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;
import com.campusbook.page.PageQuery;
import com.campusbook.page.PageResponse;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

@Service
public class BookingService {

    /** Purpose of the booking and reason of the rejection: both columns are VARCHAR(255). */
    static final int MAX_TEXT_LENGTH = 255;

    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final UserRepository userRepository;
    private final TimeSlotValidator slotValidator;
    private final BookingProperties properties;
    private final Clock clock;
    private final BookingNotifier notifier;

    public BookingService(BookingRepository bookingRepository, RoomRepository roomRepository,
                          UserRepository userRepository, TimeSlotValidator slotValidator,
                          BookingProperties properties, Clock clock, BookingNotifier notifier) {
        this.bookingRepository = bookingRepository;
        this.roomRepository = roomRepository;
        this.userRepository = userRepository;
        this.slotValidator = slotValidator;
        this.properties = properties;
        this.clock = clock;
        this.notifier = notifier;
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
            throw new InvalidRequestException("La salle est obligatoire.");
        }
        String purpose = validText("Le motif", request.purpose());
        TimeSlot slot = slotValidator.validSlot(request.startTime(), request.endTime());

        User user = userRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
        slotValidator.checkAdvanceLimit(user.getRole(), slot);
        Room room = roomRepository.findByIdForUpdate(request.roomId())
                .filter(Room::isActive)
                .orElseThrow(() -> new NotFoundException("Salle " + request.roomId() + " introuvable."));

        checkRoomIsFree(room, slot);
        if (user.getRole() == Role.ETUDIANT) {
            checkDailyLimit(user, slot);
        }
        BookingStatus status = user.getRole() == Role.ETUDIANT
                ? BookingStatus.EN_ATTENTE
                : BookingStatus.CONFIRMEE;
        Booking booking = bookingRepository.save(
                new Booking(room, user, slot, purpose, status, LocalDateTime.now(clock)));
        if (status == BookingStatus.EN_ATTENTE) {
            notifier.requested(booking);
        }
        return BookingResponse.from(booking);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public BookingResponse approve(String adminEmail, Long id) {
        User admin = findUser(adminEmail);
        Booking booking = lockBooking(id);
        booking.approve(admin, LocalDateTime.now(clock));
        notifier.approved(booking);
        return BookingResponse.from(booking);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public BookingResponse reject(String adminEmail, Long id, RejectionRequest request) {
        String reason = validText("La raison du refus", request.reason());
        User admin = findUser(adminEmail);
        Booking booking = lockBooking(id);
        booking.reject(admin, reason);
        notifier.rejected(booking);
        return BookingResponse.from(booking);
    }

    /** The owner or an admin. An admin cancelling their own booking follows the rule of the admins. */
    @Transactional
    public BookingResponse cancel(String email, Long id) {
        User actor = findUser(email);
        Booking booking = lockBooking(id);
        boolean owner = booking.getUser().getId().equals(actor.getId());
        boolean admin = actor.getRole() == Role.ADMIN;
        if (!owner && !admin) {
            throw new AccessDeniedException("Seul le propriétaire ou un administrateur peut annuler une réservation.");
        }
        booking.cancel(admin, LocalDateTime.now(clock));
        if (!owner) {
            notifier.cancelledByAdmin(booking);
        }
        return BookingResponse.from(booking);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> findMine(String email, PageQuery page) {
        return PageResponse.from(
                bookingRepository.findByUserId(findUser(email).getId(), page.newestFirst()),
                BookingResponse::from);
    }

    /** The bookings of the user, each with the answer to "may I still cancel it?". */
    @Transactional(readOnly = true)
    public PageResponse<MyBooking> findMineWithRights(String email, PageQuery page) {
        User user = findUser(email);
        return PageResponse.from(bookingRepository.findByUserId(user.getId(), page.newestFirst()),
                booking -> withRights(booking, user));
    }

    /** The booking of someone else is "not found", like one that does not exist. */
    @Transactional(readOnly = true)
    public MyBooking findMineById(String email, Long id) {
        User user = findUser(email);
        return bookingRepository.findByIdAndUserId(id, user.getId())
                .map(booking -> withRights(booking, user))
                .orElseThrow(() -> bookingNotFound(id));
    }

    /** What the user must know before booking. */
    @Transactional(readOnly = true)
    public BookingRules rulesFor(String email) {
        return slotValidator.rulesFor(findUser(email).getRole());
    }

    /** @param status null for all the statuses */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public PageResponse<OwnedBookingResponse> findAll(BookingStatus status, PageQuery page) {
        Page<Booking> bookings = status == null
                ? bookingRepository.findAllBy(page.newestFirst())
                : bookingRepository.findAllByStatus(status, page.newestFirst());
        return PageResponse.from(bookings, OwnedBookingResponse::from);
    }

    private User findUser(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
    }

    private MyBooking withRights(Booking booking, User owner) {
        return new MyBooking(BookingResponse.from(booking),
                booking.isCancellable(owner.getRole() == Role.ADMIN, LocalDateTime.now(clock)));
    }

    private static NotFoundException bookingNotFound(Long id) {
        return new NotFoundException("Réservation " + id + " introuvable.");
    }

    /**
     * Of two simultaneous actions, only one passes. The lock alone is not enough: a cancellation
     * waiting behind an approval would then find CONFIRMEE, which can be cancelled. So the status
     * is read before the wait, and must still be the same after it.
     */
    private Booking lockBooking(Long id) {
        BookingStatus before = bookingRepository.findStatusById(id)
                .orElseThrow(() -> bookingNotFound(id));
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> bookingNotFound(id));
        if (booking.getStatus() != before) {
            throw new ConflictException("Cette réservation vient d'être modifiée par quelqu'un d'autre.");
        }
        return booking;
    }

    private void checkRoomIsFree(Room room, TimeSlot slot) {
        boolean busy = bookingRepository.findByRoomBetween(room.getId(), BookingStatus.BLOCKING,
                        slot.startOfDay(), slot.startOfNextDay()).stream()
                .anyMatch(existing -> existing.getSlot().overlaps(slot));
        if (busy) {
            throw new ConflictException("La salle « " + room.getName() + " » est déjà réservée sur ce créneau.");
        }
    }

    private void checkDailyLimit(User user, TimeSlot slot) {
        List<Booking> sameDay = bookingRepository.findByUserBetween(user.getId(), BookingStatus.BLOCKING,
                slot.startOfDay(), slot.startOfNextDay());
        Duration total = sameDay.stream()
                .map(booking -> booking.getSlot().duration())
                .reduce(slot.duration(), Duration::plus);
        if (total.compareTo(properties.studentMaxPerDay()) > 0) {
            throw new ConflictException("Un étudiant peut réserver au maximum "
                    + FrenchText.duration(properties.studentMaxPerDay()) + " par jour.");
        }
    }

    private static String validText(String label, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new InvalidRequestException(label + " est obligatoire.");
        }
        String text = rawText.strip();
        if (text.codePointCount(0, text.length()) > MAX_TEXT_LENGTH) {
            throw new InvalidRequestException(label + " ne doit pas dépasser " + MAX_TEXT_LENGTH + " caractères.");
        }
        return text;
    }
}
