package com.campusbook.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.campusbook.booking.AvailabilityService;
import com.campusbook.booking.BookingRules;
import com.campusbook.booking.BookingService;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.error.InvalidRequestException;

import jakarta.servlet.http.HttpServletResponse;

/** The search is a GET: it changes nothing, and its address can be reloaded or kept. */
@Controller
public class SearchPageController {

    private final AvailabilityService availabilityService;
    private final EquipmentService equipmentService;
    private final BookingService bookingService;

    public SearchPageController(AvailabilityService availabilityService, EquipmentService equipmentService,
                                BookingService bookingService) {
        this.availabilityService = availabilityService;
        this.equipmentService = equipmentService;
        this.bookingService = bookingService;
    }

    @GetMapping("/salles")
    public String search(Authentication authentication, @ModelAttribute("form") SearchForm form, Model model,
                         HttpServletResponse response) {
        BookingRules rules = bookingService.rulesFor(authentication.getName());
        model.addAttribute("rules", rules);
        model.addAttribute("equipments", equipmentService.findAll());
        if (form.date() == null && form.start() == null && form.end() == null) {
            // First visit: an empty form is not an error.
            model.addAttribute("form", new SearchForm(rules.today().toString(), null, null, form.capacity(),
                    form.equipmentIds()));
            return "search";
        }
        try {
            model.addAttribute("rooms", availabilityService.findAvailable(authentication.getName(),
                    FormValues.dateTime(form.date(), form.start()), FormValues.dateTime(form.date(), form.end()),
                    FormValues.number("La capacité", form.capacity()), form.equipmentIds()));
        } catch (InvalidRequestException ex) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            model.addAttribute("error", ex.getMessage());
        }
        return "search";
    }
}
