package com.example.own.user.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.ImageUploadLimiter;
import com.example.own.global.storage.UploadedImage;
import com.example.own.user.dto.ProfileImageResponse;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 프로필 사진 올리기 (PRD FR-PROF-02, contracts/api/02-profile.md의 POST /v1/me/profile-image).
 * S3에 저장한 뒤 주소를 사용자 정보에 넣는다. S3 업로드 동안 DB 트랜잭션을 잡지 않는다.
 * 예전 사진 파일은 S3에 그대로 둔다. 사진 올리기는 모집글 사진과 합쳐 사용자당 하루 30번까지다 (2026-12-21 결정).
 */
@Service
public class ProfileImageService {

    static final String DIRECTORY = "profile";

    private final UserRepository userRepository;
    private final ImageStorage imageStorage;
    private final ImageUploadLimiter uploadLimiter;
    private final Clock clock;

    public ProfileImageService(UserRepository userRepository, ImageStorage imageStorage,
                               ImageUploadLimiter uploadLimiter, Clock clock) {
        this.userRepository = userRepository;
        this.imageStorage = imageStorage;
        this.uploadLimiter = uploadLimiter;
        this.clock = clock;
    }

    /**
     * @param userId Access 토큰의 사용자 ID
     * @throws BusinessException FILE_TOO_LARGE, UNSUPPORTED_FILE_TYPE, INVALID_REQUEST (UploadedImage.from),
     *                           USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때,
     *                           RATE_LIMITED: 오늘 사진을 30번 올렸을 때
     */
    public ProfileImageResponse updateProfileImage(long userId, MultipartFile file) {
        UploadedImage image = UploadedImage.from(file);
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        // 형식·크기 검사를 통과해 실제로 저장할 사진만 센다
        if (!uploadLimiter.tryAcquire(userId)) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        // 파일 이름은 계약 예시와 같은 '사용자 ID_초 단위 시각'이다. 올릴 때마다 이름이 달라서 예전 주소의 캐시가 새 사진을 가리지 않는다.
        String url = imageStorage.store(DIRECTORY, userId + "_" + clock.instant().getEpochSecond(), image);
        if (userRepository.updateProfileImageUrl(userId, url) == 0) {
            // 업로드하는 사이에 회원이 없어졌다. 올린 파일은 남는다.
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        return new ProfileImageResponse(url);
    }
}
