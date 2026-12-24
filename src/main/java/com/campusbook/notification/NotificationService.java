package com.campusbook.notification;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.NotFoundException;
import com.campusbook.page.PageQuery;
import com.campusbook.page.PageResponse;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository,
                               Clock clock) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /**
     * MANDATORY: refuses to run without the transaction of the action. The action and its
     * notification are saved together, or not at all.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void send(User recipient, Long bookingId, String message) {
        notificationRepository.save(new Notification(recipient, bookingId, message, LocalDateTime.now(clock)));
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> findMine(String email, PageQuery page) {
        return PageResponse.from(
                notificationRepository.findByUserId(userId(email), page.newestFirst()),
                NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse countUnread(String email) {
        return new UnreadCountResponse(notificationRepository.countByUserIdAndReadFalse(userId(email)));
    }

    /** Can be repeated. The notification of someone else is "not found", like one that does not exist. */
    @Transactional
    public NotificationResponse markAsRead(String email, Long id) {
        Notification notification = notificationRepository.findByIdAndUserId(id, userId(email))
                .orElseThrow(() -> new NotFoundException("Notification " + id + " introuvable."));
        notification.markAsRead();
        return NotificationResponse.from(notification);
    }

    private Long userId(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(User::getId)
                .orElseThrow(() -> new NotFoundException("Utilisateur introuvable."));
    }
}
