package com.example.own.mypage.service;

import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.mypage.domain.Activity;
import com.example.own.mypage.dto.ActivityResponse;
import com.example.own.mypage.repository.ActivityRepository;
import com.example.own.post.domain.Post;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 활동 내역 (FR-MY-03). 로그인한 본인 것만, 최신순으로 준다. */
@Service
public class ActivityService {

    private final ActivityRepository activities;

    ActivityService(ActivityRepository activities) {
        this.activities = activities;
    }

    /**
     * @param userId 인증 토큰에서 꺼낸 사용자 ID
     * @throws com.example.own.global.error.BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때
     */
    @Transactional(readOnly = true)
    public CursorResponse<ActivityResponse> myActivities(long userId, String cursor, int size) {
        Long beforeId = IdCursor.decode(cursor);
        // 한 개 더 읽어 다음 페이지가 있는지 본다
        List<Object[]> rows = activities.findPage(userId, beforeId, Limit.of(size + 1));
        boolean hasNext = rows.size() > size;
        List<Object[]> page = hasNext ? rows.subList(0, size) : rows;
        List<ActivityResponse> content = page.stream()
                .map(row -> ActivityResponse.of((Activity) row[0], (Post) row[1])).toList();
        String nextCursor = hasNext ? IdCursor.encode(content.getLast().activityId()) : null;
        return new CursorResponse<>(content, nextCursor, hasNext);
    }
}
