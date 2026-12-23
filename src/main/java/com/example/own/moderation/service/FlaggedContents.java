package com.example.own.moderation.service;

import com.example.own.moderation.domain.FlaggedContent;
import com.example.own.moderation.dto.FlaggedContentResponse;
import com.example.own.moderation.repository.FlaggedContentRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/** 걸린 글 원문 읽기. 볼 수 있는 사람인지는 부르는 쪽이 먼저 확인한다 (PRD v2 BR-85). */
@Component
class FlaggedContents {

    private final FlaggedContentRepository contents;

    FlaggedContents(FlaggedContentRepository contents) {
        this.contents = contents;
    }

    /** 걸린 지 30일이 지났으면 빈 목록 */
    List<FlaggedContentResponse> of(long strikeId, Instant now) {
        return contents.findByStrikeIdAndFlaggedAtAfterOrderById(strikeId, now.minus(FlaggedContent.KEEP_FOR)).stream()
                .map(FlaggedContentResponse::of)
                .toList();
    }
}
