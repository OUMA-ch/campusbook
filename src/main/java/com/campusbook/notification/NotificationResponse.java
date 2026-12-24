package com.campusbook.notification;

import java.time.LocalDateTime;

public record NotificationResponse(Long id, Long bookingId, String message, boolean read,
                                   LocalDateTime createdAt) {

    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(notification.getId(), notification.getBookingId(),
                notification.getMessage(), notification.isRead(), notification.getCreatedAt());
    }
}
