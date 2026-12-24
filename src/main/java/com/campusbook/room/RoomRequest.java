package com.campusbook.room;

import java.util.List;

/** Body of POST /api/rooms. */
public record RoomRequest(String name, Integer capacity, List<Long> equipmentIds) {
}
