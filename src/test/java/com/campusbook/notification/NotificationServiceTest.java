package com.campusbook.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.error.NotFoundException;
import com.campusbook.page.PageQuery;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 3, 4, 9, 0);

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    private NotificationService service;
    private final User me = new User("Me", "me@campus.test", "not-a-hash", Role.PROF);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(me, "id", 5L);
        service = new NotificationService(notificationRepository, userRepository,
                Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
    }

    @Test
    void notificationIsUnreadAndUsesTheClock() {
        Notification saved = send("Hello");

        assertThat(saved.getUser()).isSameAs(me);
        assertThat(saved.getBookingId()).isEqualTo(7L);
        assertThat(saved.getMessage()).isEqualTo("Hello");
        assertThat(saved.isRead()).isFalse();
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void messageOf255CharactersIsKept() {
        assertThat(send("x".repeat(255)).getMessage()).isEqualTo("x".repeat(255));
    }

    @Test
    void longerMessageIsCutWithoutBreakingAnEmoji() {
        assertThat(send("x".repeat(256)).getMessage()).isEqualTo("x".repeat(254) + "…");
        assertThat(send("😀".repeat(256)).getMessage()).isEqualTo("😀".repeat(254) + "…");
    }

    @Test
    void onlyMyNotificationsAreRead() {
        login();
        when(notificationRepository.findByUserId(eq(5L), any()))
                .thenReturn(new PageImpl<>(List.of(new Notification(me, 7L, "Hello", NOW))));
        when(notificationRepository.countByUserIdAndReadFalse(5L)).thenReturn(3L);

        assertThat(service.findMine("me@campus.test", new PageQuery(null, null)).content())
                .extracting(NotificationResponse::message).containsExactly("Hello");
        assertThat(service.countUnread("me@campus.test").count()).isEqualTo(3);
    }

    @Test
    void readingTwiceIsAccepted() {
        login();
        when(notificationRepository.findByIdAndUserId(1L, 5L))
                .thenReturn(Optional.of(new Notification(me, 7L, "Hello", NOW)));

        assertThat(service.markAsRead("me@campus.test", 1L).read()).isTrue();
        assertThat(service.markAsRead("me@campus.test", 1L).read()).isTrue();
    }

    @Test
    void notificationOfSomeoneElseIsNotFound() {
        login();

        assertThatThrownBy(() -> service.markAsRead("me@campus.test", 2L)).isInstanceOf(NotFoundException.class);
        verify(notificationRepository).findByIdAndUserId(2L, 5L);
    }

    private void login() {
        when(userRepository.findByEmailIgnoreCase("me@campus.test")).thenReturn(Optional.of(me));
    }

    private Notification send(String message) {
        service.send(me, 7L, message);
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, atLeastOnce()).save(saved.capture());
        return saved.getValue();
    }
}
