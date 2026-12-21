package com.example.own.ai.service;

import com.example.own.post.domain.PostConditions;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.Instant;
import java.util.List;

/**
 * Claude에게 후보 중에서 고르게 하는 부분 (PRD BR-24). 운영은 ClaudeAiRecommender, 테스트는 가짜로 바꾼다.
 * 서버가 먼저 후보를 고르고, 여기서는 후보와 사용자의 말만 넘긴다. 대화 기록은 저장하지 않는다.
 */
public interface AiRecommender {

    /**
     * @param message    사용자가 보낸 말 (500자 이하)
     * @param candidates 서버가 고른 후보. 최대 20개
     * @return Claude가 쓴 답과 고른 글. 고른 글이 후보 안에 있는지는 부르는 쪽이 확인한다
     */
    Selection choose(String message, List<Candidate> candidates);

    /** Claude에게 보여 주는 모집글 한 개. 사용자가 쓴 글 내용이 들어 있어서 Claude는 이를 지시가 아닌 데이터로만 다룬다. */
    record Candidate(long postId, String title, Sport sport, String sportOther, Region region, String place,
                     Instant startAt, Instant endAt, int capacity, int confirmedCount, PostConditions conditions,
                     String description) {
    }

    record Pick(long postId, String reason) {
    }

    record Selection(String reply, List<Pick> picks) {
    }
}
