package com.campusbook.web;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.campusbook.equipment.EquipmentRequest;
import com.campusbook.equipment.EquipmentResponse;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;

import jakarta.servlet.http.HttpServletResponse;

/** An equipment is added or renamed, never deleted: rooms may use it. */
@Controller
@RequestMapping("/admin/equipements")
public class AdminEquipmentPageController {

    private final EquipmentService equipmentService;

    public AdminEquipmentPageController(EquipmentService equipmentService) {
        this.equipmentService = equipmentService;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("equipments", equipmentService.findAll());
        return "admin/equipments";
    }

    @PostMapping
    public String create(@RequestParam(required = false) String name, Model model, HttpServletResponse response,
                         RedirectAttributes redirect) {
        try {
            EquipmentResponse created = equipmentService.create(new EquipmentRequest(name));
            redirect.addFlashAttribute("success", "L'équipement « " + created.name() + " » est ajouté.");
            return "redirect:/admin/equipements";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            FormErrors.conflict(model, response, FormErrors.NAME_JUST_TAKEN);
        }
        model.addAttribute("name", name);
        return list(model);
    }

    @GetMapping("/{id}/renommer")
    public String showRename(@PathVariable Long id, Model model) {
        EquipmentResponse equipment = equipmentService.findById(id);
        model.addAttribute("equipment", equipment);
        model.addAttribute("name", equipment.name());
        return "admin/equipment-rename";
    }

    @PostMapping("/{id}/renommer")
    public String rename(@PathVariable Long id, @RequestParam(required = false) String name, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        try {
            EquipmentResponse renamed = equipmentService.update(id, new EquipmentRequest(name));
            redirect.addFlashAttribute("success", "L'équipement s'appelle maintenant « " + renamed.name() + " ».");
            return "redirect:/admin/equipements";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            FormErrors.conflict(model, response, FormErrors.NAME_JUST_TAKEN);
        }
        model.addAttribute("equipment", equipmentService.findById(id));
        model.addAttribute("name", name);
        return "admin/equipment-rename";
    }
}
