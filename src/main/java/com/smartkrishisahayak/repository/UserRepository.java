package com.smartkrishisahayak.repository;

import com.smartkrishisahayak.entity.User;
import com.smartkrishisahayak.entity.enums.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findBySupabaseAuthUserId(UUID supabaseAuthUserId);
    Optional<User> findByMobileNumber(String mobileNumber);
    Optional<User> findByEmail(String email);
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsBySupabaseAuthUserId(UUID supabaseAuthUserId);
    boolean existsByMobileNumber(String mobileNumber);
    boolean existsByEmail(String email);
    List<User> findByRole(UserRole role);
}
