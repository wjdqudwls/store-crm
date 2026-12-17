package com.crmpos.customer.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.crmpos.common.type.GradeCode;
import com.crmpos.customer.domain.Customer;
import com.crmpos.customer.domain.CustomerDraft;
import com.crmpos.customer.domain.CustomerSource;
import com.crmpos.customer.domain.CustomerSummary;
import com.crmpos.customer.domain.Nationality;
import com.crmpos.support.IntegrationTest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** MyBatis 검색 SQL을 실제 MariaDB로 확인한다. 가상 이름만 쓴다. */
@IntegrationTest
@Transactional
class CustomerQueryMapperTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    CustomerQueryMapper mapper;
    @Autowired
    CustomerRepository customerRepository;
    @Autowired
    CustomerSummaryRepository summaryRepository;

    private Customer save(String name, String last4, Long staffId) {
        return save(name, last4, staffId, 1L, null);
    }

    private Customer save(String name, String last4, Long staffId, Long homeStoreId, LocalDateTime lastVisitAt) {
        String hash = String.format("%064d", SEQ.incrementAndGet());
        CustomerDraft draft = CustomerDraft.builder().name(name).nationality(Nationality.DOMESTIC)
                .phoneEnc(new byte[] {1}).phoneHash(hash).phoneLast4(last4).staffId(staffId)
                .privacyAgreed(true).age14Confirmed(true).homeStoreId(homeStoreId).source(CustomerSource.STORE).build();
        LocalDateTime now = LocalDateTime.of(2026, 11, 19, 10, 0);
        Customer customer = customerRepository.saveAndFlush(Customer.register(draft, now));
        CustomerSummary summary = CustomerSummary.initial(customer.getId(), 1, now);
        if (lastVisitAt != null) {
            summary.updateVisits(lastVisitAt, lastVisitAt);
        }
        summaryRepository.saveAndFlush(summary);
        return customer;
    }

    @Test
    @DisplayName("이름의 일부로 찾고 이름 순으로 돌려주며 뒷자리 4개와 등급이 함께 나온다")
    void should_searchByPartialName() {
        save("검색테스트 김하늘", "4821", 7L);
        save("검색테스트 김하나", "0937", null);
        save("검색테스트 박도윤", "1111", null);

        List<CustomerListRow> rows = mapper.searchByName("김하", 20, 0);

        assertThat(rows).extracting(CustomerListRow::name).containsExactly("검색테스트 김하나", "검색테스트 김하늘");
        assertThat(rows.get(1).phoneLast4()).isEqualTo("4821");
        assertThat(rows.get(1).grade()).isEqualTo(GradeCode.NORMAL);
        assertThat(rows.get(1).staffId()).isEqualTo(7L);
        assertThat(rows.get(0).staffId()).isNull();
        assertThat(rows.get(0).lastVisitAt()).isNull();
        assertThat(mapper.countByName("김하")).isEqualTo(2);
    }

    @Test
    @DisplayName("없는 이름이면 빈 목록이고 개수는 0이다")
    void should_returnEmpty_when_nameNotFound() {
        assertThat(mapper.searchByName("없는이름없는이름", 20, 0)).isEmpty();
        assertThat(mapper.countByName("없는이름없는이름")).isZero();
    }

    @Test
    @DisplayName("limit와 offset으로 나눠 읽고 전체 개수는 그대로다")
    void should_page() {
        save("페이지테스트 가", "0001", null);
        save("페이지테스트 나", "0002", null);
        save("페이지테스트 다", "0003", null);

        List<CustomerListRow> first = mapper.searchByName("페이지테스트", 2, 0);
        List<CustomerListRow> second = mapper.searchByName("페이지테스트", 2, 2);

        assertThat(first).extracting(CustomerListRow::name).containsExactly("페이지테스트 가", "페이지테스트 나");
        assertThat(second).extracting(CustomerListRow::name).containsExactly("페이지테스트 다");
        assertThat(mapper.countByName("페이지테스트")).isEqualTo(3);
    }

    @Test
    @DisplayName("검색어의 퍼센트·밑줄은 글자 그대로 찾는다 (서비스가 !로 막은 값)")
    void should_matchWildcardsLiterally() {
        save("와일드 50%할인", "0001", null);
        save("와일드 50번", "0002", null);

        assertThat(mapper.searchByName("50!%", 20, 0)).extracting(CustomerListRow::name)
                .containsExactly("와일드 50%할인");
    }

    private static final long STORE_A = 9001L;
    private static final long STORE_B = 9002L;

    @Test
    @DisplayName("매장 ID를 주면 그 매장 고객만 최근 방문순으로 나오고, 방문 기록이 없으면 맨 뒤다")
    void should_listOnlyMyStore_orderedByLastVisit_nullsLast() {
        Customer old = save("매장목록 오래전", "0001", null, STORE_A, LocalDateTime.of(2026, 10, 1, 10, 0));
        Customer recent = save("매장목록 최근", "0002", null, STORE_A, LocalDateTime.of(2026, 12, 1, 10, 0));
        Customer never1 = save("매장목록 기록없음1", "0003", null, STORE_A, null);
        Customer never2 = save("매장목록 기록없음2", "0004", null, STORE_A, null);
        save("매장목록 다른매장", "0005", null, STORE_B, LocalDateTime.of(2026, 12, 10, 10, 0));

        List<CustomerListRow> rows = mapper.listByStore(STORE_A, 20, 0);

        // 방문 최근순 → 기록 없는 고객은 맨 뒤, 같은 값끼리는 id가 큰 순
        assertThat(rows).extracting(CustomerListRow::id)
                .containsExactly(recent.getId(), old.getId(), never2.getId(), never1.getId());
        assertThat(mapper.countByStore(STORE_A)).isEqualTo(4);
        assertThat(mapper.countByStore(STORE_B)).isEqualTo(1);
    }

    @Test
    @DisplayName("매장 ID가 없으면(본사) 모든 매장 고객이 나온다")
    void should_listAllStores_when_storeIdNull() {
        Customer a = save("본사목록 가", "0001", null, STORE_A, LocalDateTime.of(2026, 12, 1, 10, 0));
        Customer b = save("본사목록 나", "0002", null, STORE_B, LocalDateTime.of(2026, 12, 2, 10, 0));
        Customer none = save("본사목록 다", "0003", null, null, null);

        List<Long> ids = mapper.listByStore(null, 100, 0).stream().map(CustomerListRow::id).toList();

        assertThat(ids).contains(a.getId(), b.getId(), none.getId());
        assertThat(ids.indexOf(b.getId())).isLessThan(ids.indexOf(a.getId()));
        assertThat(ids.indexOf(none.getId())).isGreaterThan(ids.indexOf(a.getId()));
        assertThat(mapper.countByStore(null)).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("매장 목록도 limit와 offset으로 나눠 읽는다")
    void should_pageStoreList() {
        for (int i = 1; i <= 3; i++) {
            save("매장페이지 " + i, "000" + i, null, STORE_A, LocalDateTime.of(2026, 12, i, 10, 0));
        }

        List<CustomerListRow> first = mapper.listByStore(STORE_A, 2, 0);
        List<CustomerListRow> second = mapper.listByStore(STORE_A, 2, 2);

        assertThat(first).extracting(CustomerListRow::name).containsExactly("매장페이지 3", "매장페이지 2");
        assertThat(second).extracting(CustomerListRow::name).containsExactly("매장페이지 1");
        assertThat(mapper.countByStore(STORE_A)).isEqualTo(3);
    }

    @Test
    @DisplayName("목록 줄의 toString은 이름·번호를 보이지 않는다")
    void should_maskPersonalData_when_rowToString() {
        CustomerListRow row = new CustomerListRow(1L, "김하늘", "4821", GradeCode.B, null, null);

        assertThat(row.toString()).doesNotContain("김하늘").doesNotContain("4821");
    }
}
