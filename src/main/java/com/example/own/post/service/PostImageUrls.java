package com.example.own.post.service;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.GetUrlRequest;

/**
 * 모집글에 넣을 수 있는 사진 주소를 정한다. 우리 버킷의 post/ 아래에 그 작성자가 올린 사진만 받는다.
 * 사진은 POST /v1/posts/images가 post/{작성자ID}_{시각}_{무작위}.jpg 로 저장한다 (ImageStorage).
 * 버킷 이름이 비어 있으면 받을 수 있는 주소가 없다.
 */
@Component
public class PostImageUrls {

    private final String bucket;
    private final S3Utilities utilities;

    PostImageUrls(@Value("${own.s3.bucket:}") String bucket, @Value("${own.s3.region:ap-northeast-2}") String region) {
        this.bucket = bucket;
        this.utilities = S3Utilities.builder().region(Region.of(region)).build();
    }

    /** @return 이 작성자의 사진 주소가 시작해야 하는 문자열. 버킷이 없으면 null */
    public String requiredPrefix(long authorId) {
        if (bucket.isBlank()) {
            return null;
        }
        return utilities.getUrl(GetUrlRequest.builder().bucket(bucket).key("post/" + authorId + "_").build())
                .toExternalForm();
    }

    public void validate(long authorId, List<String> imageUrls) {
        com.example.own.post.domain.PostPolicy.validateImages(imageUrls, requiredPrefix(authorId));
    }

    /** 이미 그 글에 있는 사진은 그대로 둘 수 있고, 새로 넣는 사진은 고치는 사람이 올린 것이어야 한다 (클럽장이 남의 글을 고칠 때). */
    public void validateEdit(long editorId, List<String> current, List<String> requested) {
        if (requested.size() > com.example.own.post.domain.PostPolicy.MAX_IMAGES) {
            throw new com.example.own.global.error.BusinessException(com.example.own.global.error.ErrorCode.TOO_MANY_IMAGES);
        }
        validate(editorId, requested.stream().filter(url -> url == null || !current.contains(url)).toList());
    }
}
