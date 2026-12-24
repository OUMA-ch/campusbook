package com.campusbook.room;

import java.util.Comparator;
import java.util.List;

import com.campusbook.equipment.EquipmentResponse;

public record RoomResponse(Long id, String name, int capacity, boolean active,
                           List<EquipmentResponse> equipments) {

    /** Must be called inside a transaction: it reads the equipments collection. */
    public static RoomResponse from(Room room) {
        List<EquipmentResponse> equipments = room.getEquipments().stream()
                .map(EquipmentResponse::from)
                .sorted(Comparator.comparing(EquipmentResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new RoomResponse(room.getId(), room.getName(), room.getCapacity(), room.isActive(),
                equipments);
    }
}
