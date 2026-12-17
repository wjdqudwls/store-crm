package com.crmpos;

import static org.assertj.core.api.Assertions.assertThat;

import com.crmpos.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway 마이그레이션(V1__baseline.sql)이 02-erd.md의 테이블을 모두 만드는지 확인한다 (B0-5, B0-7).
 * 테이블 수: common 3 + product 2 + sales 7 + customer 12 = 24 (02-erd.md 1장) + push_subscription 1 + flyway_schema_history 1 = 26
 */
@IntegrationTest
class SchemaTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("앱이 켜지면 Flyway가 02-erd.md의 테이블 25개와 이력 표(flyway_schema_history)를 만든다")
    void should_create26Tables_when_appStarts() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()",
                Integer.class);

        assertThat(count).as("02-erd.md 1장의 테이블 25개(push_subscription 포함) + flyway_schema_history").isEqualTo(26);
    }

    @Test
    @DisplayName("빈 DB에서 V1~V7이 순서대로 성공적으로 적용되고 이력에 남는다")
    void should_recordV1AndV2_when_emptyDb() {
        var history = jdbcTemplate.queryForList(
                "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");

        assertThat(history).extracting(r -> r.get("version")).containsExactly("1", "2", "3", "4", "5", "6", "7");
        assertThat(history).extracting(r -> r.get("success")).containsOnly(true);
    }
}
