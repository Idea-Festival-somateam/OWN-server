package com.example.own.global.storage;

/** 사진을 저장하고 누구나 볼 수 있는 주소를 돌려준다. 운영은 S3(S3ImageStorage), 테스트는 가짜로 바꾼다. */
public interface ImageStorage {

    /**
     * @param directory 사진 종류별 폴더. 프로필은 "profile", 모집글은 "post"
     * @param baseName  확장자를 뺀 파일 이름. 예: "7_1733148000" (사용자 ID_초 단위 시각, 계약 예시와 같은 모양)
     * @return 저장한 사진의 주소. 예: https://{bucket}.s3.{region}.amazonaws.com/profile/7_1733148000.jpg
     */
    String store(String directory, String baseName, UploadedImage image);
}
