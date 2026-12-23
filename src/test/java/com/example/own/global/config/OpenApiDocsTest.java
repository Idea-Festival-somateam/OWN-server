package com.example.own.global.config;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** API 문서는 로그인 없이 볼 수 있고, 회원용 /v1 API만 담으며 내부 API는 담지 않는다. */
@SpringBootTest
class OpenApiDocsTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void 명세_JSON은_로그인_없이_받을_수_있고_v1_API만_담는다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("OWN API"))
                .andExpect(jsonPath("$.paths['/v1/auth/login']").exists())
                .andExpect(jsonPath("$.paths['/v1/posts']").exists())
                .andExpect(jsonPath("$.paths['/internal/v1/notifications']").doesNotExist())
                .andExpect(jsonPath("$.components.securitySchemes.accessToken.scheme").value("bearer"));
    }

    @Test
    void 로그인_사용자는_쿼리_파라미터로_나오지_않고_사진_업로드는_multipart다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/v1/me'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.paths['/v1/users/{userId}'].get.parameters[?(@.name=='viewerId')]").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/me/profile-image'].post.requestBody.content['multipart/form-data']").exists())
                .andExpect(jsonPath("$.paths['/v1/posts/images'].post.requestBody.content['multipart/form-data']").exists())
                .andExpect(jsonPath("$.paths['/v1/clubs/images'].post.requestBody.content['multipart/form-data']").exists());
    }

    @Test
    void Swagger_화면도_로그인_없이_열린다() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
