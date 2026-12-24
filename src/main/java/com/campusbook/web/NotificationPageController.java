package com.campusbook.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.notification.NotificationService;
import com.campusbook.page.PageQuery;

@Controller
public class NotificationPageController {

    private final NotificationService notificationService;

    public NotificationPageController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/notifications")
    public String showMine(Authentication authentication, Model model,
                           @RequestParam(required = false) Integer page) {
        model.addAttribute("notifications",
                notificationService.findMine(authentication.getName(), new PageQuery(page, null)));
        return "notifications";
    }

    /** @param page to come back to the same page of the list */
    @PostMapping("/notifications/{id}/lue")
    public String markAsRead(Authentication authentication, @PathVariable Long id,
                             @RequestParam(defaultValue = "0") int page, RedirectAttributes redirect) {
        notificationService.markAsRead(authentication.getName(), id);
        if (page > 0) {
            redirect.addAttribute("page", page);
        }
        return "redirect:/notifications";
    }
}
