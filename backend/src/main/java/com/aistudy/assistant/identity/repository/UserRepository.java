package com.aistudy.assistant.identity.repository;

import com.aistudy.assistant.identity.dto.UserSummaryResponse;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    boolean existsByUserCodeIgnoreCase(String userCode);

    boolean existsByUserCodeIgnoreCaseAndIdNot(String userCode, Long id);

    Optional<User> findByUserCodeIgnoreCase(String userCode);

    @Query("SELECT u FROM User u WHERE LOWER(u.email) IN :emails")
    List<User> findByEmailLowerIn(@Param("emails") Collection<String> emails);

    @Query("SELECT u FROM User u WHERE u.userCode IS NOT NULL AND UPPER(u.userCode) IN :userCodes")
    List<User> findByUserCodeUpperIn(@Param("userCodes") Collection<String> userCodes);

    @Query("""
            SELECT DISTINCT u.administrativeClass
            FROM User u
            WHERE u.administrativeClass IS NOT NULL AND TRIM(u.administrativeClass) <> ''
            ORDER BY u.administrativeClass ASC
            """)
    List<String> findDistinctAdministrativeClasses();

    @Query("""
            SELECT new com.aistudy.assistant.identity.dto.UserSummaryResponse(
                u.id,
                u.email,
                u.fullName,
                u.userCode,
                u.administrativeClass,
                u.role,
                u.status,
                u.avatarUrl,
                u.mustChangePassword,
                u.version,
                u.createdAt,
                u.updatedAt
            )
            FROM User u
            WHERE (:role IS NULL OR u.role = :role)
              AND (:status IS NULL OR u.status = :status)
              AND (:administrativeClass IS NULL OR LOWER(COALESCE(u.administrativeClass, '')) = LOWER(:administrativeClass))
              AND (:keyword IS NULL OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(u.userCode, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(COALESCE(u.administrativeClass, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
            """)
    Page<UserSummaryResponse> findAllProjected(
            @Param("role") UserRole role,
            @Param("status") UserStatus status,
            @Param("administrativeClass") String administrativeClass,
            @Param("keyword") String keyword,
            Pageable pageable
    );
}
