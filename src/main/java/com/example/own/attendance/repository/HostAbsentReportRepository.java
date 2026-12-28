package com.example.own.attendance.repository;

import com.example.own.attendance.domain.HostAbsentReport;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HostAbsentReportRepository extends JpaRepository<HostAbsentReport, Long> {

    List<HostAbsentReport> findByPostId(long postId);

    @Modifying
    @Query("delete from HostAbsentReport r where r.postId = :postId")
    void deleteByPostId(@Param("postId") long postId);
}
