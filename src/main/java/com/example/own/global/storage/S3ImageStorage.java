package com.example.own.global.storage;

import java.util.UUID;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.model.GetUrlRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * AWS S3에 사진을 저장한다 (PRD 13장). 버킷은 이 주소를 누구나 읽을 수 있게 공개해 두어야 한다 (README 참고).
 * 버킷 이름이 비어 있으면 서버는 뜨지만 사진 저장이 실패한다 (S3Config가 시작할 때 경고를 남긴다).
 * <p>
 * 파일 이름 끝에 무작위 값을 붙인다. 같은 사람이 같은 초에 여러 장을 올려도 서로 덮어쓰지 않고,
 * 공개 버킷에서 사용자 ID와 시각만으로 예전 사진 주소를 짐작할 수 없게 한다.
 */
public class S3ImageStorage implements ImageStorage {

    private final S3Client client;
    private final S3Utilities utilities;
    private final String bucket;

    public S3ImageStorage(S3Client client, S3Utilities utilities, String bucket) {
        this.client = client;
        this.utilities = utilities;
        this.bucket = bucket;
    }

    @Override
    public String store(String directory, String baseName, UploadedImage image) {
        if (bucket.isBlank()) {
            throw new IllegalStateException("S3 버킷 이름이 없어서 사진을 저장할 수 없다 (환경 변수 AWS_S3_BUCKET)");
        }
        String random = UUID.randomUUID().toString().replace("-", "");
        String key = directory + "/" + baseName + "_" + random + "." + image.type().extension();
        client.putObject(PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(image.type().contentType())
                        .build(),
                RequestBody.fromBytes(image.content()));
        return utilities.getUrl(GetUrlRequest.builder().bucket(bucket).key(key).build()).toExternalForm();
    }
}
