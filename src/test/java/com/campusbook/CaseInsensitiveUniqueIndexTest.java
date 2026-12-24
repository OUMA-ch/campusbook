package com.campusbook;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.equipment.Equipment;
import com.campusbook.equipment.EquipmentRepository;
import com.campusbook.room.Room;
import com.campusbook.room.RoomRepository;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

/** Checks the indexes of V3 in the real database. Each test is rolled back: nothing is kept. */
@SpringBootTest
@Transactional
class CaseInsensitiveUniqueIndexTest {

    @Autowired
    private EquipmentRepository equipmentRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void equipmentNameIsUniqueIgnoringCase() {
        equipmentRepository.saveAndFlush(new Equipment("TEST index"));

        assertThatThrownBy(() -> equipmentRepository.saveAndFlush(new Equipment("test INDEX")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("equipments_name_lower_key");
    }

    @Test
    void roomNameIsUniqueIgnoringCase() {
        roomRepository.saveAndFlush(new Room("TEST index", 10, Set.of()));

        assertThatThrownBy(() -> roomRepository.saveAndFlush(new Room("test INDEX", 10, Set.of())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("rooms_name_lower_key");
    }

    @Test
    void userEmailIsUniqueIgnoringCase() {
        userRepository.saveAndFlush(new User("TEST a", "test-index@campus.test", "not-a-hash", Role.PROF));

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User("TEST b", "TEST-INDEX@campus.test", "not-a-hash", Role.PROF)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_email_lower_key");
    }
}
