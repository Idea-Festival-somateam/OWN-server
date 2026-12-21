package com.example.own.global.storage;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

/** 검사를 마친 사진 한 장. jpg·png이고 5MB 이하이며, 촬영 위치(GPS) 정보를 지운 내용이다 (contracts/api/00-common.md). */
public record UploadedImage(byte[] content, ImageType type) {

    /** 사진 한 장의 최대 크기. spring.servlet.multipart.max-file-size와 같아야 한다. */
    public static final DataSize MAX_SIZE = DataSize.ofMegabytes(5);

    /**
     * @throws BusinessException INVALID_REQUEST: 파일이 없거나 비었을 때, FILE_TOO_LARGE: 5MB 초과,
     *                           UNSUPPORTED_FILE_TYPE: jpg·png가 아닐 때
     */
    public static UploadedImage from(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        // 보통은 multipart 설정에서 먼저 걸린다 (GlobalExceptionHandler). 설정이 바뀌어도 여기서 한 번 더 막는다.
        if (file.getSize() > MAX_SIZE.toBytes()) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("업로드한 파일을 읽지 못했다", e);
        }
        ImageType type = ImageType.detect(content)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE));
        try {
            // 공개 주소에 올라가므로 촬영 위치(GPS) 같은 메타데이터를 지운다
            return new UploadedImage(ImageMetadataCleaner.removeLocation(content, type), type);
        } catch (ImageMetadataCleaner.MalformedImageException e) {
            // 앞부분만 jpg·png이고 구조가 깨진 파일
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
    }

    /** 사진 내용이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "UploadedImage[type=" + type + ", size=" + content.length + "]";
    }
}
