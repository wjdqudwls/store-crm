package com.crmpos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crmpos.common.repository.StaffRepository;
import com.crmpos.sales.event.OutboxPublisher;
import com.crmpos.support.IntegrationTest;
import com.crmpos.support.TestAuth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** 등급 기준·할인율·이력 API와, 판매 → 발행 → 즉시 승급·할인율 반영 (GRD-02·03·04·06). 가상 데이터다. */
@IntegrationTest
@AutoConfigureMockMvc
class GradeApiIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    StaffRepository staffRepository;
    @Autowired
    OutboxPublisher publisher;

    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    @AfterEach
    void cleanUp() {
        for (String table : new String[] {"outbox_event", "processed_event", "follow_up_task", "consult_note",
                "customer_purchase", "grade_history", "sale_return_line", "sale_return", "sale_line"}) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("UPDATE sale SET root_sale_id = NULL, origin_sale_id = NULL");
        for (String table : new String[] {"sale", "receipt_sequence", "customer_summary", "customer"}) {
            jdbc.update("DELETE FROM " + table);
        }
        // 이 테스트가 더한 기준 버전을 지우고 할인율을 처음 값으로
        jdbc.update("DELETE FROM grade_rule WHERE policy_id IN (SELECT id FROM grade_policy WHERE version > 1)");
        jdbc.update("DELETE FROM grade_policy WHERE version > 1");
        jdbc.update("UPDATE grade_discount SET rate = CASE grade_code WHEN 'A' THEN 5 WHEN 'B' THEN 3 WHEN 'C' THEN 2 "
                + "WHEN 'D' THEN 1 ELSE 0 END");
    }

    private String bearer(String loginId) {
        return TestAuth.bearer(staffRepository.findByLoginId(loginId).orElseThrow().getId());
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder builder, String loginId) {
        return builder.header(HttpHeaders.AUTHORIZATION, bearer(loginId));
    }

    private static String policy(String amountScore) {
        return """
                {"amountRules":[{"minValue":0,"score":0},{"minValue":500000,"score":%s}],
                 "ticketRules":[{"minValue":0,"score":0},{"minValue":1,"score":10}],
                 "gradeCuts":[{"grade":"NORMAL","minScore":0},{"grade":"D","minScore":20}]}""".formatted(amountScore);
    }

    @Test
    @DisplayName("판매 이벤트를 처리하면 즉시 승급하고 고객 상세에 등급·할인율·시즌 실적이, 이력에 PROMOTION이 남는다")
    void should_promoteImmediately_afterSaleEvent() throws Exception {
        long customerId = mapper.readTree(mockMvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"김가온\",\"phone\":\"010-0000-6101\",\"agreements\":{\"privacy\":true,\"age14\":true}}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        long seller = staffRepository.findByLoginId("gn01-senior").orElseThrow().getId();
        mockMvc.perform(post("/api/v1/sales").header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sellerStaffId\":%d,\"customerId\":%d,\"lines\":[{\"productName\":\"코트\",\"itemType\":\"OUTER\",\"size\":\"95\",\"qty\":1,\"lineAmount\":1000000}]}"
                        .formatted(seller, customerId))).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            publisher.publishPending();
        }

        mockMvc.perform(get("/api/v1/customers/" + customerId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade.current").value("D"))
                .andExpect(jsonPath("$.grade.computed").value("D"))
                .andExpect(jsonPath("$.grade.totalScore").value(20))
                .andExpect(jsonPath("$.grade.discountRate").value(1));
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/grade-history")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].reason").value("PROMOTION"))
                .andExpect(jsonPath("$.content[0].toGrade").value("D"))
                .andExpect(jsonPath("$.content[0].netAmount").value(1000000));
        // 승급한 뒤의 판매는 새 등급이 적용 등급으로 남는다
        mockMvc.perform(post("/api/v1/sales").header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sellerStaffId\":%d,\"customerId\":%d,\"lines\":[{\"productName\":\"양말\",\"itemType\":\"ACC\",\"size\":\"FREE\",\"qty\":1,\"lineAmount\":1000}]}"
                        .formatted(seller, customerId))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.appliedGrade").value("D"));
    }

    @Test
    @DisplayName("등급 기준 조회: 버전·구간·컷·할인율, 예약된 다음 기준이 없으면 next는 null")
    void should_returnCurrentPolicy() throws Exception {
        mockMvc.perform(get("/api/v1/grade-policy")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.periodMonths").value(12))
                .andExpect(jsonPath("$.amountRules[1].minValue").value(1000000))
                .andExpect(jsonPath("$.gradeCuts[4].grade").value("A"))
                .andExpect(jsonPath("$.discounts[0].grade").value("A"))
                .andExpect(jsonPath("$.discounts[0].rate").value(5))
                .andExpect(jsonPath("$.next").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @DisplayName("본사가 새 기준을 저장하면 201이고 다음 6월 1일부터라 지금 기준은 그대로, next와 버전 목록에 보인다")
    void should_scheduleNewPolicy() throws Exception {
        mockMvc.perform(as(post("/api/v1/grade-policy"), "hq").contentType(MediaType.APPLICATION_JSON).content(policy("30")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.appliesFrom").value(org.hamcrest.Matchers.endsWith("-06-01")));

        mockMvc.perform(get("/api/v1/grade-policy")).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.next.version").value(2));
        mockMvc.perform(as(get("/api/v1/grade-policy/versions"), "hq")).andExpect(jsonPath("$[0].version").value(2))
                .andExpect(jsonPath("$[1].version").value(1));
    }

    @Test
    @DisplayName("구간·컷이 커지지 않거나 비었거나 음수면 400, 본사가 아니면 403")
    void should_validatePolicy() throws Exception {
        String bad = "{\"amountRules\":[{\"minValue\":10,\"score\":1},{\"minValue\":10,\"score\":2}],\"ticketRules\":[],"
                + "\"gradeCuts\":[{\"grade\":\"NORMAL\",\"minScore\":0},{\"grade\":\"NORMAL\",\"minScore\":5}]}";
        mockMvc.perform(as(post("/api/v1/grade-policy"), "hq").contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='amountRules[1]')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='ticketRules')]").exists())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='gradeCuts[1]')]").exists());
        mockMvc.perform(post("/api/v1/grade-policy").contentType(MediaType.APPLICATION_JSON).content(policy("30")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/grade-policy/versions")).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM grade_policy", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("할인율은 본사가 바꾸면 204이고 바로 적용된다. 범위 밖·중복은 400, 매장 계정은 403")
    void should_saveDiscounts() throws Exception {
        mockMvc.perform(as(put("/api/v1/grade-discounts"), "hq").contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"grade\":\"A\",\"rate\":10},{\"grade\":\"D\",\"rate\":2}]"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/grade-policy")).andExpect(jsonPath("$.discounts[0].rate").value(10));
        mockMvc.perform(as(put("/api/v1/grade-discounts"), "hq").contentType(MediaType.APPLICATION_JSON)
                .content("[{\"grade\":\"A\",\"rate\":101},{\"grade\":\"A\",\"rate\":1}]")).andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/grade-discounts").contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("없는 고객의 등급 이력은 404")
    void should_return404_whenHistoryOfUnknownCustomer() throws Exception {
        mockMvc.perform(get("/api/v1/customers/999999/grade-history")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
    }
}
