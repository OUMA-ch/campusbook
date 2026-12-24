package com.campusbook.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;

@ExtendWith(MockitoExtension.class)
class EquipmentServiceTest {

    @Mock
    private EquipmentRepository equipmentRepository;

    @InjectMocks
    private EquipmentService equipmentService;

    @Test
    void findAllReturnsEquipmentsInRepositoryOrder() {
        when(equipmentRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(equipment(2L, "Projecteur"), equipment(1L, "Tableau")));

        List<EquipmentResponse> result = equipmentService.findAll();

        assertThat(result).extracting(EquipmentResponse::name).containsExactly("Projecteur", "Tableau");
    }

    @Test
    void createSavesTrimmedName() {
        when(equipmentRepository.existsByNameIgnoreCase("Projecteur")).thenReturn(false);
        when(equipmentRepository.save(any(Equipment.class)))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 7L));

        EquipmentResponse result = equipmentService.create(new EquipmentRequest("  Projecteur  "));

        assertThat(result).isEqualTo(new EquipmentResponse(7L, "Projecteur"));
        ArgumentCaptor<Equipment> saved = ArgumentCaptor.forClass(Equipment.class);
        verify(equipmentRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Projecteur");
    }

    @Test
    void createRejectsDuplicateNameIgnoringCase() {
        when(equipmentRepository.existsByNameIgnoreCase("projecteur")).thenReturn(true);

        assertThatThrownBy(() -> equipmentService.create(new EquipmentRequest("projecteur")))
                .isInstanceOf(ConflictException.class);
        verify(equipmentRepository, never()).save(any());
    }

    @Test
    void createRejectsBlankName() {
        assertThatThrownBy(() -> equipmentService.create(new EquipmentRequest("   ")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> equipmentService.create(new EquipmentRequest(null)))
                .isInstanceOf(InvalidRequestException.class);
        verify(equipmentRepository, never()).save(any());
    }

    @Test
    void createRejectsNameLongerThan100Characters() {
        String tooLong = "x".repeat(101);

        assertThatThrownBy(() -> equipmentService.create(new EquipmentRequest(tooLong)))
                .isInstanceOf(InvalidRequestException.class);
        verify(equipmentRepository, never()).save(any());
    }

    @Test
    void createAcceptsNameOfExactly100Characters() {
        String maxName = "x".repeat(100);
        when(equipmentRepository.save(any(Equipment.class)))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 1L));

        assertThat(equipmentService.create(new EquipmentRequest(maxName)).name()).isEqualTo(maxName);
    }

    static Equipment equipment(Long id, String name) {
        return withId(new Equipment(name), id);
    }

    private static Equipment withId(Equipment equipment, Long id) {
        ReflectionTestUtils.setField(equipment, "id", id);
        return equipment;
    }
}
