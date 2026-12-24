package com.campusbook.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Only shows the form: Spring Security handles POST /login and POST /logout. */
@Controller
public class LoginPageController {

    @GetMapping("/login")
    public String show(Authentication authentication) {
        return authentication == null ? "login" : "redirect:/";
    }
}
