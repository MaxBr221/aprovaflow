package com.aprovaflow.user;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    @Query("SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:email)")
    Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE LOWER(u.email) = LOWER(:email)")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT u FROM User u
            WHERE (:term = ''
                   OR LOWER(u.name) LIKE LOWER(CONCAT('%', :term, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :term, '%')))
            ORDER BY u.createdAt DESC
            """)
    java.util.List<User> searchForAdmin(
            @Param("term") String term,
            org.springframework.data.domain.Pageable pageable);
}
