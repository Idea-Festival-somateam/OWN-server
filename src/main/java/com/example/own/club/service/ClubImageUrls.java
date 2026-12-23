package com.example.own.club.service;

import com.example.own.club.domain.ClubPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.GetUrlRequest;

/**
 * 클럽에 넣을 수 있는 사진 주소를 정한다. 우리 버킷의 club/ 아래에 본인이 올린 사진만 받는다.
 * 사진은 POST /v1/clubs/images가 club/{사용자ID}_{시각}_{무작위}.jpg 로 저장한다 (ClubImageService).
 * 버킷 이름이 비어 있으면 받을 수 있는 주소가 없다.
 */
@Component
class ClubImageUrls {

    private final String bucket;
    private final S3Utilities utilities;

    ClubImageUrls(@Value("${own.s3.bucket:}") String bucket, @Value("${own.s3.region:ap-northeast-2}") String region) {
        this.bucket = bucket;
        this.utilities = S3Utilities.builder().region(Region.of(region)).build();
    }

    void validate(long userId, String imageUrl) {
        ClubPolicy.validateImageUrl(imageUrl, requiredPrefix(userId));
    }

    private String requiredPrefix(long userId) {
        if (bucket.isBlank()) {
            return null;
        }
        String key = ClubImageService.DIRECTORY + "/" + userId + "_";
        return utilities.getUrl(GetUrlRequest.builder().bucket(bucket).key(key).build()).toExternalForm();
    }
}
