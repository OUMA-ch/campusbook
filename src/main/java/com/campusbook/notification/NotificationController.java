package com.campusbook.notification;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.campusbook.page.PageQuery;
import com.campusbook.page.PageResponse;

/** The user always comes from the login: there is no way to ask for the notifications of another. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public PageResponse<NotificationResponse> findMine(Authentication authentication,
                                                       @RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer size) {
        return notificationService.findMine(authentication.getName(), new PageQuery(page, size));
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse countUnread(Authentication authentication) {
        return notificationService.countUnread(authentication.getName());
    }

    @PostMapping("/{id}/read")
    public NotificationResponse markAsRead(Authentication authentication, @PathVariable Long id) {
        return notificationService.markAsRead(authentication.getName(), id);
    }
}
