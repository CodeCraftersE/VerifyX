package com.attendance.repository;

import com.attendance.entity.Role;
import com.attendance.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    Optional<User> findByRegisteredDeviceId(String registeredDeviceId);
    boolean existsByEmail(String email);
    boolean existsByRole(Role role);
}
