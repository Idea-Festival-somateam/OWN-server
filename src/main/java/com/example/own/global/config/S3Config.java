package com.example.own.global.config;

import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.S3ImageStorage;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Utilities;

/**
 * 사진 저장용 S3 (PRD 13장). 버킷과 리전은 환경 변수 AWS_S3_BUCKET, AWS_REGION으로 받는다.
 * 접근 키는 AWS SDK 기본 방식으로 찾는다 (환경 변수 AWS_ACCESS_KEY_ID·AWS_SECRET_ACCESS_KEY 또는 서버의 IAM 역할).
 * 코드나 설정 파일에 키를 적지 않는다.
 */
@Configuration
public class S3Config {

    private static final Logger log = LoggerFactory.getLogger(S3Config.class);

    /** 한 번 시도의 최대 시간. 5MB 사진 한 장을 올리기에 넉넉한 값 */
    static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(10);
    /** 재시도를 포함한 전체 최대 시간. S3가 느려져도 요청 스레드를 이보다 오래 잡지 않는다 */
    static final Duration CALL_TIMEOUT = Duration.ofSeconds(20);

    @Bean(destroyMethod = "close")
    S3Client s3Client(@Value("${own.s3.region:ap-northeast-2}") String region) {
        return S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallAttemptTimeout(ATTEMPT_TIMEOUT)
                        .apiCallTimeout(CALL_TIMEOUT)
                        .build())
                .build();
    }

    @Bean
    ImageStorage imageStorage(S3Client s3Client,
                              @Value("${own.s3.region:ap-northeast-2}") String region,
                              @Value("${own.s3.bucket:}") String bucket) {
        if (bucket.isBlank()) {
            log.warn("S3 버킷 이름이 비어 있다. 프로필·모집글 사진을 저장할 수 없다 (환경 변수 AWS_S3_BUCKET)");
        }
        S3Utilities utilities = S3Utilities.builder().region(Region.of(region)).build();
        return new S3ImageStorage(s3Client, utilities, bucket);
    }
}
