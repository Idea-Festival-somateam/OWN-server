package com.example.own.auth.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 가입 약관 목록 API. */
@SpringBootTest
class TermsControllerTest {

    @Autowired
    WebApplicationContext context;

    @Test
    void 로그인_없이_약관_목록을_계약과_같은_모양으로_받는다() throws Exception {
        MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build()
                .perform(get("/v1/terms"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "termsCode": "SERVICE", "version": 1, "title": "서비스 이용약관",
                            "required": true, "url": "https://example.com/terms/service" },
                          { "termsCode": "PRIVACY", "version": 1, "title": "개인정보 수집·이용 동의",
                            "required": true, "url": "https://example.com/terms/privacy" }
                        ]
                        """, JsonCompareMode.STRICT));
    }
}
