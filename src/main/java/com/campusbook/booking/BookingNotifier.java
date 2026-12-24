package com.campusbook.booking;

import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Component;

import com.campusbook.notification.NotificationService;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/**
 * Who is told what about a booking. A message that is too long is cut at its end, so the date and
 * the room come first, and the free text (name, reason) last.
 */
@Component
public class BookingNotifier {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationService notificationService;
    private final UserRepository userRepository;

    public BookingNotifier(NotificationService notificationService, UserRepository userRepository) {
        this.notificationService = notificationService;
        this.userRepository = userRepository;
    }

    public void requested(Booking booking) {
        String message = "Nouvelle demande : " + describe(booking) + ", par " + booking.getUser().getName();
        for (User admin : userRepository.findAllByRoleOrderById(Role.ADMIN)) {
            notificationService.send(admin, booking.getId(), message);
        }
    }

    public void approved(Booking booking) {
        tellOwner(booking, "Votre réservation est confirmée : " + describe(booking));
    }

    public void rejected(Booking booking) {
        tellOwner(booking, "Votre réservation est refusée : " + describe(booking)
                + ". Raison : " + booking.getRejectionReason());
    }

    public void cancelledByAdmin(Booking booking) {
        tellOwner(booking, "Votre réservation a été annulée par un administrateur : " + describe(booking));
    }

    private void tellOwner(Booking booking, String message) {
        notificationService.send(booking.getUser(), booking.getId(), message);
    }

    private static String describe(Booking booking) {
        TimeSlot slot = booking.getSlot();
        return DAY.format(slot.start()) + ", " + TIME.format(slot.start()) + "-" + TIME.format(slot.end())
                + ", salle « " + booking.getRoom().getName() + " »";
    }
}
