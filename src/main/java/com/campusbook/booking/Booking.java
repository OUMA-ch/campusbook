package com.campusbook.booking;

import java.time.LocalDateTime;
import java.util.Locale;

import com.campusbook.error.ConflictException;
import com.campusbook.room.Room;
import com.campusbook.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * The status changes only through approve, reject and cancel: every transition rule is here.
 * The caller must hold the lock of the row (BookingRepository.findByIdForUpdate).
 */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(nullable = false, length = 255)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status;

    /** The admin who approved or rejected. Empty for a booking confirmed without validation. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Booking() {
        // required by JPA
    }

    public Booking(Room room, User user, TimeSlot slot, String purpose, BookingStatus status,
                   LocalDateTime createdAt) {
        this.room = room;
        this.user = user;
        this.startTime = slot.start();
        this.endTime = slot.end();
        this.purpose = purpose;
        this.status = status;
        this.createdAt = createdAt;
    }

    /** EN_ATTENTE -> CONFIRMEE, before the start. */
    public void approve(User admin, LocalDateTime now) {
        requirePending();
        if (!isApprovable(now)) {
            throw new ConflictException("Cette réservation a déjà commencé.");
        }
        status = BookingStatus.CONFIRMEE;
        decidedBy = admin;
    }

    /** EN_ATTENTE -> REFUSEE, at any time: an old request can still be closed. */
    public void reject(User admin, String reason) {
        requirePending();
        status = BookingStatus.REFUSEE;
        decidedBy = admin;
        rejectionReason = reason;
    }

    /** EN_ATTENTE or CONFIRMEE -> ANNULEE, before the start for the owner, before the end for an admin. */
    public void cancel(boolean byAdmin, LocalDateTime now) {
        if (status != BookingStatus.EN_ATTENTE && status != BookingStatus.CONFIRMEE) {
            throw new ConflictException("Cette réservation est déjà " + status.label().toLowerCase(Locale.FRENCH) + ".");
        }
        if (!isCancellable(byAdmin, now)) {
            throw new ConflictException("Cette réservation " + (byAdmin ? "est déjà terminée." : "a déjà commencé."));
        }
        status = BookingStatus.ANNULEE;
    }

    /** Same rule as cancel: the pages use it to show the button only when it would work. */
    public boolean isCancellable(boolean byAdmin, LocalDateTime now) {
        return BookingStatus.BLOCKING.contains(status) && now.isBefore(byAdmin ? endTime : startTime);
    }

    /** Same rule as approve: a pending request that has started can only be rejected. */
    public boolean isApprovable(LocalDateTime now) {
        return status == BookingStatus.EN_ATTENTE && now.isBefore(startTime);
    }

    private void requirePending() {
        if (status != BookingStatus.EN_ATTENTE) {
            throw new ConflictException("Cette réservation n'est plus en attente : elle est "
                    + status.label().toLowerCase(Locale.FRENCH) + ".");
        }
    }

    public Long getId() {
        return id;
    }

    public Room getRoom() {
        return room;
    }

    public User getUser() {
        return user;
    }

    public TimeSlot getSlot() {
        return new TimeSlot(startTime, endTime);
    }

    public String getPurpose() {
        return purpose;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public User getDecidedBy() {
        return decidedBy;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
