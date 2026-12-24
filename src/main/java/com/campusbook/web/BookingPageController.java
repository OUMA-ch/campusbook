package com.campusbook.web;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.booking.BookingRequest;
import com.campusbook.booking.BookingResponse;
import com.campusbook.booking.BookingService;
import com.campusbook.booking.BookingStatus;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.page.PageQuery;
import com.campusbook.room.RoomService;

import jakarta.servlet.http.HttpServletResponse;

/** Booking a room, then following and cancelling my bookings. */
@Controller
public class BookingPageController {

    private final BookingService bookingService;
    private final RoomService roomService;

    public BookingPageController(BookingService bookingService, RoomService roomService) {
        this.bookingService = bookingService;
        this.roomService = roomService;
    }

    @GetMapping("/reserver")
    public String showForm(Authentication authentication, @ModelAttribute("form") BookingForm form, Model model) {
        if (form.roomId() == null) {
            return "redirect:/salles";
        }
        return bookingForm(authentication, form, model);
    }

    @PostMapping("/reserver")
    public String create(Authentication authentication, @ModelAttribute("form") BookingForm form, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        if (form.roomId() == null) {
            return "redirect:/salles";
        }
        try {
            BookingResponse created = bookingService.create(authentication.getName(), new BookingRequest(
                    form.roomId(), FormValues.dateTime(form.date(), form.start()),
                    FormValues.dateTime(form.date(), form.end()), form.purpose()));
            redirect.addFlashAttribute("success", created.status() == BookingStatus.EN_ATTENTE
                    ? "Votre demande est envoyée. Un administrateur doit la valider."
                    : "Votre réservation est confirmée.");
            return "redirect:/mes-reservations";
        } catch (InvalidRequestException ex) {
            model.addAttribute("error", ex.getMessage());
            response.setStatus(HttpStatus.BAD_REQUEST.value());
        } catch (ConflictException ex) {
            conflict(model, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            // Two requests at the same moment: the constraint bookings_no_overlap refused this one.
            conflict(model, response, "Ce créneau vient d'être réservé par quelqu'un d'autre.");
        }
        return bookingForm(authentication, form, model);
    }

    @GetMapping("/mes-reservations")
    public String showMine(Authentication authentication, Model model,
                           @RequestParam(required = false) Integer page) {
        model.addAttribute("bookings",
                bookingService.findMineWithRights(authentication.getName(), new PageQuery(page, null)));
        return "my-bookings";
    }

    /** The confirmation is a real page, so it also works without JavaScript. */
    @GetMapping("/mes-reservations/{id}/annuler")
    public String confirmCancel(Authentication authentication, @PathVariable Long id, Model model) {
        model.addAttribute("mine", bookingService.findMineById(authentication.getName(), id));
        return "cancel-booking";
    }

    @PostMapping("/mes-reservations/{id}/annuler")
    public String cancel(Authentication authentication, @PathVariable Long id, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        try {
            bookingService.cancel(authentication.getName(), id);
        } catch (ConflictException ex) {
            conflict(model, response, ex.getMessage());
            return confirmCancel(authentication, id, model);
        }
        redirect.addFlashAttribute("success", "Votre réservation est annulée. La salle est de nouveau libre.");
        return "redirect:/mes-reservations";
    }

    private String bookingForm(Authentication authentication, BookingForm form, Model model) {
        model.addAttribute("room", roomService.findById(form.roomId()));
        model.addAttribute("rules", bookingService.rulesFor(authentication.getName()));
        try {
            model.addAttribute("chosenStart", FormValues.dateTime(form.date(), form.start()));
            model.addAttribute("chosenEnd", FormValues.dateTime(form.date(), form.end()));
        } catch (InvalidRequestException ex) {
            // The summary is just not shown: the fields keep the wrong value, to be corrected.
        }
        return "book";
    }

    private static void conflict(Model model, HttpServletResponse response, String message) {
        model.addAttribute("error", message);
        model.addAttribute("conflict", true);
        response.setStatus(HttpStatus.CONFLICT.value());
    }
}
