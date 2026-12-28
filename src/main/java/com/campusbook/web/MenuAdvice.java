package com.campusbook.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.campusbook.booking.BookingService;
import com.campusbook.error.ErrorPageController;
import com.campusbook.notification.NotificationService;
import com.campusbook.user.UserService;

/** What the header of every page needs, the error pages included. */
@ControllerAdvice(basePackageClasses = MenuAdvice.class, assignableTypes = ErrorPageController.class)
public class MenuAdvice {

    private static final Logger log = LoggerFactory.getLogger(MenuAdvice.class);

    private final NotificationService notificationService;
    private final UserService userService;
    private final BookingService bookingService;

    public MenuAdvice(NotificationService notificationService, UserService userService,
                      BookingService bookingService) {
        this.notificationService = notificationService;
        this.userService = userService;
        this.bookingService = bookingService;
    }

    /** authentication is null on the login page. */
    @ModelAttribute
    public void addHeader(Authentication authentication, Model model) {
        if (authentication == null) {
            return;
        }
        try {
            model.addAttribute("currentUser", userService.findByEmail(authentication.getName()));
            model.addAttribute("unreadCount", notificationService.countUnread(authentication.getName()).count());
            if (AuthorityUtils.authorityListToSet(authentication.getAuthorities()).contains("ROLE_ADMIN")) {
                model.addAttribute("pendingCount", bookingService.countPending());
            }
        } catch (DataAccessException | TransactionException ex) {
            // The error page must still work when the database does not answer: the header shows less.
            log.warn("Header without its data: {}", ex.getClass().getSimpleName());
        }
    }
}
