package com.example.own.notification.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.domain.NotificationSetting;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.dto.NotificationSettingsRequest;
import com.example.own.notification.dto.NotificationSettingsResponse;
import com.example.own.notification.repository.NotificationSettingRepository;
import com.example.own.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 알림 종류별 켜기·끄기 (FR-NOTI-06, BR-26). 필수 알림은 끌 수 없다. 저장한 적 없으면 모두 켜져 있다. */
@Service
public class NotificationSettingService {

    private final NotificationSettingRepository settingRepository;
    private final UserRepository userRepository;

    public NotificationSettingService(NotificationSettingRepository settingRepository,
                                      UserRepository userRepository) {
        this.settingRepository = settingRepository;
        this.userRepository = userRepository;
    }

    /** @throws BusinessException USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때 */
    @Transactional(readOnly = true)
    public NotificationSettingsResponse get(long userId) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        return NotificationSettingsResponse.from(current(userId));
    }

    /**
     * 모든 칸을 통째로 바꾼다. 같은 회원의 요청이 겹치면 회원 행 락으로 하나씩 처리한다 (처음 저장할 때 같은 줄을 두 번
     * 넣지 않게).
     *
     * 빈 칸이나 형식 오류는 컨트롤러 검증에서 먼저 INVALID_REQUEST가 되고, 필수 알림 검사는 회원 확인보다 먼저 한다.
     *
     * @throws BusinessException REQUIRED_NOTIFICATION: 필수 알림을 false로 보냈을 때.
     *                           USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    @Transactional
    public NotificationSettingsResponse update(long userId, NotificationSettingsRequest request) {
        if (!request.participationConfirmed() || !request.scheduleChanged()) {
            throw new BusinessException(ErrorCode.REQUIRED_NOTIFICATION);
        }
        // 락이 이 트랜잭션의 첫 읽기여야 MySQL(REPEATABLE READ)에서 앞 요청이 넣은 줄을 본다.
        // 그래서 다른 트랜잭션 안에서 부르지 않는다 (컨트롤러에서만 부른다)
        userRepository.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        NotificationSetting setting = settingRepository.findById(userId)
                .orElseGet(() -> settingRepository.save(NotificationSetting.defaults(userId)));
        setting.change(request.postCancelled(), request.participationCancelled(), request.postClosed(),
                request.messageRequest(), request.chatBanner(),
                request.alliance() == null ? setting.isAlliance() : request.alliance());
        return NotificationSettingsResponse.from(setting);
    }

    /** 받는 사람이 이 종류의 알림을 받는지. 알림 만들기가 부른다. 필수 알림과 저장한 적 없는 회원은 true */
    @Transactional(readOnly = true)
    public boolean allows(long userId, NotificationType type) {
        // 필수 알림은 설정을 읽지 않는다 (일정 변경은 참가자 수만큼 부르니까)
        return type.isRequired() || current(userId).allows(type);
    }

    private NotificationSetting current(long userId) {
        return settingRepository.findById(userId).orElseGet(() -> NotificationSetting.defaults(userId));
    }
}
