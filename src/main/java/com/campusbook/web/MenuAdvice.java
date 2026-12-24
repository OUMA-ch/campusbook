package com.campusbook.web;

import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.campusbook.notification.NotificationService;

/** Gives the number of unread notifications to the menu of every page. */
@ControllerAdvice(basePackageClasses = MenuAdvice.class)
public class MenuAdvice {

    private final NotificationService notificationService;

    public MenuAdvice(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** authentication is null on the login page. */
    @ModelAttribute
    public void addUnreadCount(Authentication authentication, Model model) {
        if (authentication != null) {
            model.addAttribute("unreadCount", notificationService.countUnread(authentication.getName()).count());
        }
    }
}
