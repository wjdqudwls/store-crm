package com.crmpos.customer.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.crmpos.common.type.GradeCode;
import com.crmpos.customer.domain.Customer;
import com.crmpos.customer.domain.CustomerDraft;
import com.crmpos.customer.domain.CustomerSource;
import com.crmpos.customer.domain.Nationality;
import com.crmpos.customer.repository.CustomerRepository;
import com.crmpos.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 즉시 승급·승급 취소·6월 임시 재계산 (NFR-10a, BR-05). 시각을 직접 넘겨 6월·7월을 흉내 낸다. 롤백한다. 가상 데이터다.
 * 데모 기준: 100만원 1건 = 금액 10 + 티켓 10 = 20점(D).
 */
@IntegrationTest
@Transactional
class GradeStateIntegrationTest {

    private static final LocalDateTime LAST_SEASON = LocalDateTime.of(2026, 5, 20, 10, 0);
    private static final LocalDateTime JUNE_1 = LocalDateTime.of(2026, 6, 1, 10, 0);
    private static final LocalDateTime JUNE_2 = LocalDateTime.of(2026, 6, 2, 10, 0);
    private static final LocalDateTime JUNE_3 = LocalDateTime.of(2026, 6, 3, 10, 0);
    private static final LocalDateTime JULY = LocalDateTime.of(2026, 7, 2, 10, 0);

    @Autowired
    GradeStateService service;
    @Autowired
    CustomerRepository customerRepository;
    @Autowired
    JdbcTemplate jdbc;
    @PersistenceContext
    EntityManager em;

    private long saleLine = 9000;

    private Customer customer(String last4) {
        Customer customer = Customer.register(CustomerDraft.builder().name("김가온").nationality(Nationality.DOMESTIC)
                .phoneEnc(new byte[] {1}).phoneHash("h".repeat(60) + last4).phoneLast4(last4)
                .source(CustomerSource.STORE).privacyAgreed(true).age14Confirmed(true).homeStoreId(1L).build(),
                JUNE_1);
        customerRepository.saveAndFlush(customer);
        jdbc.update("INSERT INTO customer_summary (customer_id, season_ticket_count, season_qty, season_net_amount, "
                + "lifetime_amount, ticket_score, amount_score, total_score, computed_grade, current_grade, "
                + "confirmed_grade, policy_version, calculated_at) VALUES (?, 0,0,0,0,0,0,0,'NORMAL','NORMAL','NORMAL',1,?)",
                customer.getId(), JUNE_1);
        return customer;
    }

    /** 구매 한 줄을 넣고 그 줄 ID를 돌려준다. 구매 건은 줄마다 새로 만든다. */
    private long purchase(Customer c, LocalDateTime at, long amount) {
        long line = ++saleLine;
        jdbc.update("INSERT INTO customer_purchase (customer_id, sale_id, sale_line_id, store_id, sold_at, "
                + "purchase_group_id, counted_at, item_type, qty, amount, returned_qty, voided_qty, returned_amount) "
                + "VALUES (?,?,?,1,?,?,?,'TOP',1,?,0,0,0)", c.getId(), line, line, at, line, at, amount);
        return line;
    }

    private void giveBack(long line) {
        jdbc.update("UPDATE customer_purchase SET returned_qty = qty, returned_amount = amount WHERE sale_line_id = ?", line);
    }

    private void refresh(Customer c, GradeStateService.Change change, LocalDateTime countedAt, LocalDateTime now) {
        em.flush();
        em.clear();
        service.refresh(c, change, List.of(countedAt), now);
        em.flush();
    }

    private Map<String, Object> summary(Customer c) {
        return jdbc.queryForMap("SELECT current_grade, computed_grade, confirmed_grade, season_ticket_count, "
                + "season_net_amount, total_score FROM customer_summary WHERE customer_id = ?", c.getId());
    }

    private List<String> history(Customer c) {
        return jdbc.queryForList("SELECT CONCAT(reason, ':', from_grade, '>', to_grade, ':', season) FROM grade_history "
                + "WHERE customer_id = ? ORDER BY id", String.class, c.getId());
    }

    /** 지난 시즌 정기 산정 결과(임시 등급 D)를 넣는다 (B3-4가 없어 직접). */
    private void periodic(Customer c, GradeCode grade) {
        jdbc.update("UPDATE customer_summary SET confirmed_grade = ?, current_grade = ? WHERE customer_id = ?",
                grade.name(), grade.name(), c.getId());
        jdbc.update("INSERT INTO grade_history (customer_id, from_grade, to_grade, reason, season, ticket_count, "
                + "net_amount, total_score, policy_version, created_at) VALUES (?, 'NORMAL', ?, 'PERIODIC', '25/26', 1, "
                + "1000000, 20, 1, ?)", c.getId(), grade.name(), JUNE_1.minusHours(9));
    }

