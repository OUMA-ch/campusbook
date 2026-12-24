package com.campusbook.booking;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.campusbook.room.RoomResponse;

@RestController
public class AvailabilityController {

    private final AvailabilityService availabilityService;

    public AvailabilityController(AvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    /** start and end are "not required" here so the service gives the same 400 as the booking. */
    @GetMapping("/api/rooms/available")
    public List<RoomResponse> findAvailable(
            Authentication authentication,
            @RequestParam(required = false) @DateTimeFormat(pattern = BookingRequest.TIME_PATTERN) LocalDateTime start,
            @RequestParam(required = false) @DateTimeFormat(pattern = BookingRequest.TIME_PATTERN) LocalDateTime end,
            @RequestParam(required = false) Integer minCapacity,
            @RequestParam(required = false) List<Long> equipmentIds) {
        return availabilityService.findAvailable(authentication.getName(), start, end, minCapacity, equipmentIds);
    }
}
