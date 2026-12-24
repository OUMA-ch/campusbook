package com.campusbook.notification;

import java.time.LocalDateTime;

import com.campusbook.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "notifications")
public class Notification {

    static final int MAX_MESSAGE_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Only the id: "booking" depends on this package, so this package must not depend on it. */
    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(nullable = false, length = MAX_MESSAGE_LENGTH)
    private String message;

    @Column(nullable = false)
    private boolean read;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Notification() {
        // required by JPA
    }

    public Notification(User user, Long bookingId, String message, LocalDateTime createdAt) {
        this.user = user;
        this.bookingId = bookingId;
        this.message = shorten(message);
        this.createdAt = createdAt;
    }

    public void markAsRead() {
        read = true;
    }

    /** Counts characters like PostgreSQL (code points), so an emoji is never cut in two. */
    private static String shorten(String message) {
        if (message.codePointCount(0, message.length()) <= MAX_MESSAGE_LENGTH) {
            return message;
        }
        return message.substring(0, message.offsetByCodePoints(0, MAX_MESSAGE_LENGTH - 1)) + "…";
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public String getMessage() {
        return message;
    }

    public boolean isRead() {
        return read;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