    @Test
    @DisplayName("6/1 구매로 즉시 승급, 6/2 더 사면 또 승급, 6/3 환불하면 실적 등급까지 내려간다")
    void should_promoteAndRevoke() {
        Customer c = customer("0001");
        long first = purchase(c, JUNE_1, 1_000_000);
        refresh(c, GradeStateService.Change.PURCHASE, JUNE_1, JUNE_1);
        assertThat(summary(c).get("current_grade")).isEqualTo("D");

        long second = purchase(c, JUNE_2, 1_000_000);
        refresh(c, GradeStateService.Change.PURCHASE, JUNE_2, JUNE_2);
        assertThat(summary(c).get("current_grade")).isEqualTo("C"); // 금액 20 + 티켓 20 = 40

        giveBack(second);
        refresh(c, GradeStateService.Change.REDUCTION, JUNE_2, JUNE_3);

        assertThat(summary(c).get("current_grade")).isEqualTo("D");
        assertThat(summary(c).get("season_ticket_count")).isEqualTo(1);
        assertThat(summary(c).get("season_net_amount")).isEqualTo(1_000_000L);
        assertThat(history(c)).containsExactly("PROMOTION:NORMAL>D:26/27", "PROMOTION:D>C:26/27", "REVOKE:C>D:26/27");
        assertThat(first).isPositive();
    }

    @Test
    @DisplayName("구매는 등급을 올리기만 한다: 실적이 낮아도 지금 등급을 내리지 않는다")
    void should_neverLower_onPurchase() {
        Customer c = customer("0002");
        periodic(c, GradeCode.B);
        purchase(c, JUNE_1, 10_000);

        refresh(c, GradeStateService.Change.PURCHASE, JUNE_1, JUNE_1);

        assertThat(summary(c).get("current_grade")).isEqualTo("B");
        assertThat(history(c)).hasSize(1);
    }

    @Test
    @DisplayName("승급 취소는 확정 등급 아래로 내려가지 않는다")
    void should_stopAtConfirmed_onRevoke() {
        Customer c = customer("0003");
        periodic(c, GradeCode.C);
        long line = purchase(c, JUNE_1, 3_000_000);
        refresh(c, GradeStateService.Change.PURCHASE, JUNE_1, JULY);
        assertThat(summary(c).get("current_grade")).isEqualTo("C"); // 금액 40 + 티켓 10 = 50(C)

        giveBack(line);
        refresh(c, GradeStateService.Change.REDUCTION, JUNE_1, JULY);

        assertThat(summary(c).get("current_grade")).isEqualTo("C");
        assertThat(summary(c).get("computed_grade")).isEqualTo("NORMAL");
    }

    @Test
    @DisplayName("6월에 지난 시즌 판매를 반품하면 임시 등급을 다시 계산해 내리고, 이력을 남긴다")
    void should_recalculateProvisional_inJune() {
        Customer c = customer("0004");
        long old = purchase(c, LAST_SEASON, 1_000_000);
        periodic(c, GradeCode.D);

        giveBack(old);
        refresh(c, GradeStateService.Change.REDUCTION, LAST_SEASON, JUNE_3);

        assertThat(summary(c).get("confirmed_grade")).isEqualTo("NORMAL");
        assertThat(summary(c).get("current_grade")).isEqualTo("NORMAL");
        assertThat(history(c)).containsExactly("PERIODIC:NORMAL>D:25/26", "PROVISIONAL_RECALC:D>NORMAL:25/26");
    }

    @Test
    @DisplayName("7월 1일 뒤에는 지난 시즌 판매를 반품해도 확정 등급이 그대로다")
    void should_keepConfirmed_afterJuly() {
        Customer c = customer("0005");
        long old = purchase(c, LAST_SEASON, 1_000_000);
        periodic(c, GradeCode.D);

        giveBack(old);
        refresh(c, GradeStateService.Change.REDUCTION, LAST_SEASON, JULY);

        assertThat(summary(c).get("confirmed_grade")).isEqualTo("D");
        assertThat(summary(c).get("current_grade")).isEqualTo("D");
        assertThat(history(c)).containsExactly("PERIODIC:NORMAL>D:25/26");
    }

    @Test
    @DisplayName("누적 금액은 모든 시즌을 더하고, 시즌 실적에는 지난 시즌이 안 든다")
    void should_separateSeasonAndLifetime() {
        Customer c = customer("0006");
        purchase(c, LAST_SEASON, 700_000);
        purchase(c, JUNE_1, 100_000);

        refresh(c, GradeStateService.Change.PURCHASE, JUNE_1, JUNE_2);

        assertThat(jdbc.queryForObject("SELECT lifetime_amount FROM customer_summary WHERE customer_id = ?", Long.class,
                c.getId())).isEqualTo(800_000L);
        assertThat(summary(c).get("season_net_amount")).isEqualTo(100_000L);
    }
}
