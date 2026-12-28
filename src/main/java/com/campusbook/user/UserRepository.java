package com.campusbook.user;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u from User u order by lower(u.name), u.id")
    List<User> findAllSortedByName();

    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * Locks the row of the user until the end of the transaction, so two bookings of the same
     * student at the same moment are checked one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmailForUpdate(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(Long id);

    List<User> findAllByRoleOrderById(Role role);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByRole(Role role);

    /**
     * Locks the rows (SELECT ... FOR UPDATE) until the end of the transaction, so two admins
     * demoted at the same moment are handled one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = :role order by u.id")
    List<User> findAllByRoleForUpdate(Role role);
}
