package com.example.own.attendance.repository;

import com.example.own.attendance.domain.Attendance;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    List<Attendance> findByPostId(long postId);
}
