package com.campusbook.room;

import java.util.List;

/** Body of PUT /api/rooms/{id}. */
public record RoomUpdateRequest(String name, Integer capacity, List<Long> equipmentIds, Boolean active) {
}
