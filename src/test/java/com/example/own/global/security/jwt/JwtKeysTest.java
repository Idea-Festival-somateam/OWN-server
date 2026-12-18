package com.example.own.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import org.junit.jupiter.api.Test;

class JwtKeysTest {

    private final KeyPair pair = JwtTestSupport.newRsaKeyPair(2048);
    private final String privatePem = JwtTestSupport.pem("PRIVATE KEY", pair.getPrivate().getEncoded());
    private final String publicPem = JwtTestSupport.pem("PUBLIC KEY", pair.getPublic().getEncoded());

    @Test
    void PEM_키_한_쌍을_읽는다() {
        JwtKeys keys = JwtKeys.from(new JwtProperties(privatePem, publicPem, " own-2026-12 "));

        assertThat(keys.publicKey()).isEqualTo(pair.getPublic());
        assertThat(keys.privateKey().getModulus()).isEqualTo(keys.publicKey().getModulus());
        assertThat(keys.keyId()).isEqualTo("own-2026-12");
    }

    @Test
    void 환경_변수에_한_줄로_넣은_PEM도_읽는다() {
        String oneLinePrivate = privatePem.replace("\n", "\\n");
        String bodyOnlyPublic = publicPem.replaceAll("-----[A-Z ]+-----", "").replace("\n", "");

        JwtKeys keys = JwtKeys.from(new JwtProperties(oneLinePrivate, bodyOnlyPublic, "k"));

        assertThat(keys.publicKey()).isEqualTo(pair.getPublic());
    }

    @Test
    void 값이_비어_있으면_어느_환경_변수인지_알려_주고_실패한다() {
        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties("", publicPem, "k")))
                .hasMessageContaining("JWT_PRIVATE_KEY");
        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(privatePem, null, "k")))
                .hasMessageContaining("JWT_PUBLIC_KEY");
        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(privatePem, publicPem, " ")))
                .hasMessageContaining("JWT_KEY_ID");
    }

    @Test
    void 한_쌍이_아닌_키는_거부한다() {
        KeyPair other = JwtTestSupport.newRsaKeyPair(2048);
        String otherPublic = JwtTestSupport.pem("PUBLIC KEY", other.getPublic().getEncoded());

        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(privatePem, otherPublic, "k")))
                .hasMessageContaining("한 쌍");
    }

    @Test
    void 짧은_키는_거부한다_2048비트_미만() {
        KeyPair weak = JwtTestSupport.newRsaKeyPair(1024);

        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(
                JwtTestSupport.pem("PRIVATE KEY", weak.getPrivate().getEncoded()),
                JwtTestSupport.pem("PUBLIC KEY", weak.getPublic().getEncoded()), "k")))
                .hasMessageContaining("2048");
    }

    @Test
    void PKCS1_개인_키는_바꾸는_방법을_알려_주고_거부한다() {
        String pkcs1 = "-----BEGIN RSA PRIVATE KEY-----\nAAAA\n-----END RSA PRIVATE KEY-----";

        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(pkcs1, publicPem, "k")))
                .hasMessageContaining("PKCS#8");
    }

    @Test
    void 예외_메시지와_toString에_키_내용이_들어가지_않는다() {
        JwtKeys keys = JwtKeys.from(new JwtProperties(privatePem, publicPem, "k"));
        String body = privatePem.split("\n")[1];

        assertThat(keys.toString()).doesNotContain(body);
        assertThat(new JwtProperties(privatePem, publicPem, "k").toString()).doesNotContain(body);
        assertThatThrownBy(() -> JwtKeys.from(new JwtProperties(privatePem.replace("M", "!"), publicPem, "k")))
                .message().doesNotContain(body.replace("M", "!"));
    }
}
