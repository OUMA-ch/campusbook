package com.campusbook.web;

import java.util.List;

import com.campusbook.equipment.EquipmentResponse;
import com.campusbook.room.RoomRequest;
import com.campusbook.room.RoomResponse;

/** The fields of a room, as typed. */
public record RoomForm(String name, String capacity, List<Long> equipmentIds) {

    public RoomForm {
        equipmentIds = equipmentIds == null ? List.of() : equipmentIds;
    }

    static RoomForm from(RoomResponse room) {
        return new RoomForm(room.name(), String.valueOf(room.capacity()),
                room.equipments().stream().map(EquipmentResponse::id).toList());
    }

    RoomRequest toRequest() {
        return new RoomRequest(name, FormValues.number("La capacité", capacity), equipmentIds);
    }
}
