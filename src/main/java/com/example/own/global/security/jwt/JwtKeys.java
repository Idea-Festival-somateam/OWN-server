package com.example.own.global.security.jwt;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 환경 변수의 PEM 문자열을 RSA 키로 바꾼다. 서버가 뜰 때 한 번 만들고, 잘못된 키면 바로 실패시킨다.
 * 예외 메시지에는 어느 환경 변수가 문제인지만 적고 키 내용은 넣지 않는다.
 */
public record JwtKeys(RSAPublicKey publicKey, RSAPrivateKey privateKey, String keyId) {

    static final int MIN_KEY_BITS = 2048;

    public static JwtKeys from(JwtProperties properties) {
        String keyId = required(properties.keyId(), "JWT_KEY_ID").strip();
        RSAPrivateKey privateKey = parsePrivateKey(required(properties.privateKey(), "JWT_PRIVATE_KEY"));
        RSAPublicKey publicKey = parsePublicKey(required(properties.publicKey(), "JWT_PUBLIC_KEY"));

        if (publicKey.getModulus().bitLength() < MIN_KEY_BITS) {
            throw new IllegalStateException("JWT 키는 RSA " + MIN_KEY_BITS + "비트 이상이어야 한다.");
        }
        if (!publicKey.getModulus().equals(privateKey.getModulus())) {
            throw new IllegalStateException("JWT_PRIVATE_KEY와 JWT_PUBLIC_KEY가 한 쌍이 아니다.");
        }
        return new JwtKeys(publicKey, privateKey, keyId);
    }

    /** 키 내용이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "JwtKeys[keyId=" + keyId + "]";
    }

    private static String required(String value, String envName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(envName + " 환경 변수가 비어 있다. docs/contracts/jwt.md '키'를 본다.");
        }
        return value;
    }

    private static RSAPrivateKey parsePrivateKey(String pem) {
        if (pem.contains("BEGIN RSA PRIVATE KEY")) {
            throw new IllegalStateException(
                    "JWT_PRIVATE_KEY가 PKCS#1 형식이다. PKCS#8로 바꾼다: openssl pkcs8 -topk8 -nocrypt -in old.pem -out new.pem");
        }
        try {
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(decode(pem)));
        } catch (Exception e) {
            throw new IllegalStateException("JWT_PRIVATE_KEY를 읽을 수 없다. RSA 개인 키 PEM(PKCS#8)이어야 한다.");
        }
    }

    private static RSAPublicKey parsePublicKey(String pem) {
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(decode(pem)));
        } catch (Exception e) {
            throw new IllegalStateException("JWT_PUBLIC_KEY를 읽을 수 없다. RSA 공개 키 PEM이어야 한다.");
        }
    }

    /**
     * PEM 머리·꼬리 줄과 공백을 뺀 Base64 본문을 디코딩한다.
     * 환경 변수에 한 줄로 넣을 수 있게 글자 그대로의 \n도 줄바꿈으로 본다. 머리·꼬리 줄이 없는 본문만 넣어도 된다.
     */
    static byte[] decode(String pem) {
        String body = pem.replace("\\n", "\n")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }
}
