package com.campusbook.booking;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.campusbook.room.Room;

import jakarta.persistence.LockModeType;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    /**
     * Locks the row of the booking until the end of the transaction: of two simultaneous actions,
     * the second one waits, then sees the new status. No join here, it would lock the other tables.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(Long id);

    /** Reads the status without waiting for the lock. */
    @Query("select b.status from Booking b where b.id = :id")
    Optional<BookingStatus> findStatusById(Long id);

    @EntityGraph(attributePaths = "room")
    Page<Booking> findByUserId(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "room")
    Optional<Booking> findByIdAndUserId(Long id, Long userId);

    @EntityGraph(attributePaths = {"room", "user"})
    Page<Booking> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"room", "user"})
    Page<Booking> findAllByStatus(BookingStatus status, Pageable pageable);

    /**
     * For the filters of the history: a null parameter means "all". The casts give PostgreSQL the
     * type of a null date, which it cannot guess.
     */
    @EntityGraph(attributePaths = {"room", "user"})
    @Query("""
            select b from Booking b
            where (:status is null or b.status = :status)
              and (:roomId is null or b.room.id = :roomId)
              and (cast(:from as LocalDateTime) is null or b.endTime > :from)
              and (cast(:to as LocalDateTime) is null or b.startTime < :to)
            """)
    Page<Booking> findHistory(BookingStatus status, Long roomId, LocalDateTime from, LocalDateTime to,
                              Pageable pageable);

    /**
     * The requests to decide: the nearest slot first. Those that have already started can only be
     * rejected, so they come last and never hide an urgent one.
     */
    @EntityGraph(attributePaths = {"room", "user"})
    @Query("""
            select b from Booking b where b.status = :status
            order by case when b.startTime > :now then 0 else 1 end, b.startTime, b.id
            """)
    Page<Booking> findNearestFirst(BookingStatus status, LocalDateTime now, Pageable pageable);

    @EntityGraph(attributePaths = {"room", "user"})
    Optional<Booking> findWithRoomAndUserById(Long id);

    long countByStatus(BookingStatus status);

    /** The bookings of a room that are not finished yet. */
    long countByRoomIdAndStatusInAndEndTimeAfter(Long roomId, Collection<BookingStatus> statuses, LocalDateTime now);

    @Query("""
            select b from Booking b
            where b.room.id = :roomId and b.status in :statuses
              and b.startTime < :to and b.endTime > :from
            """)
    List<Booking> findByRoomBetween(Long roomId, Collection<BookingStatus> statuses,
                                    LocalDateTime from, LocalDateTime to);

    /** For the planning. Only the ids of the room and the user are read, so there is no join to load. */
    @Query("""
            select b from Booking b
            where b.room.active = true and b.status in :statuses
              and b.startTime < :to and b.endTime > :from
            order by b.startTime, b.id
            """)
    List<Booking> findInActiveRoomsBetween(Collection<BookingStatus> statuses,
                                           LocalDateTime from, LocalDateTime to);

    /** All rooms together: the daily limit is per student, not per room. */
    @Query("""
            select b from Booking b
            where b.user.id = :userId and b.status in :statuses
              and b.startTime < :to and b.endTime > :from
            """)
    List<Booking> findByUserBetween(Long userId, Collection<BookingStatus> statuses,
                                    LocalDateTime from, LocalDateTime to);

    /**
     * Active rooms that are free during the whole slot. "join fetch" loads the equipments in the
     * same SQL query (no N+1). A room has all the wanted equipments when the number found among
     * them equals equipmentCount, so equipmentIds must not contain duplicates.
     */
    @Query("""
            select r from Room r left join fetch r.equipments
            where r.active = true and r.capacity >= :minCapacity
              and not exists (
                  select b.id from Booking b
                  where b.room = r and b.status in :statuses
                    and b.startTime < :end and b.endTime > :start)
              and (select count(e) from Room r2 join r2.equipments e
                   where r2 = r and e.id in :equipmentIds) = :equipmentCount
            order by lower(r.name), r.id
            """)
    List<Room> findAvailableRooms(LocalDateTime start, LocalDateTime end, int minCapacity,
                                  Collection<Long> equipmentIds, long equipmentCount,
                                  Collection<BookingStatus> statuses);
}
