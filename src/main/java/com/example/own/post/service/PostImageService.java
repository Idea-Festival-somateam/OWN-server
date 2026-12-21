package com.example.own.post.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.ImageUploadLimiter;
import com.example.own.global.storage.UploadedImage;
import com.example.own.post.dto.PostImageResponse;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 모집글 사진 올리기 (PRD FR-POST-07, contracts/api/03-posts.md의 POST /v1/posts/images).
 * 프로필 사진과 같은 ImageStorage로 S3에 저장하고 주소만 돌려준다. 글에 붙이는 일은 작성·수정의 imageUrls가 맡는다.
 * 저장 주소는 post/{작성자ID}_{초 단위 시각}_{무작위}.jpg 라서 PostImageUrls가 이 작성자의 사진인지 알아본다.
 * S3 업로드 동안 DB 트랜잭션을 잡지 않는다. 올리기 횟수는 프로필 사진과 합쳐 사용자당 하루 30번이다.
 */
@Service
public class PostImageService {

    static final String DIRECTORY = "post";

    private final UserRepository userRepository;
    private final ImageStorage imageStorage;
    private final ImageUploadLimiter uploadLimiter;
    private final Clock clock;

    public PostImageService(UserRepository userRepository, ImageStorage imageStorage,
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
    public PostImageResponse upload(long userId, MultipartFile file) {
        UploadedImage image = UploadedImage.from(file);
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        // 형식·크기 검사를 통과해 실제로 저장할 사진만 센다
        if (!uploadLimiter.tryAcquire(userId)) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        String url = imageStorage.store(DIRECTORY, userId + "_" + clock.instant().getEpochSecond(), image);
        return new PostImageResponse(url);
    }
}
