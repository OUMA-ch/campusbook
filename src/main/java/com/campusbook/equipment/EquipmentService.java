package com.campusbook.equipment;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;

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
