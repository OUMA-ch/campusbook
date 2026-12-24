package com.campusbook.room;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

@Service
public class RoomService {

    static final int MAX_NAME_LENGTH = 100;

    private final RoomRepository roomRepository;
    private final EquipmentRepository equipmentRepository;

    public RoomService(RoomRepository roomRepository, EquipmentRepository equipmentRepository) {
        this.roomRepository = roomRepository;
        this.equipmentRepository = equipmentRepository;
    }

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<RoomResponse> findAll(boolean includeInactive) {
        List<Room> rooms = includeInactive
                ? roomRepository.findAllByOrderByNameAsc()
                : roomRepository.findAllByActiveTrueOrderByNameAsc();
        return rooms.stream().map(RoomResponse::from).toList();
    }

    /** Only an admin may see an inactive room. */
    @PostAuthorize("returnObject.active() or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public RoomResponse findById(Long id) {
        return RoomResponse.from(getRoom(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public RoomResponse create(RoomRequest request) {
        String name = validName(request.name());
        int capacity = validCapacity(request.capacity());
        Set<Equipment> equipments = loadEquipments(request.equipmentIds());
        if (roomRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Room '" + name + "' already exists");
        }
        Room room = roomRepository.save(new Room(name, capacity, equipments));
        return RoomResponse.from(room);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public RoomResponse update(Long id, RoomUpdateRequest request) {
        Room room = getRoom(id);
        String name = validName(request.name());
        int capacity = validCapacity(request.capacity());
        if (request.active() == null) {
            throw new InvalidRequestException("Room active flag is required");
        }
        Set<Equipment> equipments = loadEquipments(request.equipmentIds());
        // "AndIdNot": the room may keep its own name without a conflict.
        if (roomRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Room '" + name + "' already exists");
        }
        room.update(name, capacity, equipments, request.active());
        // No save() needed: the room is managed, Hibernate flushes the changes at commit.
        return RoomResponse.from(room);
    }

    private Room getRoom(Long id) {
        return roomRepository.findWithEquipmentsById(id)
                .orElseThrow(() -> new NotFoundException("Room " + id + " not found"));
    }

    private Set<Equipment> loadEquipments(List<Long> equipmentIds) {
        if (equipmentIds == null || equipmentIds.isEmpty()) {
            return Set.of();
        }
        // Not contains(null): immutable lists (List.of) throw NullPointerException on it.
        if (equipmentIds.stream().anyMatch(Objects::isNull)) {
            throw new InvalidRequestException("Equipment ids must not be null");
        }
        Set<Long> wantedIds = new LinkedHashSet<>(equipmentIds);
        List<Equipment> found = equipmentRepository.findAllById(wantedIds);
        if (found.size() != wantedIds.size()) {
            Set<Long> foundIds = found.stream().map(Equipment::getId).collect(Collectors.toSet());
            List<Long> missing = wantedIds.stream().filter(wanted -> !foundIds.contains(wanted)).toList();
            throw new NotFoundException("Equipment not found: " + missing);
        }
        return new HashSet<>(found);
    }

    private static String validName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new InvalidRequestException("Room name is required");
        }
        String name = rawName.strip();
        if (name.length() > MAX_NAME_LENGTH) {
            throw new InvalidRequestException(
                    "Room name must be at most " + MAX_NAME_LENGTH + " characters");
        }
        return name;
    }

    private static int validCapacity(Integer capacity) {
        if (capacity == null || capacity <= 0) {
            throw new InvalidRequestException("Room capacity must be greater than 0");
        }
        return capacity;
    }
}
