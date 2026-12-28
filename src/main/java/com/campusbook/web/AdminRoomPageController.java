package com.campusbook.web;

import java.util.function.Supplier;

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

import com.campusbook.booking.BookingService;
import com.campusbook.equipment.EquipmentService;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.room.RoomResponse;
import com.campusbook.room.RoomService;

import jakarta.servlet.http.HttpServletResponse;

/** A room is never deleted: it is deactivated, and its bookings stay valid. */
@Controller
@RequestMapping("/admin/salles")
public class AdminRoomPageController {

    private final RoomService roomService;
    private final EquipmentService equipmentService;
    private final BookingService bookingService;

    public AdminRoomPageController(RoomService roomService, EquipmentService equipmentService,
                                   BookingService bookingService) {
        this.roomService = roomService;
        this.equipmentService = equipmentService;
        this.bookingService = bookingService;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("rooms", roomService.findAll(true));
        return "admin/rooms";
    }

    @GetMapping("/nouvelle")
    public String showCreation(Model model) {
        return form(null, new RoomForm(null, null, null), model);
    }

    @PostMapping("/nouvelle")
    public String create(@ModelAttribute("form") RoomForm form, Model model, HttpServletResponse response,
                         RedirectAttributes redirect) {
        return save(null, form, () -> roomService.create(form.toRequest()), "ajoutée", model, response, redirect);
    }

    @GetMapping("/{id}/modifier")
    public String showUpdate(@PathVariable Long id, Model model) {
        return form(id, RoomForm.from(roomService.findById(id)), model);
    }

    @PostMapping("/{id}/modifier")
    public String update(@PathVariable Long id, @ModelAttribute("form") RoomForm form, Model model,
                         HttpServletResponse response, RedirectAttributes redirect) {
        return save(id, form, () -> roomService.updateDetails(id, form.toRequest()), "modifiée",
                model, response, redirect);
    }

    /** The bookings stay valid, so the admin must know how many there are. */
    @GetMapping("/{id}/desactiver")
    public String confirmDeactivation(@PathVariable Long id, Model model) {
        model.addAttribute("room", roomService.findById(id));
        model.addAttribute("bookingCount", bookingService.countUnfinished(id));
        return "admin/room-deactivate";
    }

    /** @param confirmed the admin has seen the number of bookings */
    @PostMapping("/{id}/desactiver")
    public String deactivate(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                             Model model, HttpServletResponse response, RedirectAttributes redirect) {
        if (!confirmed && bookingService.countUnfinished(id) > 0) {
            return "redirect:/admin/salles/" + id + "/desactiver";
        }
        return changeActive(id, false, model, response, redirect);
    }

    @PostMapping("/{id}/reactiver")
    public String reactivate(@PathVariable Long id, Model model, HttpServletResponse response,
                             RedirectAttributes redirect) {
        return changeActive(id, true, model, response, redirect);
    }

    private String changeActive(Long id, boolean active, Model model, HttpServletResponse response,
                                RedirectAttributes redirect) {
        try {
            RoomResponse room = roomService.changeActive(id, active);
            redirect.addFlashAttribute("success", "La salle « " + room.name() + " » est "
                    + (active ? "réactivée." : "désactivée."));
            return "redirect:/admin/salles";
        } catch (ConflictException ex) {
            // Another admin was faster: the list shows the current state.
            FormErrors.conflict(model, response, ex.getMessage());
            return list(model);
        }
    }

    private String save(Long id, RoomForm form, Supplier<RoomResponse> action, String done, Model model,
                        HttpServletResponse response, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("success", "La salle « " + action.get().name() + " » est " + done + ".");
            return "redirect:/admin/salles";
        } catch (InvalidRequestException ex) {
            FormErrors.invalid(model, response, ex.getMessage());
        } catch (ConflictException ex) {
            FormErrors.conflict(model, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            FormErrors.conflict(model, response, FormErrors.NAME_JUST_TAKEN);
        }
        return form(id, form, model);
    }

    /** @param id null for a new room */
    private String form(Long id, RoomForm form, Model model) {
        model.addAttribute("roomId", id);
        model.addAttribute("form", form);
        model.addAttribute("equipments", equipmentService.findAll());
        return "admin/room-form";
    }
}
