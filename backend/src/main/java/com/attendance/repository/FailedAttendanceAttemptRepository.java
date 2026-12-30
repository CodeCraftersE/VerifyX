package com.attendance.repository;

import com.attendance.entity.FailedAttendanceAttempt;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FailedAttendanceAttemptRepository extends JpaRepository<FailedAttendanceAttempt, Long> {
    List<FailedAttendanceAttempt> findBySessionIdOrderByAttemptedAtDesc(Long sessionId);
    List<FailedAttendanceAttempt> findByStudentIdOrderByAttemptedAtDesc(Long studentId);
}
