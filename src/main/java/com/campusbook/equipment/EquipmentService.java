package com.campusbook.equipment;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

@Service
public class EquipmentService {

    static final int MAX_NAME_LENGTH = 100;

    private final EquipmentRepository equipmentRepository;

    public EquipmentService(EquipmentRepository equipmentRepository) {
        this.equipmentRepository = equipmentRepository;
    }

    @Transactional(readOnly = true)
    public List<EquipmentResponse> findAll() {
        return equipmentRepository.findAllByOrderByNameAsc().stream()
                .map(EquipmentResponse::from)
                .toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public EquipmentResponse create(EquipmentRequest request) {
        String name = validName(request.name());
        if (equipmentRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("L'équipement « " + name + " » existe déjà.");
        }
        return EquipmentResponse.from(equipmentRepository.save(new Equipment(name)));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public EquipmentResponse findById(Long id) {
        return EquipmentResponse.from(getEquipment(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public EquipmentResponse update(Long id, EquipmentRequest request) {
        Equipment equipment = getEquipment(id);
        String name = validName(request.name());
        // "AndIdNot": changing only the case of its own name is not a conflict.
        if (equipmentRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("L'équipement « " + name + " » existe déjà.");
        }
        equipment.rename(name);
        return EquipmentResponse.from(equipment);
    }

    private Equipment getEquipment(Long id) {
        return equipmentRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Équipement " + id + " introuvable."));
    }

    private static String validName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new InvalidRequestException("Le nom de l'équipement est obligatoire.");
        }
        String name = rawName.strip();
        if (name.length() > MAX_NAME_LENGTH) {
            throw new InvalidRequestException(
                    "Le nom de l'équipement ne doit pas dépasser " + MAX_NAME_LENGTH + " caractères.");
        }
        return name;
    }
}
