package com.example.own.auth.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 닉네임 중복 확인 API. */
@SpringBootTest
@Transactional
class NicknameControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void 아무도_안_쓰는_닉네임이면_로그인_없이_true를_받는다() throws Exception {
        check("셔틀콕")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void 이미_쓰는_닉네임이면_대소문자가_달라도_false() throws Exception {
        insertUser("a@example.com", "Own_셔틀", "own_셔틀");

        check("Own_셔틀").andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
        check("oWN_셔틀").andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
        check("own_셔틀2").andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void 대소문자만_다른_닉네임은_DB에도_두_번_저장되지_않는다() {
        insertUser("a@example.com", "Own", "own");

        assertThatThrownBy(() -> insertUser("b@example.com", "OWN", "own"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "셔", "1234567890123", "셔틀 콕", "셔틀콕!"})
    void 규칙에_맞지_않는_닉네임은_400과_어떤_필드인지_준다(String nickname) throws Exception {
        check(nickname)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details[0].field").value("nickname"))
                .andExpect(jsonPath("$.details[0].reason").value("Pattern"));
    }

    @Test
    void 닉네임을_보내지_않으면_400() throws Exception {
        mockMvc.perform(get("/v1/auth/nicknames/availability"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private ResultActions check(String nickname) throws Exception {
        return mockMvc.perform(get("/v1/auth/nicknames/availability").param("nickname", nickname));
    }

    private void insertUser(String email, String nickname, String nicknameKey) {
        jdbc.update("insert into users (email, nickname, nickname_key) values (?, ?, ?)", email, nickname, nicknameKey);
    }
}
