package com.campusbook.room;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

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

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
