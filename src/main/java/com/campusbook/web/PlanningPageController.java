package com.campusbook.web;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.campusbook.booking.BookingService;
import com.campusbook.booking.PlanningService;

@Controller
public class PlanningPageController {

    private final PlanningService planningService;
    private final BookingService bookingService;

    public PlanningPageController(PlanningService planningService, BookingService bookingService) {
        this.planningService = planningService;
        this.bookingService = bookingService;
    }

    @GetMapping("/")
    public String show(Authentication authentication, Model model,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        model.addAttribute("planning", planningService.findByDate(authentication.getName(), date));
        model.addAttribute("rules", bookingService.rulesFor(authentication.getName()));
        return "planning";
    }
}
