package com.example.own.support;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 테스트를 돌릴 때마다 새 RSA 키 한 쌍을 만들어 own.jwt.* 에 넣는다.
 * 레포에 개인 키를 두지 않으려는 것이다. 누군가 테스트 키를 개발 서버에 복사해 쓰는 일을 막는다.
 * 테스트 클래스 경로에만 있으므로(src/test/resources/META-INF/spring.factories) 운영 서버에는 적용되지 않는다.
 * 설정 파일에 키가 있으면 그 값을 쓴다 (가장 낮은 우선순위로 넣는다).
 */
public class TestJwtKeysEnvironmentPostProcessor implements EnvironmentPostProcessor {

    public static final String TEST_KEY_ID = "own-test";

    // 한 번의 테스트 실행 안에서는 모든 스프링 컨텍스트가 같은 키를 쓴다
    private static final KeyPair KEY_PAIR = newKeyPair();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Base64.Encoder base64 = Base64.getEncoder();
        environment.getPropertySources().addLast(new MapPropertySource("testJwtKeys", Map.of(
                "own.jwt.private-key", base64.encodeToString(KEY_PAIR.getPrivate().getEncoded()),
                "own.jwt.public-key", base64.encodeToString(KEY_PAIR.getPublic().getEncoded()),
                "own.jwt.key-id", TEST_KEY_ID)));
    }

    private static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
