package com.example.own;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * db/schema.sql이 지금 엔티티와 맞는지 확인한다.
 *
 * <p>운영 서버는 ddl-auto=validate라서 DB에 테이블·칼럼이 없으면 시작하지 못한다. 테스트는 H2에 테이블을 매번 새로 만들어서
 * 이 문제를 못 잡는다. 그래서 Hibernate가 MySQL용으로 만드는 DDL을 build/generated-schema.sql에 뽑고 db/schema.sql과 비교한다.
 *
 * <p>엔티티를 바꿔서 이 테스트가 실패하면:
 * <ol>
 *   <li>build/generated-schema.sql 내용을 db/schema.sql에 옮긴다 (맨 위 '--' 설명은 그대로 둔다).</li>
 *   <li>이미 만든 운영 DB에 실행할 ALTER·CREATE 문을 db/changes/에 날짜 이름으로 따로 적는다.</li>
 * </ol>
 */
@SpringBootTest(properties = {
        "spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false",
        "spring.jpa.properties.jakarta.persistence.database-product-name=MySQL",
        "spring.jpa.properties.jakarta.persistence.database-major-version=8",
        "spring.jpa.properties.jakarta.persistence.database-minor-version=0",
        "spring.jpa.properties.jakarta.persistence.schema-generation.scripts.action=create",
        "spring.jpa.properties.jakarta.persistence.schema-generation.scripts.create-target="
                + SchemaFileTest.GENERATED,
        "spring.jpa.properties.hibernate.hbm2ddl.schema-generation.script.append=false",
        "spring.jpa.properties.hibernate.hbm2ddl.delimiter=;",
        "spring.jpa.properties.hibernate.format_sql=true"
})
class SchemaFileTest {

    static final String GENERATED = "build/generated-schema.sql";
    static final Path COMMITTED = Path.of("db/schema.sql");

    @Test
    void db_schema_sql이_엔티티로_만든_MySQL_DDL과_같다() throws IOException {
        String generated = normalize(Files.readString(Path.of(GENERATED), StandardCharsets.UTF_8));
        assertThat(generated).as("Hibernate가 DDL을 만들지 못했다").isNotBlank();
        assertThat(COMMITTED).as("db/schema.sql이 없다. %s을 옮겨 만든다", GENERATED).exists();

        String committed = normalize(Files.readString(COMMITTED, StandardCharsets.UTF_8));

        assertThat(committed)
                .as("엔티티와 db/schema.sql이 다르다. %s을 db/schema.sql에 옮기고, 운영 DB용 변경 SQL을 db/changes/에 적는다",
                        GENERATED)
                .isEqualTo(generated);
    }

    /** 줄바꿈 차이, 줄 끝 공백, 빈 줄, '--' 설명 줄은 비교하지 않는다. */
    private static String normalize(String sql) {
        return sql.lines()
                .map(String::stripTrailing)
                .filter(line -> !line.isBlank())
                .filter(line -> !line.stripLeading().startsWith("--"))
                .collect(Collectors.joining("\n"));
    }
}
