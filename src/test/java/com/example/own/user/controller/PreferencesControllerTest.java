package com.example.own.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * contracts/api/02-profile.md의 PUT /v1/me/preferences (PRD FR-PROF-03, FR-PROF-04, BR-17~19a).
 * 빈 배열 허용, 지역·시간 중복 400, 이름이 다른 기타 여러 개 허용, OTHER가 아닌 종목의 sportOther 400은 2026-12-21 결정이다.
 */
@SpringBootTest
@Transactional
class PreferencesControllerTest {

    private static final String FULL_BODY = """
            {
              "regions": ["12300", "12330"],
              "sports": [
                { "sport": "BADMINTON", "sportOther": null, "level": "BEGINNER" },
                { "sport": "OTHER", "sportOther": "클라이밍", "level": "ENTRY" }
              ],
              "preferredTimes": ["WEEKEND_AFTERNOON", "WEEKDAY_EVENING"]
            }
            """;

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "Banana");
    }

    // ---- 성공 ----

    @Test
    void 저장하면_200과_GET_me와_같은_모양의_내_정보를_준다() throws Exception {
        save(FULL_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.nickname").value("Banana"))
                .andExpect(jsonPath("$.visibility.regionPublic").value(true))
                .andExpect(jsonPath("$.regions[0]").value("12300"))
                .andExpect(jsonPath("$.regions[1]").value("12330"))
                .andExpect(jsonPath("$.sports[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sports[0].sportOther").isEmpty())
                .andExpect(jsonPath("$.sports[0].level").value("BEGINNER"))
                .andExpect(jsonPath("$.sports[1].sport").value("OTHER"))
                .andExpect(jsonPath("$.sports[1].sportOther").value("클라이밍"))
                .andExpect(jsonPath("$.sports[1].level").value("ENTRY"))
                .andExpect(jsonPath("$.preferredTimes[0]").value("WEEKEND_AFTERNOON"))
                .andExpect(jsonPath("$.preferredTimes[1]").value("WEEKDAY_EVENING"))
                .andExpect(jsonPath("$.followerCount").value(0))
                .andExpect(jsonPath("$.onboardingCompleted").value(true));

        assertThat(regions()).containsExactly("12300", "12330");
        assertThat(sports()).containsExactly("BADMINTON/null/BEGINNER", "OTHER/클라이밍/ENTRY");
        assertThat(times()).containsExactly("WEEKEND_AFTERNOON", "WEEKDAY_EVENING");
    }

    @Test
    void 전체를_덮어쓰고_예전_값은_남지_않는다() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.DONG_GU, GwangjuRegions.SEO_GU, GwangjuRegions.NAM_GU);
        UserRows.insertSports(jdbc, userId,
                new SportPreference(Sport.SOCCER, null, Level.ADVANCED),
                new SportPreference(Sport.TENNIS, null, Level.INTERMEDIATE),
                new SportPreference(Sport.RUNNING, null, Level.ENTRY));
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKDAY_MORNING, PreferredTime.WEEKEND_NIGHT);

        save("""
                { "regions": ["12270"],
                  "sports": [ { "sport": "TENNIS", "level": "ADVANCED" } ],
                  "preferredTimes": ["WEEKEND_MORNING"] }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions.length()").value(1))
                .andExpect(jsonPath("$.sports.length()").value(1))
                .andExpect(jsonPath("$.preferredTimes.length()").value(1));

        assertThat(regions()).containsExactly("12270");
        assertThat(sports()).containsExactly("TENNIS/null/ADVANCED");
        assertThat(times()).containsExactly("WEEKEND_MORNING");
    }

    @Test
    void 보낸_순서대로_저장하고_돌려준다() throws Exception {
        save("""
                { "regions": ["12330", "12210", "12300"],
                  "sports": [ { "sport": "SWIMMING", "level": "ENTRY" }, { "sport": "BADMINTON", "level": "ADVANCED" } ],
                  "preferredTimes": ["WEEKEND_NIGHT", "WEEKDAY_MORNING"] }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions[0]").value("12330"))
                .andExpect(jsonPath("$.sports[0].sport").value("SWIMMING"))
                .andExpect(jsonPath("$.preferredTimes[0]").value("WEEKEND_NIGHT"));

        assertThat(regions()).containsExactly("12330", "12210", "12300");
    }

    @Test
    void 줄이거나_순서를_바꿔도_display_order는_0부터_빈칸_없이_이어진다() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.DONG_GU, GwangjuRegions.SEO_GU, GwangjuRegions.NAM_GU, GwangjuRegions.BUK_GU);
        UserRows.insertSports(jdbc, userId,
                new SportPreference(Sport.SOCCER, null, Level.ENTRY),
                new SportPreference(Sport.TENNIS, null, Level.ENTRY),
                new SportPreference(Sport.RUNNING, null, Level.ENTRY));

        save("""
                { "regions": ["12300", "12210"],
                  "sports": [ { "sport": "RUNNING", "level": "ENTRY" }, { "sport": "SOCCER", "level": "ADVANCED" } ],
                  "preferredTimes": ["WEEKDAY_EVENING", "WEEKEND_MORNING", "WEEKEND_NIGHT"] }
                """).andExpect(status().isOk());

        assertThat(orders("user_regions")).containsExactly(0, 1);
        assertThat(orders("user_sports")).containsExactly(0, 1);
        assertThat(orders("user_preferred_times")).containsExactly(0, 1, 2);
        assertThat(regions()).containsExactly("12300", "12210");
        assertThat(sports()).containsExactly("RUNNING/null/ENTRY", "SOCCER/null/ADVANCED");
    }

    @Test
    void 전국에서_활동_지역_5개와_선호_시간_8가지를_고를_수_있다() throws Exception {
        save("""
                { "regions": ["11680", "26350", "36110", "41281", "12300"],
                  "sports": [ { "sport": "BADMINTON", "level": "ENTRY" } ],
                  "preferredTimes": ["WEEKDAY_MORNING", "WEEKDAY_AFTERNOON", "WEEKDAY_EVENING", "WEEKDAY_NIGHT",
                                     "WEEKEND_MORNING", "WEEKEND_AFTERNOON", "WEEKEND_EVENING", "WEEKEND_NIGHT"] }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions.length()").value(5))
                .andExpect(jsonPath("$.preferredTimes.length()").value(8));
    }

    @Test
    void 이름이_다른_기타_종목은_여러_개_넣을_수_있다() throws Exception {
        save(body("""
                [ { "sport": "OTHER", "sportOther": "요가", "level": "ENTRY" },
                  { "sport": "OTHER", "sportOther": "필라테스", "level": "BEGINNER" } ]
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sports.length()").value(2));

        assertThat(sports()).containsExactly("OTHER/요가/ENTRY", "OTHER/필라테스/BEGINNER");
    }

    @Test
    void 기타_종목_이름의_앞뒤_공백은_빼고_저장한다() throws Exception {
        save(body("[ { \"sport\": \"OTHER\", \"sportOther\": \"  요가  \", \"level\": \"ENTRY\" } ]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sports[0].sportOther").value("요가"));

        assertThat(sports()).containsExactly("OTHER/요가/ENTRY");
    }

    @Test
    void 기타_종목_이름은_2자와_20자까지_된다() throws Exception {
        save(body("""
                [ { "sport": "OTHER", "sportOther": "요가", "level": "ENTRY" },
                  { "sport": "OTHER", "sportOther": "%s", "level": "ENTRY" } ]
                """.formatted("가".repeat(20))))
                .andExpect(status().isOk());
    }

    @Test
    void 세_목록을_빈_배열로_보내면_비우고_onboardingCompleted는_false가_된다() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.BUK_GU);
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.ENTRY));
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKDAY_EVENING);

        save("{ \"regions\": [], \"sports\": [], \"preferredTimes\": [] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions").isEmpty())
                .andExpect(jsonPath("$.sports").isEmpty())
                .andExpect(jsonPath("$.preferredTimes").isEmpty())
                .andExpect(jsonPath("$.onboardingCompleted").value(false));

        assertThat(regions()).isEmpty();
        assertThat(sports()).isEmpty();
        assertThat(times()).isEmpty();
    }

    @Test
    void 지역만_있고_종목이_없으면_onboardingCompleted는_false다() throws Exception {
        save("{ \"regions\": [\"12300\"], \"sports\": [], \"preferredTimes\": [\"WEEKDAY_EVENING\"] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(false));
    }

    @Test
    void 종목만_있고_지역이_없으면_onboardingCompleted는_false다() throws Exception {
        save("{ \"regions\": [], \"sports\": [ { \"sport\": \"BADMINTON\", \"level\": \"ENTRY\" } ], \"preferredTimes\": [] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(false));
    }

    @Test
    void 선호_시간이_없어도_지역과_종목이_있으면_onboardingCompleted는_true다() throws Exception {
        save("{ \"regions\": [\"12300\"], \"sports\": [ { \"sport\": \"BADMINTON\", \"level\": \"ENTRY\" } ], \"preferredTimes\": [] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(true));
    }

    @Test
    void 저장한_뒤_GET_me에도_같은_값이_나온다() throws Exception {
        save(FULL_BODY).andExpect(status().isOk());

        mockMvc.perform(get("/v1/me")
                        .header("Authorization", bearer(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions[1]").value("12330"))
                .andExpect(jsonPath("$.sports[1].sportOther").value("클라이밍"))
                .andExpect(jsonPath("$.preferredTimes[0]").value("WEEKEND_AFTERNOON"))
                .andExpect(jsonPath("$.onboardingCompleted").value(true));
    }

    // ---- 실패: 중복 ----

    @Test
    void 같은_종목을_두_번_넣으면_400_INVALID_REQUEST() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.DONG_GU);

        expectError(save(body("""
                [ { "sport": "BADMINTON", "level": "ENTRY" }, { "sport": "BADMINTON", "level": "ADVANCED" } ]
                """)))
                .andExpect(jsonPath("$.details[0].field").value("sports[1].sport"))
                .andExpect(jsonPath("$.details[0].reason").value("DUPLICATED"));

        assertThat(regions()).containsExactly("12210");
        assertThat(sports()).isEmpty();
    }

    @Test
    void 기타_종목_이름이_같으면_대소문자와_앞뒤_공백이_달라도_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("""
                [ { "sport": "OTHER", "sportOther": "Yoga", "level": "ENTRY" },
                  { "sport": "OTHER", "sportOther": " yoga ", "level": "ENTRY" } ]
                """)))
                .andExpect(jsonPath("$.details[0].field").value("sports[1].sportOther"))
                .andExpect(jsonPath("$.details[0].reason").value("DUPLICATED"));
    }

    @Test
    void 영문이_아닌_글자의_대소문자는_다른_기타_종목_이름으로_본다() throws Exception {
        // 전각 영문은 A~Z가 아니라서 대소문자를 무시하지 않는다
        save(body("""
                [ { "sport": "OTHER", "sportOther": "ＡＢ", "level": "ENTRY" },
                  { "sport": "OTHER", "sportOther": "ａｂ", "level": "ENTRY" } ]
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sports.length()").value(2));
    }

    @Test
    void sportOther를_잘못_보낸_항목도_종목_중복은_따로_알려준다() throws Exception {
        expectError(save(body("""
                [ { "sport": "BADMINTON", "sportOther": "배드", "level": "ENTRY" },
                  { "sport": "BADMINTON", "level": "ENTRY" } ]
                """)))
                .andExpect(jsonPath("$.details.length()").value(2))
                .andExpect(jsonPath("$.details[0].field").value("sports[0].sportOther"))
                .andExpect(jsonPath("$.details[1].field").value("sports[1].sport"))
                .andExpect(jsonPath("$.details[1].reason").value("DUPLICATED"));
    }

    @Test
    void 같은_지역을_두_번_넣으면_400_INVALID_REQUEST() throws Exception {
        expectError(save("{ \"regions\": [\"12300\", \"12270\", \"12300\"], \"sports\": [], \"preferredTimes\": [] }"))
                .andExpect(jsonPath("$.details[0].field").value("regions[2]"))
                .andExpect(jsonPath("$.details[0].reason").value("DUPLICATED"));
        assertThat(regions()).isEmpty();
    }

    @Test
    void 같은_선호_시간을_두_번_넣으면_400_INVALID_REQUEST() throws Exception {
        expectError(save("{ \"regions\": [], \"sports\": [], \"preferredTimes\": [\"WEEKDAY_EVENING\", \"WEEKDAY_EVENING\"] }"))
                .andExpect(jsonPath("$.details[0].field").value("preferredTimes[1]"))
                .andExpect(jsonPath("$.details[0].reason").value("DUPLICATED"));
    }

    @Test
    void 서로_다른_지역도_6개면_400_INVALID_REQUEST() throws Exception {
        expectError(save("""
                { "regions": ["11680", "26350", "36110", "41281", "12300", "12330"], "sports": [], "preferredTimes": [] }
                """))
                .andExpect(jsonPath("$.details[0].field").value("regions"));
        assertThat(regions()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUK_GU", "99999", "1230051000", "12", ""})
    void 없는_지역_코드나_옛_enum_값은_400_INVALID_REQUEST(String code) throws Exception {
        expectError(save("{ \"regions\": [\"" + code + "\"], \"sports\": [], \"preferredTimes\": [] }"));
        assertThat(regions()).isEmpty();
    }

    @Test
    void 지역이_5개를_넘으면_중복_검사_전에_400_INVALID_REQUEST() throws Exception {
        String regions = String.join(",", Collections.nCopies(10_000, "\"12300\""));
        expectError(save("{ \"regions\": [" + regions + "], \"sports\": [], \"preferredTimes\": [] }"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("regions"))
                .andExpect(jsonPath("$.details[0].reason").value("Size"));
    }

    @Test
    void 선호_시간이_8개를_넘으면_400_INVALID_REQUEST() throws Exception {
        String times = String.join(",", Collections.nCopies(9, "\"WEEKDAY_EVENING\""));
        expectError(save("{ \"regions\": [], \"sports\": [], \"preferredTimes\": [" + times + "] }"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("preferredTimes"));
    }

    @Test
    void 관심_종목은_5개까지_된다() throws Exception {
        save(body("""
                [ { "sport": "BADMINTON", "level": "ENTRY" }, { "sport": "SOCCER", "level": "ENTRY" },
                  { "sport": "TENNIS", "level": "ENTRY" }, { "sport": "OTHER", "sportOther": "요가", "level": "ENTRY" },
                  { "sport": "OTHER", "sportOther": "필라테스", "level": "ENTRY" } ]
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sports.length()").value(5));
    }

    @Test
    void 관심_종목이_5개를_넘으면_400_INVALID_REQUEST() throws Exception {
        String others = String.join(",", IntStream.range(0, 6)
                .mapToObj(i -> "{ \"sport\": \"OTHER\", \"sportOther\": \"종목" + i + "\", \"level\": \"ENTRY\" }")
                .toList());
        expectError(save(body("[" + others + "]")))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("sports"))
                .andExpect(jsonPath("$.details[0].reason").value("Size"));
        assertThat(sports()).isEmpty();
    }

    @Test
    void 아주_긴_null_목록도_칸마다_details를_만들지_않고_길이_오류_하나만_준다() throws Exception {
        String nulls = String.join(",", Collections.nCopies(10_000, "null"));
        expectError(save("{ \"regions\": [" + nulls + "], \"sports\": [], \"preferredTimes\": [] }"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("regions"))
                .andExpect(jsonPath("$.details[0].reason").value("Size"));
    }

    @Test
    void 빈_종목_객체가_아주_많아도_길이_오류_하나만_준다() throws Exception {
        String empties = String.join(",", Collections.nCopies(10_000, "{}"));
        expectError(save(body("[" + empties + "]")))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("sports"));
    }

    @Test
    void 길이가_맞으면_목록_안의_빠진_칸을_알려준다() throws Exception {
        expectError(save(body("[ { \"sport\": \"BADMINTON\" } ]")))
                .andExpect(jsonPath("$.details[0].field").value("sports[0].level"))
                .andExpect(jsonPath("$.details[0].reason").value("NotNull"));
    }

    // ---- 실패: sportOther ----

    @Test
    void OTHER인데_sportOther가_없으면_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("[ { \"sport\": \"OTHER\", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].field").value("sports[0].sportOther"))
                .andExpect(jsonPath("$.details[0].reason").value("REQUIRED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void OTHER인데_sportOther가_비었거나_공백뿐이면_400_INVALID_REQUEST(String sportOther) throws Exception {
        expectError(save(body("[ { \"sport\": \"OTHER\", \"sportOther\": \"" + sportOther + "\", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].reason").value("REQUIRED"));
    }

    @Test
    void 기타_종목_이름이_1자면_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("[ { \"sport\": \"OTHER\", \"sportOther\": \" 요 \", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].field").value("sports[0].sportOther"))
                .andExpect(jsonPath("$.details[0].reason").value("Size"));
    }

    @Test
    void 기타_종목_이름이_20자를_넘으면_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("[ { \"sport\": \"OTHER\", \"sportOther\": \"" + "가".repeat(21) + "\", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].reason").value("Size"));
    }

    @Test
    void OTHER가_아닌_종목에_sportOther를_보내면_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("[ { \"sport\": \"BADMINTON\", \"sportOther\": \"배드\", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].field").value("sports[0].sportOther"))
                .andExpect(jsonPath("$.details[0].reason").value("NOT_ALLOWED"));
    }

    @Test
    void OTHER가_아닌_종목에_sportOther를_빈_문자열로_보내도_400_INVALID_REQUEST() throws Exception {
        expectError(save(body("[ { \"sport\": \"BADMINTON\", \"sportOther\": \"\", \"level\": \"ENTRY\" } ]")))
                .andExpect(jsonPath("$.details[0].reason").value("NOT_ALLOWED"));
    }

    @Test
    void 앞뒤_공백을_빼고_20자면_된다() throws Exception {
        save(body("[ { \"sport\": \"OTHER\", \"sportOther\": \" " + "가".repeat(20) + " \", \"level\": \"ENTRY\" } ]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sports[0].sportOther").value("가".repeat(20)));
    }

    // ---- 실패: 형식 ----

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{ \"sports\": [], \"preferredTimes\": [] }                    | regions",
            "{ \"regions\": [], \"preferredTimes\": [] }                   | sports",
            "{ \"regions\": [], \"sports\": [] }                           | preferredTimes",
            "{ \"regions\": null, \"sports\": [], \"preferredTimes\": [] } | regions"
    })
    void 목록이_빠지거나_null이면_400_INVALID_REQUEST(String json, String field) throws Exception {
        expectError(save(json))
                .andExpect(jsonPath("$.details[0].field").value(field))
                .andExpect(jsonPath("$.details[0].reason").value("NotNull"));
    }

    @Test
    void 빈_객체면_세_목록_모두_400_INVALID_REQUEST() throws Exception {
        expectError(save("{}")).andExpect(jsonPath("$.details.length()").value(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ \"regions\": [null], \"sports\": [], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [null], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [], \"preferredTimes\": [null] }",
            "{ \"regions\": [], \"sports\": [ { \"level\": \"ENTRY\" } ], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [ { \"sport\": \"BADMINTON\" } ], \"preferredTimes\": [] }"
    })
    void 목록_안에_null이나_빠진_칸이_있으면_400_INVALID_REQUEST(String json) throws Exception {
        expectError(save(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ \"regions\": [\"SEOUL\"], \"sports\": [], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [ { \"sport\": \"GOLF\", \"level\": \"ENTRY\" } ], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [ { \"sport\": \"BADMINTON\", \"level\": \"PRO\" } ], \"preferredTimes\": [] }",
            "{ \"regions\": [], \"sports\": [], \"preferredTimes\": [\"WEEKDAY_DAWN\"] }",
            "{ \"regions\": \"12300\", \"sports\": [], \"preferredTimes\": [] }",
            "{regions:"
    })
    void 정해진_값이_아니거나_JSON이_깨지면_400_INVALID_REQUEST(String json) throws Exception {
        expectError(save(json));
    }

    @Test
    void 실패하면_아무것도_바뀌지_않는다() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.BUK_GU);
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.ENTRY));

        // 지역은 맞지만 종목이 틀린 요청
        expectError(save("""
                { "regions": ["12210"],
                  "sports": [ { "sport": "SOCCER", "sportOther": "x", "level": "ENTRY" } ],
                  "preferredTimes": ["WEEKDAY_EVENING"] }
                """));

        assertThat(regions()).containsExactly("12300");
        assertThat(sports()).containsExactly("BADMINTON/null/ENTRY");
        assertThat(times()).isEmpty();
    }

    // ---- 권한 ----

    @Test
    void 본문의_userId는_무시하고_토큰의_회원만_바꾼다() throws Exception {
        long other = UserRows.insert(jdbc, "다른사람");

        save("{ \"userId\": " + other + ", \"regions\": [\"12300\"], \"sports\": [], \"preferredTimes\": [] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId));

        assertThat(regions()).containsExactly("12300");
        assertThat(jdbc.queryForObject("select count(*) from user_regions where user_id = ?", Integer.class, other))
                .isZero();
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(put("/v1/me/preferences").contentType(MediaType.APPLICATION_JSON).content(FULL_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(regions()).isEmpty();
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        mockMvc.perform(put("/v1/me/preferences")
                        .header("Authorization", bearer(999_999L))
                        .contentType(MediaType.APPLICATION_JSON).content(FULL_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    // ---- 도우미 ----

    /** 지역·시간은 비우고 종목만 채운 요청 */
    private static String body(String sportsJson) {
        return "{ \"regions\": [], \"sports\": " + sportsJson + ", \"preferredTimes\": [] }";
    }

    private ResultActions save(String body) throws Exception {
        return mockMvc.perform(put("/v1/me/preferences")
                .header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String bearer(long id) {
        return "Bearer " + tokenProvider.issueAccess(id).value();
    }

    private List<String> regions() {
        return jdbc.queryForList("select region from user_regions where user_id = ? order by display_order",
                String.class, userId);
    }

    private List<String> sports() {
        return jdbc.queryForList("""
                select sport, sport_other, sport_level from user_sports where user_id = ? order by display_order
                """, userId).stream()
                .map(PreferencesControllerTest::sportRow)
                .toList();
    }

    private static String sportRow(Map<String, Object> row) {
        return row.get("sport") + "/" + row.get("sport_other") + "/" + row.get("sport_level");
    }

    private List<Integer> orders(String table) {
        return jdbc.queryForList("select display_order from " + table + " where user_id = ? order by display_order",
                Integer.class, userId);
    }

    private List<String> times() {
        return jdbc.queryForList(
                "select preferred_time from user_preferred_times where user_id = ? order by display_order",
                String.class, userId);
    }

    private static ResultActions expectError(ResultActions result) throws Exception {
        return result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details").isArray());
    }
}
