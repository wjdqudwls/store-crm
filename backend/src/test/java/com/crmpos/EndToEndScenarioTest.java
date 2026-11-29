package com.crmpos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crmpos.common.web.KstTime;
import com.crmpos.customer.service.ReminderService;
import com.crmpos.sales.event.OutboxPublisher;
import com.crmpos.support.IntegrationTest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 모듈을 넘는 흐름 하나를 로그인부터 마감까지 실제 DB로 돌린다 (wbs 12-5). 판매 → outbox 발행 → 고객 구매 이력·후속 연락,
 * 메모의 방문 예약 → 9시 알림, 반품·교환·정정의 반영, 마감 잠금. 가상 데이터이고 끝나면 지운다.
 *
 * <p>등급은 판매로 승급하고 반품으로 줄면 다시 맞춘다(B3-3). 퇴사 이관(B4-6)은 만들지 않기로 했다.
 */
@IntegrationTest
@AutoConfigureMockMvc
class EndToEndScenarioTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    OutboxPublisher publisher;
    @Autowired
    ReminderService reminderService;

    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    @AfterEach
    void cleanUp() {
        for (String table : List.of("outbox_event", "processed_event", "grade_history", "staff_notification", "follow_up_task",
                "consult_note", "customer_purchase", "sale_return_line", "sale_return", "sale_line")) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("UPDATE sale SET root_sale_id = NULL, origin_sale_id = NULL");
        for (String table : List.of("sale", "receipt_sequence", "store_day_close", "customer_member",
                "grade_history", "customer_summary", "customer")) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    /** 실제 로그인 API로 받은 토큰 (테스트용 기본 계정 비밀번호). */
    private String login(String loginId, String password) throws Exception {
        String json = mockMvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, "")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"%s\",\"password\":\"%s\"}".formatted(loginId, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + mapper.readTree(json).get("accessToken").asString();
    }

    private JsonNode call(MockHttpServletRequestBuilder builder, String token, int expectedStatus) throws Exception {
        String json = mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
        return json.isEmpty() ? null : mapper.readTree(json);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder keyed(String url, String body) {
        return json(post(url).header("Idempotency-Key", UUID.randomUUID().toString()), body);
    }

    private long staffId(String loginId) {
        return jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, loginId);
    }

    /** 남은 outbox 이벤트를 모두 발행한다. 같은 판매의 뒤 이벤트는 앞이 끝나야 가므로 반복한다. */
    private void publishAll() {
        for (int i = 0; i < 20 && count("SELECT COUNT(*) FROM outbox_event WHERE status <> 'PUBLISHED'") > 0; i++) {
            publisher.publishPending();
        }
        assertThat(count("SELECT COUNT(*) FROM outbox_event WHERE status <> 'PUBLISHED'")).isZero();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private List<String> followUpStatuses(long customerId, String token) throws Exception {
        List<String> statuses = new ArrayList<>();
        for (JsonNode task : call(get("/api/v1/customers/" + customerId + "/follow-ups"), token, 200).get("content")) {
            if ("SALE".equals(task.get("kind").asString())) {
                statuses.add(task.get("status").asString());
            }
        }
        return statuses;
    }

    private int netQty(long customerId) {
        return count("SELECT COALESCE(SUM(qty - returned_qty), 0) FROM customer_purchase WHERE customer_id = ?", customerId);
    }

    private String grade(long customerId, String token) throws Exception {
        return call(get("/api/v1/customers/" + customerId), token, 200).get("grade").get("current").asString();
    }

    @Test
    @DisplayName("로그인 → 고객 등록 → 판매 → 발행 → 구매 이력·할 일 3개 → 예약 메모 → 9시 알림 → 반품·교환·정정 → 마감 뒤 409")
    void should_runWholeFlow_acrossModules() throws Exception {
        // 1. 로그인: 매장 계정, 담당 직원(시니어)
        String store = login("store-gn01", "storePass1234");
        String senior = login("gn01-senior", "staffPass1234");
        long seniorId = staffId("gn01-senior");
        long juniorId = staffId("gn01-junior");

        // 2. 고객 등록 (담당 직원 = 시니어)
        long customerId = call(json(post("/api/v1/customers"), """
                {"name":"김가온","phone":"010-0000-1234","staffId":%d,
                 "agreements":{"privacy":true,"age14":true,"marketingSms":true}}""".formatted(seniorId)), store, 201)
                .get("id").asLong();

        // 3. 판매: 두 줄(니트 2개, 머플러 1개)
        JsonNode sale = call(keyed("/api/v1/sales", """
                {"sellerStaffId":%d,"customerId":%d,"memo":"가상 구매 메모","lines":[
                 {"productName":"니트","itemType":"TOP","target":"WOMEN","size":"M","qty":2,"lineAmount":1000000},
                 {"productName":"머플러","itemType":"ACC","size":"FREE","qty":1,"lineAmount":50000}]}"""
                .formatted(juniorId, customerId)), store, 201);
        long saleId = sale.get("id").asLong();
        long knitLine = sale.get("lines").get(0).get("lineId").asLong();
        long scarfLine = sale.get("lines").get(1).get("lineId").asLong();

        // 4. 발행 → 구매 이력과 후속 연락 3개 (담당 직원에게)
        publishAll();
        assertThat(call(get("/api/v1/customers/" + customerId + "/purchases"), store, 200).get("content")).hasSize(1);
        assertThat(netQty(customerId)).isEqualTo(3);
        assertThat(followUpStatuses(customerId, store)).containsExactly("OPEN", "OPEN", "OPEN");
        assertThat(count("SELECT COUNT(*) FROM follow_up_task WHERE staff_id = ?", seniorId)).isEqualTo(3);
        assertThat(call(get("/api/v1/customers/" + customerId), store, 200).get("stats").get("lastVisitAt").isNull()).isFalse();
        assertThat(grade(customerId, store)).isEqualTo("D"); // 105만원 1건: 금액 10 + 티켓 10 = 20점

        // 5. 방문 예약 메모(내일) → 6. 9시 알림을 직접 부른다. 담당 직원 알림함에 "내일 … 방문 예정"
        LocalDate today = LocalDate.now(KstTime.ZONE);
        call(json(post("/api/v1/customers/" + customerId + "/notes"), """
                {"type":"RESERVATION","content":"내일 다시 방문","staffId":%d,"reminder":{"date":"%s","staffId":%d}}"""
                .formatted(juniorId, today.plusDays(1), seniorId)), store, 201);
        assertThat(count("SELECT COUNT(*) FROM follow_up_task WHERE kind = 'VISIT' AND status = 'OPEN'")).isEqualTo(1);
        assertThat(reminderService.run(today)).isEqualTo(1);
        assertThat(reminderService.run(today)).isZero(); // 다시 돌려도 겹치지 않는다
        boolean notified = false;
        for (JsonNode item : call(get("/api/v1/notifications"), senior, 200).get("content")) {
            notified |= item.get("message").asString().contains("내일 김가온님 방문 예정");
        }
        assertThat(notified).isTrue();

        // 7. 일부 반품: 니트 1개 → 환불 10만, 할 일은 그대로
        JsonNode returned = call(keyed("/api/v1/sales/" + saleId + "/returns",
                "{\"staffId\":%d,\"lines\":[{\"lineId\":%d,\"qty\":1}]}".formatted(juniorId, knitLine)), store, 201);
        assertThat(returned.toString()).contains("500000");
        publishAll();
        assertThat(netQty(customerId)).isEqualTo(2);
        assertThat(followUpStatuses(customerId, store)).containsExactly("OPEN", "OPEN", "OPEN");
        assertThat(grade(customerId, store)).isEqualTo("NORMAL"); // 55만원이 남아 승급 취소

        // 8. 교환: 머플러 → 가방(차액 추가 결제). 티켓은 늘지 않고 할 일도 그대로 (BR-17·14)
        JsonNode exchange = call(keyed("/api/v1/sales/" + saleId + "/exchanges", """
                {"staffId":%d,"returnLines":[{"lineId":%d,"qty":1}],
                 "newLines":[{"productName":"가방","itemType":"ACC","size":"FREE","qty":1,"lineAmount":80000}]}"""
                .formatted(juniorId, scarfLine)), store, 201);
        assertThat(exchange.get("extraPaid").asLong()).isEqualTo(30000);
        long exchangeSaleId = exchange.get("newSale").get("id").asLong();
        publishAll();
        assertThat(netQty(customerId)).isEqualTo(2);
        assertThat(count("SELECT COUNT(DISTINCT purchase_group_id) FROM customer_purchase WHERE customer_id = ?", customerId))
                .isEqualTo(1);
        assertThat(followUpStatuses(customerId, store)).containsExactly("OPEN", "OPEN", "OPEN");

        // 9. 정정: 교환으로 받은 판매의 금액·수량을 고친다 → 옛 줄은 취소, 새 줄이 같은 구매 건에. 할 일은 원 구매 그대로
        JsonNode correction = call(json(put("/api/v1/sales/" + exchangeSaleId)
                .header("Idempotency-Key", UUID.randomUUID().toString()), """
                {"staffId":%d,"customerId":%d,
                 "lines":[{"productName":"가방","itemType":"ACC","size":"FREE","qty":2,"lineAmount":150000}]}"""
                .formatted(juniorId, customerId)), store, 201);
        publishAll();
        assertThat(netQty(customerId)).isEqualTo(3); // 니트 1 + 가방 2
        assertThat(count("SELECT COUNT(*) FROM customer_purchase WHERE sale_id = ? AND voided_qty = qty", exchangeSaleId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(DISTINCT purchase_group_id) FROM customer_purchase WHERE customer_id = ?", customerId))
                .isEqualTo(1);
        assertThat(followUpStatuses(customerId, store)).containsExactly("OPEN", "OPEN", "OPEN");
        assertThat(count("SELECT COUNT(*) FROM follow_up_task WHERE kind = 'SALE' AND status = 'OPEN' AND sale_id = ?", saleId))
                .isEqualTo(3);
        // 구매 이력: 처음 판매(일부 반품)와 정정 판매. 기록 취소된 교환 판매는 빠진다
        List<Long> history = new ArrayList<>();
        for (JsonNode item : call(get("/api/v1/customers/" + customerId + "/purchases"), store, 200).get("content")) {
            history.add(item.get("saleId").asLong());
        }
        assertThat(history).containsExactlyInAnyOrder(saleId, correction.get("id").asLong());

        // 10. 마감 뒤에는 새 판매·반품은 DAY_CLOSED, 오늘 판매의 정정은 SALE_LOCKED (409)
        call(post("/api/v1/day-closes"), store, 201);
        assertThat(call(keyed("/api/v1/sales",
                "{\"sellerStaffId\":%d,\"lines\":[{\"productName\":\"양말\",\"itemType\":\"ACC\",\"size\":\"FREE\",\"qty\":1,\"lineAmount\":1000}]}"
                        .formatted(juniorId)), store, 409).get("code").asString()).isEqualTo("DAY_CLOSED");
        assertThat(call(keyed("/api/v1/sales/" + saleId + "/returns",
                "{\"staffId\":%d,\"lines\":[{\"lineId\":%d,\"qty\":1}]}".formatted(juniorId, knitLine)), store, 409)
                .get("code").asString()).isEqualTo("DAY_CLOSED");
        assertThat(call(json(put("/api/v1/sales/" + saleId).header("Idempotency-Key", UUID.randomUUID().toString()),
                "{\"staffId\":%d,\"lines\":[{\"productName\":\"니트\",\"itemType\":\"TOP\",\"size\":\"M\",\"qty\":1,\"lineAmount\":1000}]}"
                        .formatted(juniorId)), store, 409).get("code").asString()).isEqualTo("SALE_LOCKED");
    }
}
