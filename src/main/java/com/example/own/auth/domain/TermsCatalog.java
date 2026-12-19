package com.example.own.auth.domain;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 지금 동의를 받는 약관 목록 (contracts/api/01-auth.md). 약관 전문의 주소만 환경 변수로 받는다.
 * 약관을 더하거나 version을 올릴 때는 여기를 고친다.
 */
@Component
public class TermsCatalog {

    private static final Logger log = LoggerFactory.getLogger(TermsCatalog.class);

    private final List<Terms> current;

    public TermsCatalog(@Value("${own.terms.service-url}") String serviceUrl,
                        @Value("${own.terms.privacy-url}") String privacyUrl) {
        this.current = List.of(
                new Terms("SERVICE", 1, "서비스 이용약관", true, serviceUrl),
                new Terms("PRIVACY", 1, "개인정보 수집·이용 동의", true, privacyUrl));
        for (Terms terms : current) {
            if (terms.url().isBlank()) {
                log.warn("{} 약관의 주소가 비어 있다. 사용자가 약관 내용을 볼 수 없다 (환경 변수 TERMS_{}_URL)",
                        terms.termsCode(), terms.termsCode());
            }
        }
    }

    public List<Terms> current() {
        return current;
    }
}
