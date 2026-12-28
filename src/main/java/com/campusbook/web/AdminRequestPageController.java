package com.campusbook.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.booking.BookingService;
import com.campusbook.booking.RejectionRequest;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.page.PageQuery;

import jakarta.servlet.http.HttpServletResponse;

/** The requests waiting for a decision. */
@Controller
@RequestMapping("/admin")
public class AdminRequestPageController {

    private final BookingService bookingService;

    public AdminRequestPageController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping
    public String home() {
        return "redirect:/admin/demandes";
    }

    @GetMapping("/demandes")
    public String list(Model model, @RequestParam(required = false) Integer page) {
        model.addAttribute("requests", bookingService.findPending(new PageQuery(page, null)));
        return "admin/requests";
    }

    @PostMapping("/demandes/{id}/accepter")
    public String approve(Authentication authentication, @PathVariable Long id, Model model,
                          HttpServletResponse response, RedirectAttributes redirect) {
        try {
            bookingService.approve(authentication.getName(), id);
        } catch (ConflictException ex) {
            // Another admin was faster, or the slot has started: show the request as it is now.
            FormErrors.conflict(model, response, ex.getMessage());
            return requestPage(id, null, model);
        }
        redirect.addFlashAttribute("success", "La demande est acceptée. Le demandeur est prévenu.");
        return "redirect:/admin/demandes";
    }

    @GetMapping("/demandes/{id}/refuser")
    public String showRejection(@PathVariable Long id, Model model) {
        return requestPage(id, null, model);
    }

    @PostMapping("/demandes/{id}/refuser")
    public String reject(Authentication authentication, @PathVariable Long id,
                         @RequestParam(required = false) String reason, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        try {
            bookingService.reject(authentication.getName(), id, new RejectionRequest(reason));
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
            return requestPage(id, reason, model);
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
            return requestPage(id, reason, model);
        }
        redirect.addFlashAttribute("success", "La demande est refusée. Le demandeur est prévenu.");
        return "redirect:/admin/demandes";
    }

    private String requestPage(Long id, String reason, Model model) {
        model.addAttribute("item", bookingService.findById(id));
        model.addAttribute("reason", reason);
        return "admin/request";
    }
}
