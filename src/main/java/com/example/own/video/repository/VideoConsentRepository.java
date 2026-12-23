package com.example.own.video.repository;

import com.example.own.video.domain.VideoConsent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VideoConsentRepository extends JpaRepository<VideoConsent, Long> {
}
