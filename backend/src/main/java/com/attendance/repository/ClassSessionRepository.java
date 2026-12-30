package com.attendance.repository;

import com.attendance.entity.ClassSession;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassSessionRepository extends JpaRepository<ClassSession, Long> {
    List<ClassSession> findByActiveTrue();
    List<ClassSession> findByTeacherId(Long teacherId);
}
