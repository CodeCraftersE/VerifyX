package com.attendance.repository;

import com.attendance.entity.BiometricUpdateRequest;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BiometricUpdateRequestRepository extends JpaRepository<BiometricUpdateRequest, Long> {
    List<BiometricUpdateRequest> findByStudentIdOrderByRequestedAtDesc(Long studentId);
    List<BiometricUpdateRequest> findAllByOrderByRequestedAtDesc();
}
