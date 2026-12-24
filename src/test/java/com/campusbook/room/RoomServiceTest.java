package com.campusbook.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.equipment.EquipmentResponse;
import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private EquipmentRepository equipmentRepository;

    @InjectMocks
    private RoomService roomService;

    private final Equipment projector = equipment(1L, "Projecteur");
    private final Equipment board = equipment(2L, "Tableau");

    // ---- read ----

    @Test
    void findAllReturnsOnlyActiveRoomsByDefault() {
        when(roomRepository.findAllByActiveTrueOrderByNameAsc())
                .thenReturn(List.of(room(1L, "A101", 30, Set.of(projector))));

        List<RoomResponse> result = roomService.findAll(false);

        assertThat(result).extracting(RoomResponse::name).containsExactly("A101");
        verify(roomRepository, never()).findAllByOrderByNameAsc();
    }

    @Test
    void findAllIncludesInactiveRoomsWhenAsked() {
        Room inactive = room(2L, "B202", 20, Set.of());
        inactive.update("B202", 20, Set.of(), false);
        when(roomRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(room(1L, "A101", 30, Set.of()), inactive));

        List<RoomResponse> result = roomService.findAll(true);

        assertThat(result).extracting(RoomResponse::active).containsExactly(true, false);
    }

    @Test
    void findByIdReturnsRoomWithEquipmentsSortedByName() {
        when(roomRepository.findWithEquipmentsById(1L))
                .thenReturn(Optional.of(room(1L, "A101", 30, Set.of(board, projector))));

        RoomResponse result = roomService.findById(1L);

        assertThat(result.equipments()).containsExactly(
                new EquipmentResponse(1L, "Projecteur"), new EquipmentResponse(2L, "Tableau"));
    }

    @Test
    void findByIdThrowsNotFoundForUnknownRoom() {
        when(roomRepository.findWithEquipmentsById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> roomService.findById(99L)).isInstanceOf(NotFoundException.class);
    }

    // ---- create ----

    @Test
    void createSavesRoomWithEquipments() {
        when(equipmentRepository.findAllById(Set.of(1L, 2L))).thenReturn(List.of(projector, board));
        when(roomRepository.existsByNameIgnoreCase("A101")).thenReturn(false);
        when(roomRepository.save(any(Room.class))).thenAnswer(invocation -> withId(invocation.getArgument(0), 5L));

        RoomResponse result = roomService.create(new RoomRequest(" A101 ", 30, List.of(1L, 2L, 2L)));

        assertThat(result.id()).isEqualTo(5L);
        assertThat(result.name()).isEqualTo("A101");
        assertThat(result.capacity()).isEqualTo(30);
        assertThat(result.active()).isTrue();
        assertThat(result.equipments()).extracting(EquipmentResponse::id).containsExactly(1L, 2L);
    }

    @Test
    void createWithoutEquipmentIdsGivesRoomWithoutEquipments() {
        when(roomRepository.save(any(Room.class))).thenAnswer(invocation -> withId(invocation.getArgument(0), 5L));

        RoomResponse result = roomService.create(new RoomRequest("A101", 30, null));

        assertThat(result.equipments()).isEmpty();
        verify(equipmentRepository, never()).findAllById(any());
    }

    @Test
    void createThrowsConflictForExistingName() {
        when(roomRepository.existsByNameIgnoreCase("a101")).thenReturn(true);

        assertThatThrownBy(() -> roomService.create(new RoomRequest("a101", 30, List.of())))
                .isInstanceOf(ConflictException.class);
        verify(roomRepository, never()).save(any());
    }

    @Test
    void createThrowsNotFoundForUnknownEquipment() {
        when(equipmentRepository.findAllById(Set.of(1L, 42L))).thenReturn(List.of(projector));

        assertThatThrownBy(() -> roomService.create(new RoomRequest("A101", 30, List.of(1L, 42L))))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("42");
        verify(roomRepository, never()).save(any());
    }

    @Test
    void createRejectsBlankName() {
        assertThatThrownBy(() -> roomService.create(new RoomRequest(" ", 30, List.of())))
                .isInstanceOf(InvalidRequestException.class);
        verify(roomRepository, never()).save(any());
    }

    @Test
    void createRejectsZeroNegativeOrMissingCapacity() {
        assertThatThrownBy(() -> roomService.create(new RoomRequest("A101", 0, List.of())))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> roomService.create(new RoomRequest("A101", -5, List.of())))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> roomService.create(new RoomRequest("A101", null, List.of())))
                .isInstanceOf(InvalidRequestException.class);
        verify(roomRepository, never()).save(any());
    }

    // ---- update ----

    @Test
    void updateChangesAllFields() {
        Room existing = room(1L, "A101", 30, Set.of(projector));
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(existing));
        when(equipmentRepository.findAllById(Set.of(2L))).thenReturn(List.of(board));
        when(roomRepository.existsByNameIgnoreCaseAndIdNot("A102", 1L)).thenReturn(false);

        RoomResponse result = roomService.update(1L, new RoomUpdateRequest("A102", 40, List.of(2L), false));

        assertThat(result.name()).isEqualTo("A102");
        assertThat(result.capacity()).isEqualTo(40);
        assertThat(result.active()).isFalse();
        assertThat(result.equipments()).extracting(EquipmentResponse::name).containsExactly("Tableau");
    }

    @Test
    void updateKeepingOwnNameIsNotAConflict() {
        Room existing = room(1L, "A101", 30, Set.of());
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(existing));
        when(roomRepository.existsByNameIgnoreCaseAndIdNot("A101", 1L)).thenReturn(false);

        RoomResponse result = roomService.update(1L, new RoomUpdateRequest("A101", 35, List.of(), true));

        assertThat(result.capacity()).isEqualTo(35);
        verify(roomRepository, never()).existsByNameIgnoreCase(anyString());
    }

    @Test
    void updateThrowsConflictWhenNameBelongsToAnotherRoom() {
        Room existing = room(1L, "A101", 30, Set.of());
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(existing));
        when(roomRepository.existsByNameIgnoreCaseAndIdNot("B202", 1L)).thenReturn(true);

        assertThatThrownBy(() -> roomService.update(1L, new RoomUpdateRequest("B202", 30, List.of(), true)))
                .isInstanceOf(ConflictException.class);
        assertThat(existing.getName()).isEqualTo("A101");
    }

    @Test
    void updateThrowsNotFoundForUnknownRoom() {
        when(roomRepository.findWithEquipmentsById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> roomService.update(99L, new RoomUpdateRequest("A101", 30, List.of(), true)))
                .isInstanceOf(NotFoundException.class);
        verify(roomRepository, never()).existsByNameIgnoreCaseAndIdNot(anyString(), anyLong());
    }

    @Test
    void updateThrowsNotFoundForUnknownEquipment() {
        Room existing = room(1L, "A101", 30, Set.of(projector));
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(existing));
        when(equipmentRepository.findAllById(Set.of(42L))).thenReturn(List.of());

        assertThatThrownBy(() -> roomService.update(1L, new RoomUpdateRequest("A101", 30, List.of(42L), true)))
                .isInstanceOf(NotFoundException.class);
        assertThat(existing.getEquipments()).containsExactly(projector);
    }

    @Test
    void updateRejectsMissingActiveFlag() {
        when(roomRepository.findWithEquipmentsById(1L)).thenReturn(Optional.of(room(1L, "A101", 30, Set.of())));

        assertThatThrownBy(() -> roomService.update(1L, new RoomUpdateRequest("A101", 30, List.of(), null)))
                .isInstanceOf(InvalidRequestException.class);
    }

    private static Room room(Long id, String name, int capacity, Set<Equipment> equipments) {
        return withId(new Room(name, capacity, equipments), id);
    }

    private static Equipment equipment(Long id, String name) {
        Equipment equipment = new Equipment(name);
        ReflectionTestUtils.setField(equipment, "id", id);
        return equipment;
    }

    private static Room withId(Room room, Long id) {
        ReflectionTestUtils.setField(room, "id", id);
        return room;
    }
}
