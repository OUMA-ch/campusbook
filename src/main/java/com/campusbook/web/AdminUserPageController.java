package com.campusbook.web;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.user.Role;
import com.campusbook.user.UserRequest;
import com.campusbook.user.UserResponse;
import com.campusbook.user.UserService;
import com.campusbook.user.UserUpdateRequest;

import jakarta.servlet.http.HttpServletResponse;

/** The passwords go from the request to the service, and are never put in the model. */
@Controller
@RequestMapping("/admin/utilisateurs")
public class AdminUserPageController {

    private final UserService userService;

    public AdminUserPageController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("users", userService.findAll());
        return "admin/users";
    }

    @GetMapping("/nouveau")
    public String showCreation(Model model) {
        // The role with the fewest rights is proposed first.
        return form(null, new UserForm(null, null, Role.ETUDIANT.name()), model);
    }

    @PostMapping("/nouveau")
    public String create(@ModelAttribute("form") UserForm form, @RequestParam(required = false) String password,
                         Model model, HttpServletResponse response, RedirectAttributes redirect) {
        try {
            UserResponse created = userService.create(
                    new UserRequest(form.name(), form.email(), password, form.role()));
            redirect.addFlashAttribute("success", "Le compte de " + created.name() + " est créé.");
            return "redirect:/admin/utilisateurs";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            FormErrors.conflict(model, response, "Cet email vient d'être utilisé pour un autre compte.");
        }
        return form(null, form, model);
    }

    @GetMapping("/{id}/modifier")
    public String showUpdate(@PathVariable Long id, Model model) {
        UserResponse account = userService.findById(id);
        return form(account, new UserForm(account.name(), account.email(), account.role().name()), model);
    }

    @PostMapping("/{id}/modifier")
    public String update(@PathVariable Long id, @ModelAttribute("form") UserForm form, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        try {
            UserResponse updated = userService.update(id, new UserUpdateRequest(form.name(), form.role(), null));
            redirect.addFlashAttribute("success", "Le compte de " + updated.name() + " est modifié.");
            return "redirect:/admin/utilisateurs";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
        }
        return form(userService.findById(id), form, model);
    }

    @GetMapping("/{id}/mot-de-passe")
    public String showPassword(@PathVariable Long id, Model model) {
        model.addAttribute("account", userService.findById(id));
        return "admin/user-password";
    }

    @PostMapping("/{id}/mot-de-passe")
    public String changePassword(@PathVariable Long id, @RequestParam(required = false) String password,
                                 Model model, HttpServletResponse response, RedirectAttributes redirect) {
        try {
            UserResponse updated = userService.changePassword(id, password);
            redirect.addFlashAttribute("success", "Le mot de passe de " + updated.name() + " est changé.");
            return "redirect:/admin/utilisateurs";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
            return showPassword(id, model);
        }
    }

    /** @param account null for a new one */
    private String form(UserResponse account, UserForm form, Model model) {
        model.addAttribute("account", account);
        model.addAttribute("form", form);
        model.addAttribute("roles", Role.values());
        return "admin/user-form";
    }
}
