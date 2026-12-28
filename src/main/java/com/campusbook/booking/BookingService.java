package com.campusbook.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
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

        boolean student = user.getRole() == Role.ETUDIANT;
        if (student && slot.duration().compareTo(properties.studentMaxPerDay()) > 0) {
            // Too long by itself: another room or hour would not help, so this answer comes first.
            checkDailyLimit(user, slot);
        }
        checkRoomIsFree(room, slot);
        if (student) {
            checkDailyLimit(user, slot);
        }
        BookingStatus status = student ? BookingStatus.EN_ATTENTE : BookingStatus.CONFIRMEE;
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

    /** The requests waiting for a decision, the nearest slot first. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public PageResponse<AdminBooking> findPending(PageQuery page) {
        LocalDateTime now = LocalDateTime.now(clock);
        return PageResponse.from(
                bookingRepository.findNearestFirst(BookingStatus.EN_ATTENTE, now, page.unsorted()),
                booking -> AdminBooking.from(booking, now));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public long countPending() {
        return bookingRepository.countByStatus(BookingStatus.EN_ATTENTE);
    }

    /** All the bookings that match the filter, the newest first. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public PageResponse<AdminBooking> search(BookingFilter filter, PageQuery page) {
        LocalDateTime now = LocalDateTime.now(clock);
        return PageResponse.from(
                bookingRepository.findHistory(filter.status(), filter.roomId(), filter.from(), filter.to(),
                        page.newestFirst()),
                booking -> AdminBooking.from(booking, now));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AdminBooking findById(Long id) {
        return bookingRepository.findWithRoomAndUserById(id)
                .map(booking -> AdminBooking.from(booking, LocalDateTime.now(clock)))
                .orElseThrow(() -> bookingNotFound(id));
    }

    /** Pending or confirmed bookings of a room that are not finished: what an admin must know before closing it. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public long countUnfinished(Long roomId) {
        return bookingRepository.countByRoomIdAndStatusInAndEndTimeAfter(
                roomId, BookingStatus.BLOCKING, LocalDateTime.now(clock));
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
        List<TimeSlot> taken = bookingRepository.findByRoomBetween(room.getId(), BookingStatus.BLOCKING,
                        slot.startOfDay(), slot.startOfNextDay()).stream()
                .map(Booking::getSlot)
                .filter(existing -> existing.overlaps(slot))
                .sorted(Comparator.comparing(TimeSlot::start))
                .toList();
        if (!taken.isEmpty()) {
            // Only the hours: the name and the purpose belong to someone else.
            throw new ConflictException("La salle est réservée " + FrenchText.periods(taken) + ".");
        }
    }

    private void checkDailyLimit(User user, TimeSlot slot) {
        List<Booking> sameDay = bookingRepository.findByUserBetween(user.getId(), BookingStatus.BLOCKING,
                slot.startOfDay(), slot.startOfNextDay());
        Duration max = properties.studentMaxPerDay();
        Duration booked = sameDay.stream()
                .map(booking -> booking.getSlot().duration())
                .reduce(Duration.ZERO, Duration::plus);
        if (booked.plus(slot.duration()).compareTo(max) > 0) {
            throw new ConflictException(dailyLimitMessage(slot, max, booked));
        }
    }

    private static String dailyLimitMessage(TimeSlot slot, Duration max, Duration booked) {
        Duration left = max.minus(booked);
        // Less than a minute, or negative when the limit was lowered: nothing useful is left.
        String leftText = left.toMinutes() < 1
                ? "il ne vous reste plus de temps ce jour-là"
                : "il vous reste " + FrenchText.duration(left);
        return "Limite de " + FrenchText.duration(max) + " par jour dépassée : vous "
                + (booked.isZero() ? "n'avez encore rien réservé" : "avez déjà réservé " + FrenchText.duration(booked))
                + " le " + FrenchText.DAY.format(slot.start()) + ", " + leftText + ".";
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
