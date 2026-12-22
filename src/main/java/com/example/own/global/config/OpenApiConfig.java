package com.example.own.global.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API 문서(Swagger UI)의 제목과 로그인 방법. 회원 API는 문서 화면 오른쪽 위 Authorize에
 * 로그인 응답의 accessToken을 넣어 쓴다. 문서 자체에는 비밀값이 들어가지 않는다.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER = "accessToken";

    /** 회원용 /v1 API만 문서에 둔다. Nest용 /internal API는 뺀다. */
    @Bean
    OpenApiCustomizer onlyV1Paths() {
        return openApi -> openApi.getPaths().keySet().removeIf(path -> !path.startsWith("/v1/"));
    }

    @Bean
    OpenAPI ownOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("OWN API")
                        .description("OWN(운동 메이트) Spring 서버. 계약은 own-docs의 contracts/api가 기준이다. "
                                + "로그인(POST /v1/auth/login)으로 받은 accessToken을 Authorize에 넣으면 회원 API를 불러 볼 수 있다.")
                        .version("v1"))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
