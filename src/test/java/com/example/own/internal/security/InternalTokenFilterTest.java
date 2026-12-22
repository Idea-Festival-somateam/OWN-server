package com.example.own.internal.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** 서버 설정에 따른 X-Internal-Token 필터 동작. 컨텍스트 없이 필터만 본다. */
class InternalTokenFilterTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n"})
    void 서버에_토큰이_설정되지_않았으면_무엇을_보내도_401이다(String configured) throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter(new InternalApiProperties(configured));

        for (String sent : new String[] {null, "", "anything", "   "}) {
            MockFilterChain chain = new MockFilterChain();
            MockHttpServletResponse response = run(filter, sent, chain);

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getContentAsString()).contains("\"code\":\"UNAUTHORIZED\"");
            assertThat(chain.getRequest()).as("다음 필터로 넘기지 않는다").isNull();
        }
    }

    @Test
    void 설정값의_앞뒤_공백과_줄바꿈은_지운다() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter(new InternalApiProperties("  secret-value\n"));
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(filter, "secret-value", chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void 설정_객체를_문자열로_바꿔도_토큰_값이_나오지_않는다() {
        assertThat(new InternalApiProperties("secret-value").toString())
                .doesNotContain("secret-value")
                .contains("tokenConfigured=true");
    }

    private static MockHttpServletResponse run(InternalTokenFilter filter, String token, MockFilterChain chain)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/v1/users/summaries");
        if (token != null) {
            request.addHeader(InternalTokenFilter.HEADER, token);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }
}
