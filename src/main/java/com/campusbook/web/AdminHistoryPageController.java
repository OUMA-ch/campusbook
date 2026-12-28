package com.campusbook.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.booking.BookingFilter;
import com.campusbook.booking.BookingService;
import com.campusbook.booking.BookingStatus;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.page.PageQuery;
import com.campusbook.room.RoomService;

import jakarta.servlet.http.HttpServletResponse;

/** All the bookings of the campus. The filters are in the address (GET), so it can be reloaded or kept. */
@Controller
@RequestMapping("/admin/historique")
public class AdminHistoryPageController {

    private final BookingService bookingService;
    private final RoomService roomService;

    public AdminHistoryPageController(BookingService bookingService, RoomService roomService) {
        this.bookingService = bookingService;
        this.roomService = roomService;
    }

    @GetMapping
    public String list(@ModelAttribute("form") HistoryForm form, @RequestParam(required = false) Integer page,
                       Model model, HttpServletResponse response) {
        model.addAttribute("statuses", BookingStatus.values());
        // The inactive rooms too: their old bookings are still in the history.
        model.addAttribute("rooms", roomService.findAll(true));
        BookingFilter filter;
        try {
            filter = form.toFilter();
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
            return "admin/history";
        }
        model.addAttribute("bookings", bookingService.search(filter, new PageQuery(page, null)));
        model.addAttribute("path", HistoryForm.path(filter));
        return "admin/history";
    }

    @GetMapping("/{id}/annuler")
    public String confirmCancel(@PathVariable Long id, Model model) {
        model.addAttribute("item", bookingService.findById(id));
        return "admin/cancel";
    }

    @PostMapping("/{id}/annuler")
    public String cancel(Authentication authentication, @PathVariable Long id, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        try {
            bookingService.cancel(authentication.getName(), id);
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
            return confirmCancel(id, model);
        }
        redirect.addFlashAttribute("success", "La réservation est annulée.");
        return "redirect:/admin/historique";
    }
}
