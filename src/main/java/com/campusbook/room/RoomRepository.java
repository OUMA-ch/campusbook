package com.campusbook.room;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

/**
 * {@code @EntityGraph} loads the equipments in the same SQL query (LEFT JOIN),
 * so listing N rooms costs 1 query instead of 1 + N.
 */
public interface RoomRepository extends JpaRepository<Room, Long> {

    @EntityGraph(attributePaths = "equipments")
    List<Room> findAllByActiveTrueOrderByNameAsc();

    @EntityGraph(attributePaths = "equipments")
    List<Room> findAllByOrderByNameAsc();

    @EntityGraph(attributePaths = "equipments")
    Optional<Room> findWithEquipmentsById(Long id);

    /**
     * Locks the row of the room until the end of the transaction: two bookings of the same room
     * at the same moment are checked one after the other, and the room cannot be deactivated meanwhile.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
